# Wasla website

Next.js frontend for Wasla. See the [root README](../README.md) for how to run it.

- Translations: `src/i18n/dictionaries/{ar,ckb,en}.json` (keep the keys identical).
- Routes live under `src/app/[lang]/`; `src/proxy.ts` sends unprefixed paths to the right language.
- Use logical Tailwind utilities (`ms-`, `pe-`, `text-start`) so layouts work in RTL and LTR.
