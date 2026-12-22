import { useEffect, useState } from 'react'
import { getHealth } from './api/health'

type ConnectionState = 'checking' | 'online' | 'offline'

export default function App() {
  const [state, setState] = useState<ConnectionState>('checking')

  useEffect(() => {
    const controller = new AbortController()
    getHealth(controller.signal)
      .then(() => setState('online'))
      .catch(() => {
        if (!controller.signal.aborted) setState('offline')
      })
    return () => controller.abort()
  }, [])

  const label = state === 'checking' ? 'Connecting to API' : state === 'online' ? 'API connected' : 'Backend unavailable'

  return (
    <div className="min-h-screen bg-[#071a16] text-slate-100">
      <header className="border-b border-white/10 bg-[#0b211c]">
        <nav aria-label="Main navigation" className="mx-auto flex max-w-6xl items-center justify-between px-5 py-4 sm:px-8">
          <a href="#home" className="flex items-center gap-3 font-bold tracking-tight text-white">
            <span aria-hidden="true" className="grid size-9 place-items-center rounded-xl bg-lime-300 text-lg text-emerald-950">K</span>
            <span className="text-lg">Krikbuzz <span className="text-lime-300">Live</span></span>
          </a>
          <div className="hidden gap-7 text-sm text-slate-300 sm:flex">
            <a className="hover:text-white" href="#matches">Matches</a>
            <a className="hover:text-white" href="#about">About</a>
          </div>
          <span role="status" aria-live="polite" className="inline-flex items-center gap-2 rounded-full border border-white/10 bg-white/5 px-3 py-1.5 text-xs text-slate-200">
            <span aria-hidden="true" className={`size-2 rounded-full ${state === 'online' ? 'bg-lime-300' : state === 'offline' ? 'bg-rose-400' : 'animate-pulse bg-amber-300'}`} />
            {label}
          </span>
        </nav>
      </header>

      <main id="home" className="mx-auto max-w-6xl px-5 py-12 sm:px-8 sm:py-20">
        <section className="max-w-3xl">
          <p className="mb-4 text-xs font-semibold uppercase tracking-[0.24em] text-lime-300">The match, in the moment</p>
          <h1 className="text-4xl font-bold leading-tight tracking-tight text-white sm:text-6xl">Every ball brings the game closer.</h1>
          <p className="mt-5 max-w-2xl text-base leading-7 text-slate-300 sm:text-lg">Follow live cricket, share the excitement, and see what comes next.</p>
        </section>

        <section id="matches" aria-labelledby="match-heading" className="mt-12 rounded-3xl border border-white/10 bg-[#102720] p-6 shadow-2xl shadow-black/10 sm:mt-16 sm:p-9">
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div>
              <p className="text-xs font-semibold uppercase tracking-[0.2em] text-slate-400">Match centre</p>
              <h2 id="match-heading" className="mt-2 text-2xl font-semibold text-white">Your live match space</h2>
            </div>
            <span className="rounded-full border border-white/10 px-3 py-1 text-xs text-slate-400">Coming soon</span>
          </div>
          <div className="mt-7 rounded-2xl border border-dashed border-white/15 bg-[#0b211c]/70 px-5 py-10 text-center sm:py-14">
            {state === 'checking' ? (
              <p className="text-slate-300" role="status">Checking the scoreboard connection…</p>
            ) : state === 'offline' ? (
              <div role="alert">
                <p className="font-medium text-white">We can’t reach the match service right now.</p>
                <p className="mt-2 text-sm text-slate-400">The match centre will appear here when the backend is available.</p>
              </div>
            ) : (
              <div>
                <p className="font-medium text-white">The scoreboard is ready for the next milestone.</p>
                <p className="mt-2 text-sm text-slate-400">Live match data is not available yet.</p>
              </div>
            )}
          </div>
        </section>
      </main>
      <footer id="about" className="mx-auto max-w-6xl px-5 pb-8 text-xs text-slate-500 sm:px-8">Krikbuzz Live · Project foundation</footer>
    </div>
  )
}
