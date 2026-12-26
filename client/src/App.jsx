import React, { Suspense } from "react";

import {
  Navigate,
  Route,
  Routes,
  useLocation,
} from "react-router-dom";

import { Toaster } from "react-hot-toast";

import Navbar from "./components/Navbar";
import Footer from "./components/Footer";
import AiChatbot from "./components/AiChatbot";
import AuthLayout from "./components/AuthLayout";
import MobileBottomNav from "./components/MobileBottomNav";
import { isAuthRoute } from "./lib/routeVisibility";

const Home = React.lazy(() => import("./pages/Home"));
const Movies = React.lazy(() => import("./pages/Movies"));
const AiMovieRecommender = React.lazy(() => import("./pages/AiMovieRecommender"));
const MovieDetails = React.lazy(() => import("./pages/MovieDetails"));
const Trailers = React.lazy(() => import("./pages/Trailers"));
const MyBookings = React.lazy(() => import("./pages/MyBookings"));
const MyReviews = React.lazy(() => import("./pages/MyReviews"));
const Profile = React.lazy(() => import("./pages/Profile"));
const Notifications = React.lazy(() => import("./pages/Notifications"));
const Ticket = React.lazy(() => import("./pages/Ticket"));
const StaffScanner = React.lazy(() => import("./pages/Staff/StaffScanner"));
const SeatLayout = React.lazy(() => import("./pages/SeatLayout"));
const Favorite = React.lazy(() => import("./pages/Favorite"));
const Rewards = React.lazy(() => import("./pages/Rewards"));
const Login = React.lazy(() => import("./pages/Login"));
const Signup = React.lazy(() => import("./pages/Signup"));
const ForgotPassword = React.lazy(() => import("./pages/ForgotPassword"));
const Theaters = React.lazy(() => import("./pages/Theaters"));
const TheatreShows = React.lazy(() => import("./pages/TheatreShows"));
const OAuth2Success = React.lazy(() => import("./pages/OAuth2Success"));
const Support = React.lazy(() => import("./pages/Support"));
const SupportTickets = React.lazy(() => import("./pages/SupportTickets"));
const SupportTicketDetail = React.lazy(() => import("./pages/SupportTicketDetail"));
const Legal = React.lazy(() => import("./pages/Legal"));

const Layout = React.lazy(() => import("./pages/Admin/Layout"));
const Dashboard = React.lazy(() => import("./pages/Admin/Dashboard"));
const ListShows = React.lazy(() => import("./pages/Admin/ListShows"));
const ListofBookings = React.lazy(() => import("./pages/Admin/ListofBookings"));
const AddShows = React.lazy(() => import("./pages/Admin/AddShows"));
const AddTheatre = React.lazy(() => import("./pages/Admin/AddTheatre"));
const ManageTheatres = React.lazy(() => import("./pages/Admin/ManageTheatres"));

const TheatreVerification = React.lazy(() => import("./pages/TheatreOwner/TheatreVerification"));
const OwnerDashboard = React.lazy(() => import("./pages/TheatreOwner/OwnerDashboard"));

const TheatreVerificationAdmin = React.lazy(() => import("./pages/Admin/TheatreVerificationAdmin"));
const StaffManagement = React.lazy(() => import("./pages/Admin/StaffManagement"));
const Automation = React.lazy(() => import("./pages/Admin/Automation"));
const SupportManagement = React.lazy(() => import("./pages/Admin/SupportManagement"));
const AdminRefunds = React.lazy(() => import("./pages/Admin/Refunds"));
const AdminMovieReviews = React.lazy(() => import("./pages/Admin/MovieReviews"));

import { LocationProvider } from "./lib/LocationContext";
import { useAuth } from "./context/AuthContext";


/* ============================================================
   PROTECTED USER ROUTE
============================================================ */

function ProtectedRoute({ children }) {

  const { isAuthenticated } = useAuth();
  const location = useLocation();

  if (!isAuthenticated) {

    return (
      <Navigate
        to="/login"
        replace
        state={{
          from: location.pathname,
        }}
      />
    );
  }

  return children;
}


/* ============================================================
   PROTECTED ADMIN ROUTE
============================================================ */

function AdminRoute({ children }) {

  const { isAuthenticated, user } = useAuth();

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  if (user?.role !== "ADMIN") {
    return <Navigate to="/" replace />;
  }

  return children;
}


