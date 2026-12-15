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
data layer in `src/lib/data/`: realistic sample brands, creators, campaigns, deals and payments,
with a fixed clock of 12 March 2027. `useAuth()` signs in without a password check: pick an account
in the "Try the demo" panel on the login page or from the bar at the top, or log in with an
account's email and any password.

| Account | Email | What it shows |
|---|---|---|
| Noor Skincare (brand, Sara) | `sara@noorskincare.iq` | A brand in full swing: open campaigns with new applicants, deals in every state, a deliverable to review, an overdue payment, reports |
| Ali Eats (creator) | `ali@alieats.iq` | A verified creator: an invitation, applications, active deals, a payment to confirm, a stale TikTok connection, earnings reports |
| Wasla Admin | `admin@wasla.iq` | The Wasla team: accounts to review, two open disputes, every deal, platform reports against the pilot targets |
| Rawan Vlogs (creator) | `rawan@example.com` | A new creator whose document is still in review: the "in review" banner, and applying is blocked until the admin approves |
| Hiba Cooks (creator) | `hiba@example.com` | A new creator who has not confirmed their email: the "verify your email" banner and the "open the link" stand-in |

Changes are kept in the browser tab (`sessionStorage`), including uploaded files up to 1.5 MB, and
"Reset demo data" in the top bar (`useAuth().demo.reset()`) puts everything back. The sample files
under `public/demo/` are written by `node scripts/make-demo-files.mjs`. With the flag unset the site
talks to the API exactly as before. Tests for the demo rules: `npm test`.

### Demo script

About five minutes, in English (`/en/...`); switch language at any point from the navigation.
Switch account from the dark bar at the top.

1. **Brand reviews applicants.** `/en/login`, choose **Noor Skincare**. On `/en/dashboard` open
   "Needs your attention", then `/en/campaigns` and the campaign "Ramadan skincare launch"
   (`/en/campaigns/camp-ramadan`). Click a row to read the pitch, shortlist one applicant and
   **Accept** another: that opens a new deal.
2. **Negotiate terms.** The new deal opens on its terms tab (`/en/deals/<id>`), or pick
   "Hawre Kitchen" in `/en/deals`. Change the price or a due date, save the new version and accept it.
3. **Creator delivers and confirms payment.** Switch to **Ali Eats**. `/en/dashboard` shows what is
   waiting; open `/en/deals/deal-sufra-ali/work` and **Confirm** the payment Sufra marked as paid.
   On `/en/deals/deal-ramadan-ali/work` see the submitted reel, and `/en/deals/deal-ramadan-ali/messages`
   for the thread with its system lines. `/en/payments` lists every payment.
4. **Admin reviews a document and settles a dispute.** Switch to **Wasla Admin**. On `/en/admin`
   open "Accounts to review", then in `/en/admin/users` open Rawan Vlogs, look at the document and
   **Verify** (or reject with a note). In `/en/admin/deals` pick a disputed deal, read the record
   and settle it with a note; both sides are notified.
5. **Reports.** Still as admin, `/en/admin/reports`. Then as Noor Skincare `/en/reports` and one
   campaign's report (`/en/reports/campaigns/camp-winter`), and as Ali Eats `/en/reports`.

Optional extras: sign up at `/en/signup` with a document and see the admin get that file; as the
brand, open a creator's public page (`/en/creators/hassangrills`) and invite them to a campaign; the
same pages in Arabic (`/ar/...`) and Kurdish (`/ckb/...`).
