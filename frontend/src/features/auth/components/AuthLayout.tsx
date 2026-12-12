import type { ReactNode } from 'react';
import { CalendarCheck2, ShieldCheck, Sparkles, Ticket } from 'lucide-react';

interface AuthLayoutProps {
  title: string;
  subtitle: string;
  children: ReactNode;
}

export function AuthLayout({ title, subtitle, children }: AuthLayoutProps) {
  return (
    <div className="min-h-screen bg-slate-50 lg:grid lg:grid-cols-12">
      <aside className="relative hidden flex-col justify-between overflow-hidden bg-slate-900 p-12 text-white lg:col-span-5 lg:flex">
        <div
          aria-hidden="true"
          className="pointer-events-none absolute -top-24 -right-24 h-96 w-96 rounded-full bg-indigo-600/25 blur-3xl"
        />
        <div className="relative flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-indigo-600 shadow-lg shadow-indigo-600/30">
            <Ticket className="h-5 w-5 text-white" />
          </div>
          <span className="text-xl font-extrabold tracking-tight">EventPulse</span>
        </div>

        <div className="relative space-y-6">
          <span className="inline-flex items-center gap-2 rounded-full border border-indigo-400/30 bg-indigo-500/10 px-3 py-1 text-xs font-semibold text-indigo-300">
            <Sparkles className="h-3.5 w-3.5" />
            Atomic Ticketing Platform
          </span>
          <h1 className="text-4xl font-extrabold leading-tight tracking-tight">
            Reserve live experiences with instant seat certainty.
          </h1>
          <p className="max-w-md text-base leading-relaxed text-slate-300">
            Discover concerts, conferences, sports, and theatre near you—backed by row-locked seat
            allocation and instant booking management.
          </p>

          <ul className="space-y-3 pt-2 text-sm text-slate-300">
            <li className="flex items-center gap-3">
              <ShieldCheck className="h-4 w-4 text-emerald-400" />
              Zero overselling under concurrent seat drops
            </li>
            <li className="flex items-center gap-3">
              <CalendarCheck2 className="h-4 w-4 text-indigo-400" />
              Instant receipt tracking and pre-event cancellation
            </li>
          </ul>
        </div>

        <p className="relative text-xs text-slate-400">
          Crafted with Java Spring Boot, PostgreSQL, React &amp; Tailwind CSS.
        </p>
      </aside>

      <main className="flex min-h-screen items-center justify-center px-4 py-12 sm:px-6 lg:col-span-7 lg:px-12">
        <div className="w-full max-w-md space-y-6">
          <div className="flex items-center gap-2.5 lg:hidden">
            <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-indigo-600 text-white">
              <Ticket className="h-4 w-4" />
            </div>
            <span className="text-lg font-extrabold tracking-tight text-slate-900">EventPulse</span>
          </div>

          <div>
            <h2 className="text-2xl font-bold tracking-tight text-slate-900">{title}</h2>
            <p className="mt-1.5 text-sm text-slate-500">{subtitle}</p>
          </div>

          <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs sm:p-8">
            {children}
          </div>
        </div>
      </main>
    </div>
  );
}
