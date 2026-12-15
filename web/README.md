# Wasla website

Next.js frontend for Wasla. See the [root README](../README.md) for how to run it.

- Translations: `src/i18n/dictionaries/{ar,ckb,en}.json` for shared strings, plus one file per area of the
  site in `src/i18n/dictionaries/areas/<area>.<locale>.json` (sections there start with the area's name).
  Keep the keys identical in all three languages; `npm test` lists any that are missing.
- Routes live under `src/app/[lang]/`; `src/proxy.ts` sends unprefixed paths to the right language.
- Use logical Tailwind utilities (`ms-`, `pe-`, `text-start`) so layouts work in RTL and LTR.

## Demo mode

Set `NEXT_PUBLIC_WASLA_DEMO=true` to run the site with no API: `NEXT_PUBLIC_WASLA_DEMO=true npm run dev`
(the flag is read at build time, so set it for `npm run build` too). Pages then read from the demo
data layer in `src/lib/data/` — realistic sample brands, creators, campaigns, deals and payments,
with a fixed clock of 12 March 2027 — and `useAuth()` signs in without a password check: pick a
persona through `useAuth().demo`, or log in with a persona's email (`sara@noorskincare.iq`,
`ali@alieats.iq`, `admin@wasla.iq`) and any password. Changes are kept in the browser tab
(`sessionStorage`) and `useAuth().demo.reset()` puts everything back. The sample files under
`public/demo/` are written by `node scripts/make-demo-files.mjs`. With the flag unset the site
talks to the API exactly as before. Tests for the demo rules: `npm test`.
