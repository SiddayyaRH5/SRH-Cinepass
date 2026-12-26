import express from "express";
import fs from "fs";
import path from "path";
import crypto from "crypto";
import zlib from "zlib";
import { execSync } from "child_process";
import { fileURLToPath } from "url";

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT || 3000);
const HOST = "0.0.0.0";
const CLIENT_DIST = path.join(__dirname, "client", "dist");

// Ensure frontend build exists before serving.
if (!fs.existsSync(path.join(CLIENT_DIST, "index.html"))) {
  console.log("[SRH CinePass] client/dist not found — building frontend...");
  execSync("npm --prefix client run build", { cwd: __dirname, stdio: "inherit" });
}

const app = express();
app.disable("x-powered-by");
app.enable("trust proxy");

// Native Brotli (preferred) / gzip compression for text payloads >= 512 bytes.
const COMPRESSIBLE_RE = /^(text\/|application\/(json|javascript|xml|x-javascript)|image\/svg\+xml)/i;
const MIN_COMPRESS_BYTES = 512;
app.use((req, res, next) => {
  if (req.method === "HEAD" || req.method === "OPTIONS") return next();
  const accept = String(req.headers["accept-encoding"] || "");
  const encoding = /\bbr\b/i.test(accept) ? "br" : /\bgzip\b/i.test(accept) ? "gzip" : null;
  if (!encoding) return next();

  const chunks = [];
  const origWrite = res.write.bind(res);
  const origEnd = res.end.bind(res);

  res.write = (chunk, enc, cb) => {
    if (chunk != null) {
      chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk, typeof enc === "string" ? enc : undefined));
    }
    if (typeof enc === "function") enc();
    else if (typeof cb === "function") cb();
    return true;
  };

  res.end = (chunk, enc, cb) => {
    if (chunk != null && typeof chunk !== "function") {
      chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk, typeof enc === "string" ? enc : undefined));
    }
    const raw = Buffer.concat(chunks);
    const contentType = String(res.getHeader("Content-Type") || "");
    const alreadyEncoded = Boolean(res.getHeader("Content-Encoding"));
    const shouldCompress =
      !alreadyEncoded &&
      res.statusCode !== 204 &&
      res.statusCode !== 304 &&
      raw.length >= MIN_COMPRESS_BYTES &&
      COMPRESSIBLE_RE.test(contentType);

    const existingVary = String(res.getHeader("Vary") || "");
    if (COMPRESSIBLE_RE.test(contentType) && !/accept-encoding/i.test(existingVary)) {
      res.setHeader("Vary", existingVary ? `${existingVary}, Accept-Encoding` : "Accept-Encoding");
    }

    const doneCb = typeof chunk === "function" ? chunk : typeof enc === "function" ? enc : cb;
    if (!shouldCompress) {
      if (raw.length > 0 && !res.headersSent) {
        res.setHeader("Content-Length", String(raw.length));
      }
      return origEnd(raw.length ? raw : undefined, doneCb);
    }

    const finish = (err, compressed) => {
      if (err || !compressed || compressed.length >= raw.length) {
        if (!res.headersSent) {
          res.setHeader("Content-Length", String(raw.length));
        }
        return origEnd(raw, doneCb);
      }
      res.setHeader("Content-Encoding", encoding);
      res.setHeader("Content-Length", String(compressed.length));
      res.removeHeader("ETag");
      return origEnd(compressed, doneCb);
    };

    if (encoding === "br") {
      zlib.brotliCompress(
        raw,
        { params: { [zlib.constants.BROTLI_PARAM_QUALITY]: 4 } },
        finish
      );
    } else {
      zlib.gzip(raw, { level: 5 }, finish);
    }
  };
  next();
});

// Baseline security headers & correlation ID propagation.
app.use((req, res, next) => {
  const incomingId = String(req.headers["x-request-id"] || "").trim();
  const requestId =
    incomingId && /^[A-Za-z0-9._-]{1,64}$/.test(incomingId)
      ? incomingId
      : crypto.randomUUID();

  req.requestId = requestId;
  res.setHeader("X-Request-Id", requestId);
  res.setHeader("X-Content-Type-Options", "nosniff");
  res.setHeader("X-Frame-Options", "SAMEORIGIN");
  res.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
  res.setHeader(
    "Permissions-Policy",
    "camera=(self), geolocation=(self), microphone=()"
  );
  next();
});

// Structured JSON request logging for API calls (never logs secrets, bodies, or tokens).
app.use((req, res, next) => {
  if (!req.path.startsWith("/api/")) return next();
  const startNs = process.hrtime.bigint();
  res.on("finish", () => {
    const durationMs = Number(process.hrtime.bigint() - startNs) / 1e6;
    console.log(
      JSON.stringify({
        ts: new Date().toISOString(),
        level: res.statusCode >= 500 ? "error" : "info",
        event: "http_request",
        requestId: req.requestId,
        method: req.method,
        path: req.path,
        status: res.statusCode,
        durationMs: Math.round(durationMs * 100) / 100,
      })
    );
  });
  next();
});

// Instance-local sliding-window rate limiter for abuse-sensitive routes.
const rateBuckets = new Map();
function createRateLimiter({ maxRequests, windowMs }) {
  return (req, res, next) => {
    const now = Date.now();
    const key = `${req.baseUrl || ""}:${req.socket.remoteAddress || "local"}`;
    const bucket = rateBuckets.get(key) || { count: 0, resetAt: now + windowMs };
    if (now >= bucket.resetAt) {
      bucket.count = 0;
      bucket.resetAt = now + windowMs;
    }
    bucket.count += 1;
    rateBuckets.set(key, bucket);

    if (rateBuckets.size > 5000) {
      for (const [k, v] of rateBuckets.entries()) {
        if (now >= v.resetAt) rateBuckets.delete(k);
      }
    }

    if (bucket.count > maxRequests) {
      const retryAfterSec = Math.max(1, Math.ceil((bucket.resetAt - now) / 1000));
      res.setHeader("Retry-After", String(retryAfterSec));
      return res.status(429).json({
        message: "Too many requests. Please wait a moment and try again.",
        requestId: req.requestId,
      });
    }
    next();
  };
}

// Explicit HTTP cache policy: public non-transactional catalogue reads may be cached briefly;
// live seats, auth, bookings, tickets, profiles, rewards and notifications are always no-store.
const PUBLIC_CACHEABLE_PREFIXES = [
  "/api/movies",
  "/api/locations",
  "/api/theatres",
  "/api/showcase/featured",
];
app.use((req, res, next) => {
  if (!req.path.startsWith("/api/")) return next();
  const isPublicGet =
    req.method === "GET" &&
    req.path !== "/api/theatres/my" &&
    PUBLIC_CACHEABLE_PREFIXES.some(
      (prefix) => req.path === prefix || req.path.startsWith(`${prefix}/`)
    );
  res.setHeader(
    "Cache-Control",
    isPublicGet ? "public, max-age=180, stale-while-revalidate=60" : "no-store"
  );
  next();
});

