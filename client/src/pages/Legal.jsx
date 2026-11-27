import React from "react";
import { Link } from "react-router-dom";

import PageShell from "../components/PageShell";

const CONTENT = {
  privacy: {
    title: "Privacy Policy",
    intro:
      "SRH CinePass uses your account details only to provide bookings, tickets, rewards and support. We never sell your personal information.",
    sections: [
      ["What we store", "Account name and email, booking and ticket history, reward balances and support conversations."],
      ["How we use it", "To issue tickets, process payments, answer support requests and show your rewards."],
      ["Your choices", "You can request account or support-data assistance from the Customer Support Centre."],
    ],
  },
  terms: {
    title: "Terms and Conditions",
    intro:
      "By using SRH CinePass you agree to book for yourself, use valid payment methods and follow theatre admission rules.",
    sections: [
      ["Bookings", "Tickets are issued after confirmed payment and are subject to theatre policies."],
      ["Rewards", "Points and coupons follow the published earning and redemption rules."],
      ["Support", "Fraudulent or abusive requests may be declined by the support team."],
    ],
  },
};

export default function Legal({ type = "privacy" }) {
  const page = CONTENT[type] || CONTENT.privacy;

  return (
    <PageShell className="max-w-4xl px-5 pb-20 sm:px-8">
      <p className="mb-2 text-[11px] font-semibold uppercase tracking-[.2em] text-primary">
        SRH CinePass
      </p>
      <h1 className="text-3xl font-semibold tracking-tight">{page.title}</h1>
      <p className="mt-3 text-sm leading-6 text-white/60">{page.intro}</p>

      <div className="mt-8 space-y-5">
        {page.sections.map(([heading, body]) => (
          <section key={heading} className="cine-glass rounded-2xl p-5">
            <h2 className="text-base font-semibold">{heading}</h2>
            <p className="mt-2 text-sm leading-6 text-white/55">{body}</p>
          </section>
        ))}
      </div>

      <Link to="/" className="mt-8 inline-block text-sm font-semibold text-primary hover:underline">
        Return home
      </Link>
    </PageShell>
  );
}
