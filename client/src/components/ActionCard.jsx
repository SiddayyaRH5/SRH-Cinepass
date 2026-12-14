/* ============================================================
   ACTION CARD
============================================================ */

export function ActionCard({ icon: Icon, title, description, onClick }) {

  return (
    <button
      type="button"
      className="group rounded-2xl border border-white/10 bg-[#0d111a] p-5 text-left transition-all duration-300 hover:-translate-y-1 hover:border-blue-500/30 hover:bg-[#111722]"
      onClick={onClick}
    >

      <div className="flex items-start gap-4">

        <div className="flex h-12 w-12 shrink-0 items-center justify-center rounded-xl bg-blue-500/10">

          <Icon size={22} className="text-blue-400" />

        </div>

        <div>

          <h3 className="font-semibold">
            {title}
          </h3>

          <p className="mt-1 text-sm leading-5 text-gray-500">
            {description}
          </p>

        </div>

      </div>

    </button>
  );
}

/* ============================================================
   END ACTION CARD
============================================================ */