app.use("/api/auth/signup", createRateLimiter({ maxRequests: 10, windowMs: 60_000 }));
app.use("/api/auth/password-reset", createRateLimiter({ maxRequests: 10, windowMs: 60_000 }));
app.use("/api/auth", createRateLimiter({ maxRequests: 30, windowMs: 60_000 }));
app.use("/api/ai", createRateLimiter({ maxRequests: 25, windowMs: 60_000 }));

app.use(express.json({ limit: "2mb" }));

// CSRF protection for cookie-authenticated state-changing requests.
// Requires either a same-host Origin header or the custom X-Requested-With header.
const SAFE_HTTP_METHODS = new Set(["GET", "HEAD", "OPTIONS", "TRACE"]);
const SESSION_COOKIE_NAME = "cinepass_session";
const SESSION_COOKIE_MAX_AGE = 24 * 60 * 60;

function parseCookies(cookieHeader) {
  const out = {};
  if (!cookieHeader) return out;
  for (const part of String(cookieHeader).split(";")) {
    const idx = part.indexOf("=");
    if (idx <= 0) continue;
    const key = part.slice(0, idx).trim();
    const val = part.slice(idx + 1).trim();
    try {
      out[key] = decodeURIComponent(val);
    } catch {
      out[key] = val;
    }
  }
  return out;
}

function setSessionCookie(res, token) {
  res.setHeader(
    "Set-Cookie",
    `${SESSION_COOKIE_NAME}=${encodeURIComponent(token)}; Path=/; HttpOnly; Secure; SameSite=None; Partitioned; Max-Age=${SESSION_COOKIE_MAX_AGE}`
  );
}

function clearSessionCookie(res) {
  res.setHeader(
    "Set-Cookie",
    `${SESSION_COOKIE_NAME}=; Path=/; HttpOnly; Secure; SameSite=None; Partitioned; Max-Age=0`
  );
}

function isSameHostOrigin(origin, req) {
  if (!origin) return false;
  try {
    const originHost = new URL(origin).host.toLowerCase();
    const rawHost = String(req.headers["x-forwarded-host"] || req.headers.host || "")
      .split(",")[0]
      .trim()
      .toLowerCase();
    return Boolean(rawHost) && originHost === rawHost;
  } catch {
    return false;
  }
}

app.use((req, res, next) => {
  if (!req.path.startsWith("/api/") || SAFE_HTTP_METHODS.has(req.method)) return next();
  const authHeader = String(req.headers.authorization || "");
  if (authHeader.startsWith("Bearer ")) return next();
  const cookies = parseCookies(req.headers.cookie);
  if (!cookies[SESSION_COOKIE_NAME]) return next();

  const origin = req.headers.origin;
  const requestedWith = String(req.headers["x-requested-with"] || "").trim();
  if (isSameHostOrigin(origin, req) || requestedWith.length > 0) {
    return next();
  }
  return res.status(403).json({ message: "CSRF verification failed" });
});

// ============================================================================
// In-Memory Data Store (mirrored from backend DemoDataSeeder.java)
// Data resets when the container restarts.
// ============================================================================

const pad2 = (n) => String(n).padStart(2, "0");
const isoDateOffset = (days = 0) => {
  const d = new Date();
  d.setHours(0, 0, 0, 0);
  d.setDate(d.getDate() + days);
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
};

