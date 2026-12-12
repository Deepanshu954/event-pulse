# Visual Design System: EventPulse (`DESIGN.md`)

## 1. Aesthetic Direction
**Editorial Ticketing Precision**: Clean high-contrast SaaS workspace meets modern live-event ticketing. Crisp slate surfaces, electric indigo action accents, generous breathing room, and tabular monospace typography for ticket codes, prices, and booking references.

## 2. Color Palette & Semantic Tokens

| Token | Hex / Value | Usage |
|---|---|---|
| `--bg-canvas` | `#F8FAFC` (`slate-50`) | Page background canvas |
| `--bg-surface` | `#FFFFFF` | Cards, modals, tables, header |
| `--bg-subtle` | `#F1F5F9` (`slate-100`) | Filter bars, table headers, skeleton base |
| `--text-primary` | `#0F172A` (`slate-900`) | Headings, titles, primary numbers |
| `--text-secondary` | `#475569` (`slate-600`) | Metadata, venue, timestamps |
| `--text-muted` | `#64748B` (`slate-500`) | Captions, placeholders |
| `--border-default` | `#E2E8F0` (`slate-200`) | Card strokes, dividers, inputs |
| `--brand-primary` | `#4F46E5` (`indigo-600`) | Primary CTAs, active nav, focus rings |
| `--brand-hover` | `#4338CA` (`indigo-700`) | Primary hover state |
| `--brand-soft` | `#EEF2FF` (`indigo-50`) | Active filter chips, role badges |
| `--status-success` | `#059669` (`emerald-600`) | Confirmed booking badge, healthy seat stock |
| `--status-warning` | `#D97706` (`amber-600`) | Low seat warning (< 20% remaining) |
| `--status-danger` | `#DC2626` (`red-600`) | Sold out, destructive delete/cancel, validation errors |

## 3. Typography
- **UI & Display Sans**: `'Plus Jakarta Sans', 'Inter', system-ui, -apple-system, sans-serif` (loaded with `font-display: swap`).
- **Monospace Metadata**: `'JetBrains Mono', ui-monospace, SFMono-Regular, monospace` (`tabular-nums`) for `eventCode`, `bookingReference`, `ticketPrice`, and `totalPrice`.

## 4. Category Badge Mapping
- `CONCERT`: Indigo (`bg-indigo-50 text-indigo-700 border-indigo-200`)
- `CONFERENCE`: Sky (`bg-sky-50 text-sky-700 border-sky-200`)
- `SPORTS`: Emerald (`bg-emerald-50 text-emerald-700 border-emerald-200`)
- `THEATRE`: Amber (`bg-amber-50 text-amber-700 border-amber-200`)
- `WORKSHOP`: Violet (`bg-violet-50 text-violet-700 border-violet-200`)
- `FESTIVAL`: Rose (`bg-rose-50 text-rose-700 border-rose-200`)
- `OTHER`: Slate (`bg-slate-100 text-slate-700 border-slate-200`)

## 5. Radii, Elevation & Spacing
- **Cards**: `rounded-xl` (`12px`), `border border-slate-200`, `shadow-xs` lifting to `shadow-md` on interactive hover.
- **Buttons & Inputs**: `rounded-lg` (`8px`), `min-h-[40px]` touch/click target, clear `focus-visible:ring-2 focus-visible:ring-indigo-600 focus-visible:ring-offset-2`.
- **Modals**: `rounded-2xl` (`16px`), backdrop blur (`bg-slate-900/50 backdrop-blur-xs`).
