import { Link } from 'react-router-dom'
import { ArrowLeft, Compass } from 'lucide-react'

export default function NotFoundPage() {
  return (
    <div className="mx-auto flex max-w-lg flex-col items-start py-16">
      <p className="overline mb-3">404 · Route not found</p>
      <h1 className="font-display text-4xl tracking-tight text-paper">This control room does not exist.</h1>
      <p className="mt-3 text-sm leading-relaxed text-mist">
        The address you opened is not part of OpsPilot. Check the link or return to the operations overview.
      </p>
      <div className="mt-8 flex items-center gap-4">
        <Link
          to="/"
          className="inline-flex items-center gap-2 rounded-xl bg-ember px-4 py-2.5 text-sm font-medium text-ink-950 transition-colors hover:bg-ember-400"
        >
          <ArrowLeft className="h-4 w-4" />
          Back to dashboard
        </Link>
        <span className="inline-flex items-center gap-1.5 text-[11px] text-mist">
          <Compass className="h-3.5 w-3.5" />
          All navigation links in OpsPilot point to implemented pages.
        </span>
      </div>
    </div>
  )
}