const RAW_MOVIES = [
  {
    id: 1,
    tmdbId: 27205,
    title: "Inception",
    description:
      "A skilled thief who steals corporate secrets through dream-sharing technology is given the inverse task of planting an idea into the mind of a CEO.",
    poster: "/oYuLEt3zVCKq57qu2F8dT7NIa6f.jpg",
    releaseDate: "2010-07-15",
    rating: 8.8,
    duration: 148,
    language: "English",
    genre: "Sci-Fi, Action",
    trailerKey: "YoHD9XEInc0",
  },
  {
    id: 2,
    tmdbId: 157336,
    title: "Interstellar",
    description:
      "A team of explorers travel through a wormhole in space in an attempt to ensure humanity's survival.",
    poster: "/gEU2QniE6E77NI6lCU6MctlT1vI.jpg",
    releaseDate: "2014-11-05",
    rating: 8.7,
    duration: 169,
    language: "English",
    genre: "Sci-Fi, Drama",
    trailerKey: "zSWdZVtXT7E",
  },
  {
    id: 3,
    tmdbId: 155,
    title: "The Dark Knight",
    description:
      "Batman raises the stakes in his war on crime as he faces the Joker in Gotham City.",
    poster: "/qJ2tW6WMUDux911r6m7haRef0WH.jpg",
    releaseDate: "2008-07-16",
    rating: 9.0,
    duration: 152,
    language: "English",
    genre: "Action, Crime",
    trailerKey: "EXeTwQWrcwY",
  },
  {
    id: 4,
    tmdbId: 19995,
    title: "Avatar",
    description:
      "A paraplegic Marine dispatched to the moon Pandora on a unique mission becomes torn between following orders and protecting an alien civilization.",
    poster: "/kyeqWdyUXW608qlYkRqosgbbJyK.jpg",
    releaseDate: "2009-12-18",
    rating: 7.9,
    duration: 162,
    language: "English",
    genre: "Sci-Fi, Adventure",
    trailerKey: "5PSNL1qE6VY",
  },
  {
    id: 5,
    tmdbId: 299534,
    title: "Avengers Endgame",
    description:
      "The Avengers assemble once more in order to reverse Thanos' actions and restore balance to the universe.",
    poster: "/or06FN3Dka5tukK1e9sl16pB3iy.jpg",
    releaseDate: "2019-04-26",
    rating: 8.4,
    duration: 181,
    language: "English",
    genre: "Action, Adventure",
    trailerKey: "TcMBFSGVi1c",
  },
  {
    id: 6,
    tmdbId: 634649,
    title: "Spider-Man No Way Home",
    description:
      "With Spider-Man's identity now revealed, Peter asks Doctor Strange for help, unleashing dangerous foes from other worlds.",
    poster: "/1g0dhYtq4irTY1GPXvft6k4YLjm.jpg",
    releaseDate: "2021-12-17",
    rating: 8.0,
    duration: 148,
    language: "English",
    genre: "Action, Adventure",
    trailerKey: "JfVOs4VSpmA",
  },
  {
    id: 7,
    tmdbId: 693134,
    title: "Dune Part Two",
    description:
      "Paul Atreides unites with Chani and the Fremen while seeking revenge against the conspirators who destroyed his family.",
    poster: "/1pdfLvkbY9ohJlCjQH2CZjjYVvJ.jpg",
    releaseDate: "2024-03-01",
    rating: 8.5,
    duration: 166,
    language: "English",
    genre: "Sci-Fi, Adventure",
    trailerKey: "Way9Dexny3w",
  },
  {
    id: 8,
    tmdbId: 872585,
    title: "Oppenheimer",
    description:
      "The story of American scientist J. Robert Oppenheimer and his role in the development of the atomic bomb.",
    poster: "/ptpr0kGAckfQkJeJIt8st5dglvd.jpg",
    releaseDate: "2023-07-21",
    rating: 8.3,
    duration: 180,
    language: "English",
    genre: "Drama, History",
    trailerKey: "uYPbbksJxIg",
  },
  {
    id: 9,
    tmdbId: 579974,
    title: "RRR",
    description:
      "A fearless revolutionary and an officer in the British force join hands to chart a new path of freedom against the despotic rulers.",
    poster: "/nEufeZlyAOLqO2brrs0yeF1lgXX.jpg",
    releaseDate: "2022-03-25",
    rating: 7.8,
    duration: 187,
    language: "Telugu",
    genre: "Action, Drama",
    trailerKey: "NgBoMjy386M",
  },
  {
    id: 10,
    tmdbId: 587412,
    title: "KGF Chapter 2",
    description:
      "In the blood-soaked Kolar Gold Fields, Rocky's name strikes fear into his foes as he faces formidable new enemies.",
    poster: "/khNVygolU0TxLIDWff5tQlAhZ23.jpg",
    releaseDate: "2022-04-14",
    rating: 8.2,
    duration: 168,
    language: "Kannada",
    genre: "Action, Crime",
    trailerKey: "JKa05nyUmuQ",
  },
  {
    id: 11,
    tmdbId: 20453,
    title: "3 Idiots",
    description:
      "Three engineering students challenge the rigid education system and learn to follow their passions.",
    poster: "/66A9MqXOyVFCssoloscw79z8Tew.jpg",
    releaseDate: "2009-12-25",
    rating: 8.4,
    duration: 170,
    language: "Hindi",
    genre: "Comedy, Drama",
    trailerKey: "xvszmNXdM4w",
  },
  {
    id: 12,
    tmdbId: 475557,
    title: "Joker",
    description:
      "During the 1980s, a failed stand-up comedian is driven insane and turns to a life of crime and chaos in Gotham City.",
    poster: "/udDclJoHjfjb8Ekgsd4FDteOkCU.jpg",
    releaseDate: "2019-10-04",
    rating: 8.2,
    duration: 122,
    language: "English",
    genre: "Crime, Drama",
    trailerKey: "zAGVQLHvwOY",
  },
  {
    id: 13,
    tmdbId: 361743,
    title: "Top Gun Maverick",
    description:
      "After more than thirty years of service as one of the Navy's top aviators, Maverick trains a new generation of pilots.",
    poster: "/62HCnUTziyWcpDaBO2i1DX17ljH.jpg",
    releaseDate: "2022-05-27",
    rating: 8.2,
    duration: 130,
    language: "English",
    genre: "Action, Drama",
    trailerKey: "giXco2jaZ_4",
  },
  {
    id: 14,
    tmdbId: 414906,
    title: "The Batman",
    description:
      "When a sadistic serial killer begins murdering key political figures in Gotham, Batman investigates the city's hidden corruption.",
    poster: "/74xTEgt7R36Fpooo50r9T25onhq.jpg",
    releaseDate: "2022-03-04",
    rating: 7.8,
    duration: 176,
    language: "English",
    genre: "Action, Crime",
    trailerKey: "mqqft2x_Aa4",
  },
  {
    id: 15,
    tmdbId: 354912,
    title: "Coco",
    description:
      "Aspiring musician Miguel enters the Land of the Dead to find his great-great-grandfather and unlock the real story behind his family's history.",
    poster: "/gGEsBPAijhVUFoiNpgZXqRVWJt2.jpg",
    releaseDate: "2017-11-22",
    rating: 8.4,
    duration: 105,
    language: "English",
    genre: "Animation, Family",
    trailerKey: "Ga6RYejo6Hk",
  },
  {
    id: 16,
    tmdbId: 360814,
    title: "Dangal",
    description:
      "Former wrestler Mahavir Singh Phogat trains his young daughters to become world-class wrestlers.",
    poster: "/cJRPOLE3Gz4jTq0gkldC8Wn7aql.jpg",
    releaseDate: "2016-12-23",
    rating: 8.3,
    duration: 161,
    language: "Hindi",
    genre: "Drama, Sport",
    trailerKey: "x_7YlGv9u1g",
  },
  {
    id: 17,
    tmdbId: 872906,
    title: "Jawan",
    description:
      "A man is driven by a personal vendetta to rectify the wrongs in society while keeping a promise made years ago.",
    poster: "/jFt1gS4BGHs88W5Q4Zx1f5wJz7x.jpg",
    releaseDate: "2023-09-07",
    rating: 7.0,
    duration: 169,
    language: "Hindi",
    genre: "Action, Thriller",
    trailerKey: "COv52Qyctws",
  },
];

const movies = RAW_MOVIES.map((m) => ({
  id: m.id,
  tmdbId: m.tmdbId,
  title: m.title,
  description: m.description,
  posterUrl: `https://image.tmdb.org/t/p/w500${m.poster}`,
  backdropUrl: `https://image.tmdb.org/t/p/w1280${m.poster}`,
  releaseDate: m.releaseDate,
  rating: m.rating,
  duration: m.duration,
  language: m.language,
  genre: m.genre,
  trailerKey: m.trailerKey,
  status: "ACTIVE",
  source: "TMDB",
  archived: false,
  excluded: false,
  protectedMovie: false,
  castJson: "[]",
}));

const locations = [
  { id: 1, city: "Bengaluru", state: "Karnataka", country: "India" },
  { id: 2, city: "Mysuru", state: "Karnataka", country: "India" },
  { id: 3, city: "Hyderabad", state: "Telangana", country: "India" },
  { id: 4, city: "Chennai", state: "Tamil Nadu", country: "India" },
  { id: 5, city: "Mumbai", state: "Maharashtra", country: "India" },
];

const locationByCity = new Map(
  locations.map((l) => [l.city.toLowerCase(), l])
);