/* ============================================================
   PROTECTED THEATRE OWNER ROUTE
============================================================ */

function OwnerRoute({ children }) {

  const { isAuthenticated, user } = useAuth();

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  if (user?.role !== "THEATRE_OWNER") {
    return <Navigate to="/" replace />;
  }

  return children;
}


/* ============================================================
   PROTECTED STAFF ROUTE
   The backend independently enforces ROLE_STAFF/ROLE_ADMIN on
   every verification request; this guard is only for navigation.
============================================================ */

function StaffRoute({ children }) {

  const { isAuthenticated, user } = useAuth();
  const location = useLocation();

  if (!isAuthenticated) {
    return (
      <Navigate
        to="/login"
        replace
        state={{ from: location.pathname }}
      />
    );
  }

  if (user?.role !== "STAFF" && user?.role !== "ADMIN") {
    return <Navigate to="/" replace />;
  }

  return children;
}


/* ============================================================
   MAIN SHELL
============================================================ */

function Shell() {

  const { pathname } = useLocation();

  const admin =
    pathname.startsWith("/admin");

  const owner =
    pathname.startsWith("/owner");

  const staff =
    pathname.startsWith("/staff");

  const auth = isAuthRoute(pathname);

  const showMobileBottomNav =
    !admin &&
    !owner &&
    !staff &&
    !auth &&
    !pathname.startsWith("/show/") &&
    !pathname.startsWith("/ticket/") &&
    !pathname.startsWith("/oauth2");

  return (
    <>

      {/* CUSTOMER NAVBAR — never rendered on authentication routes */}

      {!admin && !owner && !staff && !auth && <Navbar />}


      <div className={showMobileBottomNav ? "pb-[calc(4.75rem+env(safe-area-inset-bottom))] md:pb-0" : ""}>
      <Suspense fallback={<div className="min-h-screen bg-[var(--page)]" aria-busy="true" />}>
      <div
        key={admin ? "/admin" : owner ? "/owner" : staff ? "/staff" : pathname}
        className="cine-route-enter"
      >
      <Routes>

        {/* =====================================================
            MAIN PAGES
        ===================================================== */}

        <Route
          path="/"
          element={<Home />}
        />

        <Route
          path="/movies"
          element={<Movies />}
        />

        <Route
          path="/ai-recommender"
          element={
            <ProtectedRoute>
              <AiMovieRecommender />
            </ProtectedRoute>
          }
        />

        <Route
          path="/movie/:id"
          element={<MovieDetails />}
        />

        <Route
          path="/trailers"
          element={<Trailers />}
        />


        {/* =====================================================
            AUTHENTICATION
        ===================================================== */}

        <Route
          path="/login"
          element={
            <AuthLayout mode="login">
              <Login />
            </AuthLayout>
          }
        />

        <Route
          path="/signup"
          element={
            <AuthLayout mode="signup">
              <Signup />
            </AuthLayout>
          }
        />

        <Route
          path="/forgot-password"
          element={
            <AuthLayout mode="login">
              <ForgotPassword />
            </AuthLayout>
          }
        />


        {/* =====================================================
            GOOGLE OAUTH
        ===================================================== */}

        <Route
          path="/oauth2/success"
          element={<OAuth2Success />}
        />


        {/* =====================================================
            THEATRES
        ===================================================== */}

        <Route
          path="/theaters"
          element={<Theaters />}
        />

        <Route
          path="/theatre/:theatreId"
          element={<TheatreShows />}
        />


        {/* =====================================================
            SHOW / SEAT BOOKING
            LOGIN REQUIRED
        ===================================================== */}

        <Route
          path="/show/:id"
          element={
            <ProtectedRoute>
              <SeatLayout />
            </ProtectedRoute>
          }
        />


        {/* =====================================================
            USER PAGES
            LOGIN REQUIRED
        ===================================================== */}

        <Route
          path="/My-Bookings"
          element={
            <ProtectedRoute>
              <MyBookings />
            </ProtectedRoute>
          }
        />

        <Route
          path="/my-reviews"
          element={
            <ProtectedRoute>
              <MyReviews />
            </ProtectedRoute>
          }
        />

        <Route
          path="/profile"
          element={
            <ProtectedRoute>
              <Profile />
            </ProtectedRoute>
          }
        />

        <Route
          path="/notifications"
          element={
            <ProtectedRoute>
              <Notifications />
            </ProtectedRoute>
          }
        />

        <Route
          path="/favorite"
          element={
            <ProtectedRoute>
              <Favorite />
            </ProtectedRoute>
          }
        />

        <Route
          path="/rewards"
          element={
            <ProtectedRoute>
              <Rewards />
            </ProtectedRoute>
          }
        />

        {/* =====================================================
            CUSTOMER SUPPORT
        ===================================================== */}

        <Route
          path="/support"
          element={
            <ProtectedRoute>
              <Support />
            </ProtectedRoute>
          }
        />

        <Route
          path="/support/tickets"
          element={
            <ProtectedRoute>
              <SupportTickets />
            </ProtectedRoute>
          }
        />

        <Route
          path="/support/tickets/:ticketId"
          element={
            <ProtectedRoute>
              <SupportTicketDetail />
            </ProtectedRoute>
          }
        />

        <Route
          path="/tickets/:ticketId"
          element={
            <ProtectedRoute>
              <Ticket />
            </ProtectedRoute>
          }
        />


        {/* =====================================================
            STAFF TICKET SCANNER
            STAFF / ADMIN ONLY
        ===================================================== */}

        <Route
          path="/staff/scanner"
          element={
            <StaffRoute>
              <StaffScanner />
            </StaffRoute>
          }
        />


        {/* =====================================================
            ADMIN PAGES
            ADMIN ONLY
        ===================================================== */}

        <Route
          path="/admin"
          element={
            <AdminRoute>
              <Layout />
            </AdminRoute>
          }
        >

          <Route
            index
            element={<Dashboard />}
          />

          <Route
            path="add-theatre"
            element={<AddTheatre />}
          />

          <Route
            path="manage-theatres"
            element={<ManageTheatres />}
          />

          <Route
            path="list-shows"
            element={<ListShows />}
          />

          <Route
            path="list-bookings"
            element={<ListofBookings />}
          />

          <Route
            path="add-shows"
            element={<AddShows />}
          />

          <Route
            path="staff"
            element={<StaffManagement />}
          />

          <Route
            path="automation"
            element={<Automation />}
          />

          <Route
            path="support"
            element={<SupportManagement />}
          />

          <Route
            path="refunds"
            element={<AdminRefunds />}
          />

          <Route
            path="reviews"
            element={<AdminMovieReviews />}
          />

        </Route>


        {/* =====================================================
            THEATRE OWNER DASHBOARD
            THEATRE_OWNER ONLY
        ===================================================== */}

        <Route
          path="/owner"
          element={
            <OwnerRoute>
              <OwnerDashboard />
            </OwnerRoute>
          }
        />


        {/* =====================================================
            THEATRE OWNER VERIFICATION
        ===================================================== */}

        <Route
          path="/theatre-verification"
          element={
            <OwnerRoute>
              <TheatreVerification />
            </OwnerRoute>
          }
        />


        {/* =====================================================
            ADMIN THEATRE VERIFICATION
            ADMIN ONLY
        ===================================================== */}

        <Route
          path="/admin/theatre-verification"
          element={
            <AdminRoute>
              <TheatreVerificationAdmin />
            </AdminRoute>
          }
        />


        {/* =====================================================
            LEGAL / FOOTER LINKS
        ===================================================== */}

        <Route
          path="/privacy"
          element={<Legal type="privacy" />}
        />

        <Route
          path="/terms"
          element={<Legal type="terms" />}
        />


        {/* =====================================================
            FALLBACK
        ===================================================== */}

        <Route
          path="*"
          element={<Home />}
        />

      </Routes>
      </div>
      </Suspense>

      {/* CUSTOMER FOOTER — auth pages render the compact AuthFooter instead */}

      {!admin && !owner && !staff && !auth && <Footer />}
      </div>

      {!admin && !owner && !staff && !auth && showMobileBottomNav && <MobileBottomNav />}

      {/* CUSTOMER-FACING AI ASSISTANT — hidden on authentication routes */}

      {!admin && !owner && !staff && !auth && <AiChatbot />}

    </>
  );
}


/* ============================================================
   APP
============================================================ */

export default function App() {

  return (

    <LocationProvider>

      <Toaster
        position="top-right"
        toastOptions={{
          duration: 3500,

          style: {
            background: "var(--elevated)",
            color: "var(--text-primary)",
            border: "1px solid var(--border)",
            borderRadius: "14px",
          },
        }}
      />

      <Shell />

    </LocationProvider>
  );
}