const RAW_THEATRES = [
  ["Bengaluru", "PVR Orion Mall"],
  ["Bengaluru", "INOX Garuda Mall"],
  ["Bengaluru", "Cinepolis Royal Meenakshi"],
  ["Bengaluru", "PVR Nexus Koramangala"],
  ["Bengaluru", "INOX Mantri Square"],
  ["Mysuru", "DRC Cinemas"],
  ["Mysuru", "INOX Mall of Mysore"],
  ["Mysuru", "PVR Forum Centre City"],
  ["Hyderabad", "PVR Prasads"],
  ["Hyderabad", "AMB Cinemas"],
  ["Hyderabad", "PVR Next Galleria"],
  ["Hyderabad", "Asian Cinemas"],
  ["Hyderabad", "Cinepolis Manjeera"],
  ["Chennai", "PVR VR Chennai"],
  ["Chennai", "AGS Cinemas"],
  ["Chennai", "Sathyam Cinemas"],
  ["Chennai", "Luxe Cinemas"],
  ["Chennai", "SPI Palazzo"],
  ["Mumbai", "PVR ICON Phoenix"],
  ["Mumbai", "INOX Megaplex"],
  ["Mumbai", "Cinepolis Andheri"],
  ["Mumbai", "PVR Juhu"],
  ["Mumbai", "INOX Nariman Point"],
];

const theatres = RAW_THEATRES.map(([city, name], index) => {
  const location = locationByCity.get(city.toLowerCase());
  return {
    id: index + 1,
    name,
    totalSeats: 120,
    location,
    locationId: location.id,
    city: location.city,
    state: location.state,
    verified: true,
    verificationStatus: "APPROVED",
  };
});

// Generate shows for today + next 6 days across theatres and movies.
const SHOW_TIMES = ["10:00", "13:30", "17:00", "20:30"];
const shows = [];
const seatsByShowId = new Map();
let nextShowId = 1;
let nextSeatId = 1;

function ensureSeatsForShow(show) {
  if (seatsByShowId.has(show.id)) return seatsByShowId.get(show.id);
  const rows = ["A", "B", "C", "D", "E", "F", "G", "H"];
  const cols = 10;
  const list = [];
  for (let r = 0; r < rows.length; r++) {
    for (let c = 1; c <= cols; c++) {
      list.push({
        id: nextSeatId++,
        seatNumber: `${rows[r]}${c}`,
        booked: (show.id + r * 3 + c) % 13 === 0,
        showId: show.id,
      });
    }
  }
  seatsByShowId.set(show.id, list);
  return list;
}

for (let tIdx = 0; tIdx < theatres.length; tIdx++) {
  const theatre = theatres[tIdx];
  for (let day = 0; day < 4; day++) {
    const showDate = isoDateOffset(day);
    for (let slot = 0; slot < SHOW_TIMES.length; slot++) {
      const movie = movies[(tIdx * 3 + day * 4 + slot) % movies.length];
      const showTime = SHOW_TIMES[slot];
      const show = {
        id: nextShowId++,
        movie,
        theatre,
        showDate,
        showTime: `${showDate}T${showTime}:00`,
        startTime: showTime,
        ticketPrice: 180 + slot * 40,
        status: "SCHEDULED",
        totalSeats: 80,
      };
      shows.push(show);
    }
  }
}

// Users & Sessions (in-memory mock auth)
const users = new Map();
const sessions = new Map();
let nextUserId = 1;

function createSessionUser({ name, email, role = "USER", password = "" }) {
  const normalized = email.trim().toLowerCase();
  const user = {
    id: nextUserId++,
    name: name || normalized.split("@")[0],
    email: normalized,
    role,
    password,
    phone: "",
    createdAt: new Date().toISOString(),
  };
  users.set(normalized, user);
  return user;
}

function issueToken(user) {
  const token = `demo_${crypto.randomBytes(18).toString("hex")}`;
  sessions.set(token, user.email);
  return {
    token,
    id: user.id,
    name: user.name,
    email: user.email,
    role: user.role,
  };
}

// Seed default demo users for role exploration.
createSessionUser({
  name: "Demo Customer",
  email: "demo@srhcinepass.local",
  role: "USER",
  password: "password",
});
createSessionUser({
  name: "Demo Admin",
  email: "admin@srhcinepass.local",
  role: "ADMIN",
  password: "password",
});

function getAuthUser(req) {
  const auth = req.headers.authorization || "";
  if (auth.startsWith("Bearer ")) {
    const token = auth.slice(7).trim();
    const email = sessions.get(token);
    if (!email) return null;
    req.authToken = token;
    req.authViaCookie = false;
    return users.get(email) || null;
  }
  const cookies = parseCookies(req.headers.cookie);
  const cookieToken = cookies[SESSION_COOKIE_NAME];
  if (!cookieToken) return null;
  const email = sessions.get(cookieToken);
  if (!email) return null;
  req.authToken = cookieToken;
  req.authViaCookie = true;
  return users.get(email) || null;
}

const bookings = [];
const tickets = [];
const reviews = [];
const vibeVotes = [];
const interactionsByUser = new Map();
const preferencesByUser = new Map();
const notificationsByUser = new Map();
const supportTickets = [];
const aiConversations = [];
const pendingVerifications = [];
const rewardStateByUser = new Map();
let nextBookingId = 1;
let nextReviewId = 1;
let nextSupportId = 1;

function getRewardState(userId) {
  if (!rewardStateByUser.has(userId)) {
    rewardStateByUser.set(userId, {
      pointsBalance: 250,
      lifetimePoints: 250,
      tier: "SILVER",
      referralCode: `SRH${String(userId).padStart(4, "0")}`,
      transactions: [],
      coupons: [],
      referrals: [],
    });
  }
  return rewardStateByUser.get(userId);
}

// ============================================================================
// Health
// ============================================================================
app.get("/api/health", (_req, res) => {
  res.json({ status: "UP", mode: "in-memory-mock" });
});
app.get("/api/health/live", (_req, res) => {
  res.json({ status: "UP" });
});
app.get("/api/health/ready", (_req, res) => {
  res.json({
    status: "UP",
    mode: "in-memory-mock",
    catalogue: { movies: movies.length, theatres: theatres.length },
  });
});

// ============================================================================
// Auth
// ============================================================================
app.post("/api/auth/login", (req, res) => {
  const { email, password } = req.body || {};
  if (!email) return res.status(400).json({ message: "Email is required" });
  const key = String(email).trim().toLowerCase();
  let user = users.get(key);
  if (!user) {
    // Allow signing in with any email in the local preview environment.
    user = createSessionUser({
      name: key.split("@")[0].replace(/[._-]/g, " "),
      email: key,
      role: "USER",
      password: String(password || ""),
    });
  }
  const session = issueToken(user);
  setSessionCookie(res, session.token);
  return res.json(session);
});

app.post("/api/auth/logout", (req, res) => {
  const auth = req.headers.authorization || "";
  if (auth.startsWith("Bearer ")) {
    sessions.delete(auth.slice(7).trim());
  }
  const cookies = parseCookies(req.headers.cookie);
  if (cookies[SESSION_COOKIE_NAME]) {
    sessions.delete(cookies[SESSION_COOKIE_NAME]);
  }
  clearSessionCookie(res);
  return res.json({ message: "Signed out" });
});

app.post("/api/auth/signup", (req, res) => {
  const { name, email, password, role } = req.body || {};
  if (!email) return res.status(400).json({ message: "Email is required" });
  const key = String(email).trim().toLowerCase();
  const user =
    users.get(key) ||
    createSessionUser({
      name: name || key.split("@")[0],
      email: key,
      role: role === "THEATRE_OWNER" ? "THEATRE_OWNER" : "USER",
      password: String(password || ""),
    });
  // Return both token (if UI logs in directly) and otpRequired=false for preview mode.
  const session = issueToken(user);
  setSessionCookie(res, session.token);
  return res.json({
    ...session,
    otpRequired: false,
    message: "Account created (local preview mode).",
  });
});

app.post("/api/auth/signup/verify", (req, res) => {
  const { email } = req.body || {};
  const key = String(email || "demo@srhcinepass.local").trim().toLowerCase();
  const user = users.get(key) || createSessionUser({ email: key });
  const session = issueToken(user);
  setSessionCookie(res, session.token);
  return res.json(session);
});

app.post("/api/auth/signup/resend", (_req, res) => {
  res.json({ message: "Verification code resent (mocked in preview)." });
});

app.post("/api/auth/password-reset/request", (_req, res) => {
  res.json({ message: "Password reset code sent (mocked in preview)." });
});

app.post("/api/auth/password-reset/verify", (_req, res) => {
  res.json({ message: "Password updated (mocked in preview)." });
});

app.post("/api/auth/oauth/google", (_req, res) => {
  const user = users.get("demo@srhcinepass.local");
  const session = issueToken(user);
  setSessionCookie(res, session.token);
  res.json(session);
});

app.get("/api/auth/me", (req, res) => {
  const user = getAuthUser(req);
  if (!user) return res.status(401).json({ message: "Authentication required" });
  res.json({
    id: user.id,
    name: user.name,
    email: user.email,
    role: user.role,
  });
});

// ============================================================================
// Showcase, Movies, Locations, Theatres, Shows, Seats
// ============================================================================
app.get("/api/showcase/featured", (_req, res) => {
  res.json({
    movies: movies.slice(0, 6).map((m) => ({
      id: m.id,
      title: m.title,
      posterUrl: m.posterUrl,
      backdropUrl: m.backdropUrl,
      genre: m.genre,
      rating: m.rating,
      releaseDate: m.releaseDate,
    })),
    updatedAt: new Date().toISOString(),
  });
});

const MAX_PAGE_SIZE = 50;
app.get("/api/movies", (req, res) => {
  const hasPagination = req.query.page !== undefined || req.query.size !== undefined;
  const search = String(req.query.search || "").trim().toLowerCase();
  const filteredMovies = search
    ? movies.filter((m) => String(m.title || "").toLowerCase().includes(search))
    : movies;

  if (!hasPagination) {
    return res.json(filteredMovies);
  }
  const page = Math.max(0, Number.parseInt(String(req.query.page ?? "0"), 10) || 0);
  const requestedSize = Number.parseInt(String(req.query.size ?? "12"), 10) || 12;
  const size = Math.max(1, Math.min(requestedSize, MAX_PAGE_SIZE));
  const totalElements = filteredMovies.length;
  const totalPages = Math.max(1, Math.ceil(totalElements / size));
  const start = page * size;
  return res.json({
    content: filteredMovies.slice(start, start + size),
    page,
    size,
    maxPageSize: MAX_PAGE_SIZE,
    totalElements,
    totalPages,
  });
});

app.get("/api/movies/:id", (req, res) => {
  const id = Number(req.params.id);
  const movie = movies.find((m) => m.id === id);
  if (!movie) return res.status(404).json({ message: "Movie not found" });
  res.json(movie);
});

app.get("/api/locations", (_req, res) => res.json(locations));

app.get("/api/theatres", (_req, res) => res.json(theatres));
app.get("/api/theatres/my", (req, res) => {
  const user = getAuthUser(req);
  if (!user) return res.status(401).json({ message: "Authentication required" });
  return res.json(theatres.slice(0, 2));
});
app.get("/api/theatres/location/:id", (req, res) => {
  const locId = Number(req.params.id);
  res.json(theatres.filter((t) => t.location?.id === locId));
});
app.get("/api/theatres/:id", (req, res) => {
  const t = theatres.find((x) => x.id === Number(req.params.id));
  if (!t) return res.status(404).json({ message: "Theatre not found" });
  res.json(t);
});
app.post("/api/theatres", (req, res) => {
  const loc =
    locations.find((l) => l.id === Number(req.body?.locationId)) ||
    locations[0];
  const theatre = {
    id: theatres.length + 1,
    name: req.body?.name || "New Theatre",
    totalSeats: Number(req.body?.totalSeats || 120),
    location: loc,
    locationId: loc.id,
    city: loc.city,
    state: loc.state,
    verified: true,
    verificationStatus: "APPROVED",
  };
  theatres.push(theatre);
  res.status(201).json(theatre);
});
app.put("/api/theatres/:id", (req, res) => {
  const t = theatres.find((x) => x.id === Number(req.params.id));
  if (!t) return res.status(404).json({ message: "Theatre not found" });
  Object.assign(t, req.body || {});
  res.json(t);
});
app.delete("/api/theatres/:id", (req, res) => {
  const idx = theatres.findIndex((x) => x.id === Number(req.params.id));
  if (idx !== -1) theatres.splice(idx, 1);
  res.status(204).end();
});

// Show discovery routes (must appear before /api/shows/:id)
app.get("/api/shows/discover/movies/:movieId/cities", (req, res) => {
  const movieId = Number(req.params.movieId);
  const matchingShows = shows.filter((s) => s.movie.id === movieId);
  const cityIds = new Set(matchingShows.map((s) => s.theatre.location.id));
  const list = locations
    .filter((l) => cityIds.has(l.id))
    .map((l) => ({
      id: l.id,
      locationId: l.id,
      city: l.city,
      state: l.state,
      country: l.country,
      theatreCount: new Set(
        matchingShows
          .filter((s) => s.theatre.location.id === l.id)
          .map((s) => s.theatre.id)
      ).size,
    }));
  res.json(list.length ? list : locations.slice(0, 2));
});

app.get(
  "/api/shows/discover/movies/:movieId/cities/:locationId/theatres",
  (req, res) => {
    const movieId = Number(req.params.movieId);
    const locationId = Number(req.params.locationId);
    const matching = shows.filter(
      (s) => s.movie.id === movieId && s.theatre.location.id === locationId
    );
    const seen = new Set();
    const result = [];
    for (const s of matching) {
      if (!seen.has(s.theatre.id)) {
        seen.add(s.theatre.id);
        result.push({
          id: s.theatre.id,
          theatreId: s.theatre.id,
          name: s.theatre.name,
          theatreName: s.theatre.name,
          city: s.theatre.location.city,
          location: s.theatre.location,
          totalSeats: s.theatre.totalSeats,
        });
      }
    }
    res.json(result);
  }
);

app.get(
  "/api/shows/discover/movies/:movieId/theatres/:theatreId/dates",
  (req, res) => {
    const movieId = Number(req.params.movieId);
    const theatreId = Number(req.params.theatreId);
    const dates = [
      ...new Set(
        shows
          .filter((s) => s.movie.id === movieId && s.theatre.id === theatreId)
          .map((s) => s.showDate)
      ),
    ].sort();
    res.json(dates.map((date) => ({ date, showDate: date })));
  }
);

app.get(
  "/api/shows/discover/movies/:movieId/theatres/:theatreId/dates/:date",
  (req, res) => {
    const movieId = Number(req.params.movieId);
    const theatreId = Number(req.params.theatreId);
    const { date } = req.params;
    const list = shows
      .filter(
        (s) =>
          s.movie.id === movieId &&
          s.theatre.id === theatreId &&
          s.showDate === date
      )
      .map((s) => {
        const seats = ensureSeatsForShow(s);
        const availableSeats = seats.filter((x) => !x.booked).length;
        return {
          id: s.id,
          showId: s.id,
          showDate: s.showDate,
          showTime: s.startTime,
          time: s.startTime,
          ticketPrice: s.ticketPrice,
          availableSeats,
          totalSeats: seats.length,
          status: s.status,
          bookable: availableSeats > 0,
        };
      });
    res.json(list);
  }
);

app.get("/api/shows", (req, res) => {
  if (String(req.query.upcomingOnly).toLowerCase() === "true") {
    const todayIst = new Intl.DateTimeFormat("en-CA", {
      timeZone: "Asia/Kolkata",
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
    }).format(new Date());
    const excluded = new Set(["ARCHIVED", "CANCELLED", "EXPIRED"]);
    return res.json(
      shows.filter((s) => {
        const status = String(s.status || "SCHEDULED").toUpperCase();
        const movieStatus = String(s.movie?.status || "ACTIVE").toUpperCase();
        const showDate = String(s.showDate || "").slice(0, 10);
        return (
          !excluded.has(status) &&
          movieStatus !== "ARCHIVED" &&
          (!showDate || showDate >= todayIst)
        );
      })
    );
  }
  return res.json(shows);
});
app.get("/api/shows/theatre/:theatreId", (req, res) => {
  res.json(shows.filter((s) => s.theatre.id === Number(req.params.theatreId)));
});
app.get("/api/shows/theatre/:theatreId/date/:date", (req, res) => {
  res.json(
    shows.filter(
      (s) =>
        s.theatre.id === Number(req.params.theatreId) &&
        s.showDate === req.params.date
    )
  );
});
app.get("/api/shows/:id", (req, res) => {
  const show = shows.find((s) => s.id === Number(req.params.id));
  if (!show) return res.status(404).json({ message: "Show not found" });
  res.json(show);
});
app.get("/api/shows/:id/seats", (req, res) => {
  const show = shows.find((s) => s.id === Number(req.params.id));
  if (!show) return res.status(404).json({ message: "Show not found" });
  res.json(ensureSeatsForShow(show));
});
app.get("/api/shows/:id/availability", (req, res) => {
  const show = shows.find((s) => s.id === Number(req.params.id));
  if (!show) return res.status(404).json({ message: "Show not found" });
  const seats = ensureSeatsForShow(show);
  const availableSeats = seats.filter((x) => !x.booked).length;
  res.json({
    showId: show.id,
    status: show.status,
    bookable: availableSeats > 0,
    totalSeats: seats.length,
    availableSeats,
    bookedSeats: seats.length - availableSeats,
  });
});

app.get("/api/seats/preferences", (_req, res) => {
  res.json({
    preferredViewingArea: "MIDDLE",
    preferredSeatCategory: "REGULAR",
    accessibilityNeeded: false,
    allowAdjacent: true,
    allowSameRow: true,
    allowNearby: true,
  });
});
app.put("/api/seats/preferences", (req, res) => res.json(req.body || {}));
app.get("/api/seats/:showId/recommendations", (req, res) => {
  const show = shows.find((s) => s.id === Number(req.params.showId));
  if (!show) return res.status(404).json({ message: "Show not found" });
  const count = Math.max(1, Number(req.query.numberOfSeats || 2));
  const seats = ensureSeatsForShow(show).filter((s) => !s.booked);
  const chosen = seats.slice(0, count);
  res.json({
    recommendedSeats: chosen.map((s) => ({
      seatId: s.id,
      seatNumber: s.seatNumber,
      score: 92,
      reason: "Balanced center-row view",
    })),
    message:
      chosen.length >= count
        ? "Recommended best available seats."
        : "Limited seats remaining.",
  });
});

// ============================================================================
// Recommendations
// ============================================================================
const toRecItem = (m) => ({
  id: m.id,
  movieId: m.id,
  title: m.title,
  posterUrl: m.posterUrl,
  backdropUrl: m.backdropUrl,
  rating: m.rating,
  genre: m.genre,
  language: m.language,
  releaseDate: m.releaseDate,
  duration: m.duration,
  reason: "Popular with moviegoers",
});

app.get("/api/recommendations/home", (_req, res) => {
  res.json({
    personalized: false,
    hasPreferences: false,
    preferences: { favoriteGenres: [], preferredLanguages: [] },
    sections: [
      {
        key: "trending",
        title: "Trending For You",
        subtitle: "What viewers are watching right now.",
        items: movies.slice(0, 8).map(toRecItem),
      },
      {
        key: "for-you",
        title: "Top Rated Picks",
        subtitle: "Critically acclaimed titles on SRH CinePass.",
        items: [...movies]
          .sort((a, b) => b.rating - a.rating)
          .slice(0, 8)
          .map(toRecItem),
      },
    ],
  });
});
app.get("/api/recommendations/for-you", (req, res) => {
  const limit = Number(req.query.limit || 12);
  res.json(movies.slice(0, limit).map(toRecItem));
});
app.get("/api/recommendations/trending", (req, res) => {
  const limit = Number(req.query.limit || 12);
  res.json(movies.slice(0, limit).map(toRecItem));
});
app.get("/api/recommendations/similar/:movieId", (req, res) => {
  const movieId = Number(req.params.movieId);
  const limit = Number(req.query.limit || 12);
  res.json(movies.filter((m) => m.id !== movieId).slice(0, limit).map(toRecItem));
});
app.get("/api/recommendations/genres", (_req, res) => {
  res.json({
    genres: ["Action", "Adventure", "Comedy", "Crime", "Drama", "Sci-Fi", "Thriller"].map(
      (name) => ({ name, value: name })
    ),
    languages: ["English", "Hindi", "Telugu", "Kannada", "Tamil"],
  });
});
app.get("/api/recommendations/preferences", (req, res) => {
  const user = getAuthUser(req);
  res.json(
    (user && preferencesByUser.get(user.id)) || {
      favoriteGenres: [],
      preferredLanguages: [],
    }
  );
});
app.put("/api/recommendations/preferences", (req, res) => {
  const user = getAuthUser(req);
  if (user) preferencesByUser.set(user.id, req.body || {});
  res.json(req.body || {});
});
app.post("/api/recommendations/interactions", (req, res) => {
  const user = getAuthUser(req);
  const { movieId, type } = req.body || {};
  if (user && movieId) {
    const map = interactionsByUser.get(user.id) || new Map();
    map.set(Number(movieId), { ...(map.get(Number(movieId)) || {}), [type]: true });
    interactionsByUser.set(user.id, map);
  }
  res.json({ movieId: Number(movieId), type, recorded: true });
});
app.get("/api/recommendations/interactions/:movieId", (req, res) => {
  const user = getAuthUser(req);
  const state =
    user && interactionsByUser.get(user.id)?.get(Number(req.params.movieId));
  res.json(state || { liked: false, disliked: false, watchlisted: false });
});
app.get("/api/recommendations/watchlist", (_req, res) => res.json([]));

// ============================================================================
// Bookings & Tickets
// ============================================================================
app.get("/api/bookings/me", (req, res) => {
  const user = getAuthUser(req);
  if (!user) return res.json([]);
  res.json(bookings.filter((b) => b.userId === user.id));
});
app.get("/api/bookings/owner/me", (_req, res) => res.json(bookings));
app.get("/api/bookings", (_req, res) => res.json(bookings));
app.post("/api/bookings", (req, res) => {
  const user = getAuthUser(req);
  const show = shows.find((s) => s.id === Number(req.body?.showId));
  const seatIds = Array.isArray(req.body?.seatIds) ? req.body.seatIds : [];
  const totalAmount = show ? seatIds.length * show.ticketPrice : 0;
  const booking = {
    id: nextBookingId++,
    userId: user?.id || 0,
    showId: show?.id,
    movieTitle: show?.movie?.title || "Movie",
    theatreName: show?.theatre?.name || "Theatre",
    showDate: show?.showDate,
    showTime: show?.startTime,
    seats: seatIds,
    totalAmount,
    status: "CONFIRMED",
    bookingDate: new Date().toISOString(),
  };
  bookings.push(booking);
  res.status(201).json(booking);
});
app.post("/api/bookings/create-order", (_req, res) => {
  res.status(503).json({
    message:
      "Online Razorpay checkout is disabled in this local preview environment. Configure RAZORPAY_KEY_ID and backend to enable live payments.",
  });
});
app.post("/api/bookings/cancel/:id", (req, res) => {
  const b = bookings.find((x) => x.id === Number(req.params.id));
  if (b) b.status = "CANCELLED";
  res.json({ cancelled: true });
});

app.get("/api/tickets/me", (req, res) => {
  const user = getAuthUser(req);
  if (!user) return res.json([]);
  res.json(tickets.filter((t) => t.userId === user.id));
});
app.get("/api/tickets/:ticketId", (req, res) => {
  const t = tickets.find((x) => String(x.ticketId) === req.params.ticketId);
  if (!t) return res.status(404).json({ message: "Ticket not found" });
  res.json(t);
});

// ============================================================================
// Rewards, Profile, Notifications
// ============================================================================
app.get("/api/rewards/summary", (req, res) => {
  const user = getAuthUser(req);
  if (!user) return res.status(401).json({ message: "Authentication required" });
  const r = getRewardState(user.id);
  res.json({
    pointsBalance: r.pointsBalance,
    lifetimePoints: r.lifetimePoints,
    tier: r.tier,
    referralCode: r.referralCode,
  });
});
app.get("/api/rewards/transactions", (req, res) => {
  const user = getAuthUser(req);
  if (!user) return res.json([]);
  res.json(getRewardState(user.id).transactions);
});
app.get("/api/rewards/coupons", (req, res) => {
  const user = getAuthUser(req);
  if (!user) return res.json([]);
  res.json(getRewardState(user.id).coupons);
});
app.post("/api/rewards/preview", (req, res) => {
  const subtotal = Number(req.body?.subtotal || 0);
  res.json({
    originalAmount: subtotal,
    discountAmount: 0,
    finalAmount: subtotal,
    pointsUsed: 0,
    valid: true,
  });
});
app.get("/api/rewards/referral", (req, res) => {
  const user = getAuthUser(req);
  if (!user) return res.status(401).json({ message: "Authentication required" });
  const r = getRewardState(user.id);
  res.json({ referralCode: r.referralCode, referrals: r.referrals });
});

app.get("/api/users/me", (req, res) => {
  const user = getAuthUser(req);
  if (!user) return res.status(401).json({ message: "Authentication required" });
  res.json({
    id: user.id,
    name: user.name,
    email: user.email,
    phone: user.phone || "",
    role: user.role,
    createdAt: user.createdAt,
  });
});
app.put("/api/users/me", (req, res) => {
  const user = getAuthUser(req);
  if (!user) return res.status(401).json({ message: "Authentication required" });
  if (req.body?.name) user.name = req.body.name;
  if (typeof req.body?.phone === "string") user.phone = req.body.phone;
  res.json({ id: user.id, name: user.name, email: user.email, phone: user.phone, role: user.role });
});
app.post("/api/users/me/password", (_req, res) => {
  res.json({ message: "Password updated (local preview mode)." });
});
app.delete("/api/users/me", (req, res) => {
  const user = getAuthUser(req);
  if (user) users.delete(user.email);
  res.status(204).end();
});

app.get("/api/notifications", (req, res) => {
  const user = getAuthUser(req);
  const items = user ? notificationsByUser.get(user.id) || [] : [];
  res.json({ content: items, totalElements: items.length, totalPages: 1, number: 0 });
});
app.get("/api/notifications/unread-count", (req, res) => {
  const user = getAuthUser(req);
  const items = user ? notificationsByUser.get(user.id) || [] : [];
  const count = items.filter((n) => !n.read).length;
  res.json({ count, unreadCount: count });
});
app.get("/api/notifications/preferences", (_req, res) => {
  res.json({
    bookingUpdates: true,
    reminders: true,
    rewards: true,
    offers: true,
    watchlist: true,
  });
});
app.put("/api/notifications/preferences", (req, res) => res.json(req.body || {}));
app.patch("/api/notifications/read-all", (_req, res) => res.json({ updated: 0 }));
app.patch("/api/notifications/:id/read", (_req, res) => res.json({ read: true }));
app.delete("/api/notifications/:id", (_req, res) => res.status(204).end());
app.delete("/api/notifications", (_req, res) => res.status(204).end());

// ============================================================================
// Reviews & Vibes
// ============================================================================
app.get("/api/reviews/movies/:movieId/summary", (req, res) => {
  const list = reviews.filter((r) => r.movieId === Number(req.params.movieId));
  const average = list.length
    ? list.reduce((a, b) => a + Number(b.rating || 0), 0) / list.length
    : 0;
  res.json({ averageRating: average, totalReviews: list.length, distribution: {} });
});
app.get("/api/reviews/movies/:movieId", (req, res) => {
  const list = reviews.filter((r) => r.movieId === Number(req.params.movieId));
  res.json({ content: list, totalElements: list.length, totalPages: 1, number: 0 });
});
app.get("/api/reviews/movies/:movieId/mine", (_req, res) => res.json(null));
app.get("/api/reviews/mine", (_req, res) =>
  res.json({ content: [], totalElements: 0, totalPages: 0, number: 0 })
);
app.get("/api/reviews/eligibility/movies/:movieId", (_req, res) =>
  res.json({ eligible: true, reason: "LOCAL_PREVIEW" })
);
app.post("/api/reviews/movies/:movieId", (req, res) => {
  const user = getAuthUser(req);
  const review = {
    id: nextReviewId++,
    movieId: Number(req.params.movieId),
    userName: user?.name || "Guest",
    rating: Number(req.body?.rating || 4),
    title: req.body?.title || "",
    comment: req.body?.comment || "",
    helpfulCount: 0,
    createdAt: new Date().toISOString(),
  };
  reviews.unshift(review);
  res.status(201).json(review);
});

app.get("/api/vibes/movies/mine", (_req, res) => res.json([]));
app.get("/api/vibes/movies/:movieId", (req, res) => {
  const movieId = Number(req.params.movieId);
  const votes = vibeVotes.filter((v) => v.movieId === movieId);
  res.json({ movieId, totalVotes: votes.length, counts: {}, userVote: null });
});
app.post("/api/vibes/movies/:movieId", (req, res) => {
  const movieId = Number(req.params.movieId);
  vibeVotes.push({ movieId, ...(req.body || {}) });
  res.json({ movieId, saved: true });
});

// ============================================================================
// Support & AI Chat
// ============================================================================
app.get("/api/support/tickets", (_req, res) => res.json(supportTickets));
app.post("/api/support/tickets", (req, res) => {
  const ticket = {
    id: nextSupportId++,
    status: "OPEN",
    priority: req.body?.priority || "MEDIUM",
    subject: req.body?.subject || "Support request",
    messages: [],
    createdAt: new Date().toISOString(),
  };
  supportTickets.unshift(ticket);
  res.status(201).json(ticket);
});
app.get("/api/support/notifications", (_req, res) => res.json([]));
app.get("/api/support/notifications/unread-count", (_req, res) =>
  res.json({ unreadCount: 0, count: 0 })
);
app.post("/api/support/notifications/read-all", (_req, res) =>
  res.json({ updated: 0 })
);

app.get("/api/ai/conversations", (_req, res) => res.json(aiConversations));
app.post("/api/ai/chat", (req, res) => {
  const msg = String(req.body?.message || "").trim();
  const reply = msg
    ? `Local preview mode: The Spring Boot Gemini backend is not running in this environment. You can browse ${movies.length} seeded movies across ${locations.length} cities right now!`
    : "Ask me about movies, theatres, or showtimes.";
  res.json({
    conversationId: req.body?.conversationId || 1,
    reply,
    message: reply,
  });
});

// ============================================================================
// Admin / Owner / Staff stubs
// ============================================================================
app.get("/api/theatre-verification/pending", (_req, res) =>
  res.json(pendingVerifications)
);
app.get("/api/theatre-verification/my", (_req, res) => res.json([]));
app.get("/api/admin/movies", (_req, res) => res.json(movies));
app.get("/api/admin/movies/imported", (_req, res) => res.json(movies));
app.get("/api/admin/movies/sync-status", (_req, res) =>
  res.json({ enabled: false, lastRunAt: null, message: "Local preview mode" })
);
app.get("/api/admin/automation/runs", (_req, res) => res.json([]));
app.get("/api/admin/automation/config", (_req, res) =>
  res.json({ syncEnabled: false, retirementEnabled: false })
);
app.get("/api/admin/refunds", (_req, res) => res.json([]));
app.get("/api/admin/staff", (_req, res) => res.json([]));
app.get("/api/admin/support/tickets", (_req, res) => res.json(supportTickets));
app.get("/api/admin/reviews", (_req, res) =>
  res.json({ content: reviews, totalElements: reviews.length, totalPages: 1 })
);
app.get("/api/admin/reviews/reports", (_req, res) =>
  res.json({ content: [], totalElements: 0, totalPages: 0 })
);

// Catch-all for any unmigrated /api/* endpoints
app.all("/api/*", (req, res) => {
  res.status(501).json({
    error: "Not yet migrated",
    message: `Endpoint ${req.method} ${req.path} is part of the original Spring Boot backend.`,
  });
});

// ============================================================================
// Static Frontend + SPA Fallback + Error Handler + Graceful Shutdown
// ============================================================================
app.use(
  express.static(CLIENT_DIST, {
    setHeaders: (res, filePath) => {
      if (filePath.includes(`${path.sep}assets${path.sep}`)) {
        res.setHeader("Cache-Control", "public, max-age=31536000, immutable");
      } else if (filePath.endsWith(".html")) {
        res.setHeader("Cache-Control", "no-cache");
      }
    },
  })
);
app.get("*", (_req, res) => {
  res.setHeader("Cache-Control", "no-cache");
  res.sendFile(path.join(CLIENT_DIST, "index.html"));
});

// Consistent JSON error handler that never leaks internal stack traces.
app.use((err, req, res, _next) => {
  const status = Number(err?.status || err?.statusCode || 500);
  console.log(
    JSON.stringify({
      ts: new Date().toISOString(),
      level: "error",
      event: "unhandled_error",
      requestId: req.requestId,
      status,
      name: err?.name || "Error",
    })
  );
  res.status(status >= 400 && status < 600 ? status : 500).json({
    message:
      status === 400
        ? "Invalid request payload"
        : "An unexpected error occurred",
    requestId: req.requestId,
  });
});

const server = app.listen(PORT, HOST, () => {
  console.log(
    JSON.stringify({
      ts: new Date().toISOString(),
      level: "info",
      event: "server_started",
      host: HOST,
      port: PORT,
    })
  );
});

const shutdown = (signal) => {
  console.log(
    JSON.stringify({
      ts: new Date().toISOString(),
      level: "info",
      event: "shutdown_initiated",
      signal,
    })
  );
  const forceTimer = setTimeout(() => process.exit(1), 10_000);
  forceTimer.unref();
  server.close(() => {
    clearTimeout(forceTimer);
    process.exit(0);
  });
};

process.on("SIGTERM", () => shutdown("SIGTERM"));
process.on("SIGINT", () => shutdown("SIGINT"));
