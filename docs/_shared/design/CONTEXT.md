---
description: The approved page designs, where each page lives on the canvas, and the daisyUI theme
---
# Design - the approved pages

Ridha approved these designs on 2026-12-14. Every "Web" task in [../plan/tasks.md](../plan/tasks.md) is built from the artboard it names.

- Canvas: https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15 (private to Ridha; open it in Claude). Links between pages work in Play mode.
- Components: daisyUI 5 on Tailwind CSS 4. Read the daisyUI skill (`.agents/skills/daisyui/SKILL.md`) before writing UI.
- Sample names, numbers and prices on the canvas are made up. Arabic text there is for layout only.

## Rules the designs follow

- One top navigation per role (public, brand, creator, admin); no sidebar.
- Layout with logical properties only, so Arabic and Kurdish flip to right-to-left: [../conventions/i18n.md](../conventions/i18n.md).
- Money is whole dinars shown as `IQD 1,500,000`, in tabular figures.
- Every state has one badge colour and label everywhere (campaign, application, deal, deliverable, payment, review).
- Data tables are real `<table>` elements inside a horizontally scrolling box.
- Charts use one colour for one series, label only the notable value, and sit beside a table of the same numbers.
- Shared pages (Deals, Payments, Notifications, Settings, the deal pages) are drawn as a brand sees them; a note on each says what a creator sees.

## Differences from the specs to settle while building

- The apply form says "up to 600 characters"; the SRS says 1,000 (FR-11). Build 1,000.
- Sign-up documents, account review, reports and per-post numbers are in the designs but not yet in the PRD or SRS.

## Pages

| Tab | Page | Artboard | Link |
|---|---|---|---|
| Public and sign-in | Landing | `Main` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-Main) |
| Public and sign-in | Sign up | `Signup` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-Signup) |
| Public and sign-in | Log in | `Login` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-Login) |
| Public and sign-in | Verify email | `VerifyEmail` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-VerifyEmail) |
| Public and sign-in | Reset password | `ForgotPassword` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-ForgotPassword) |
| Public and sign-in | Privacy and terms | `Legal` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-Legal) |
| Brand | Brand dashboard | `BrandDashboard` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-BrandDashboard) |
| Brand | Brand profile | `BrandProfile` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-BrandProfile) |
| Brand | Campaigns (brand) | `BrandCampaigns` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-BrandCampaigns) |
| Brand | Create campaign | `CampaignEdit` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-CampaignEdit) |
| Brand | Campaign and applicants | `CampaignApplicants` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-CampaignApplicants) |
| Brand | Find creators | `CreatorSearch` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-CreatorSearch) |
| Creator | Creator dashboard | `CreatorDashboard` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-CreatorDashboard) |
| Creator | Creator profile (public) | `CreatorProfile` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-CreatorProfile) |
| Creator | Edit creator profile | `CreatorProfileEdit` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-CreatorProfileEdit) |
| Creator | Browse campaigns | `CampaignBrowse` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-CampaignBrowse) |
| Creator | Campaign detail and apply | `CampaignDetail` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-CampaignDetail) |
| Creator | Applications and invitations | `Applications` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-Applications) |
| Deals and shared | Deals | `Deals` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-Deals) |
| Deals and shared | Deal: terms | `DealTerms` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-DealTerms) |
| Deals and shared | Deal: deliverables and payments | `DealWork` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-DealWork) |
| Deals and shared | Deal: messages | `DealMessages` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-DealMessages) |
| Deals and shared | Payments | `Payments` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-Payments) |
| Deals and shared | Notifications | `Notifications` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-Notifications) |
| Deals and shared | Settings | `Settings` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-Settings) |
| Admin | Admin overview | `AdminOverview` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-AdminOverview) |
| Admin | Admin users | `AdminUsers` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-AdminUsers) |
| Admin | Admin deals and disputes | `AdminDeals` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-AdminDeals) |
| Reports | Brand reports | `BrandReports` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-BrandReports) |
| Reports | Campaign report | `CampaignReport` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-CampaignReport) |
| Reports | Creator reports | `CreatorReports` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-CreatorReports) |
| Reports | Admin reports | `AdminReports` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-AdminReports) |
| Arabic (RTL) | الحملات (Browse campaigns, Arabic) | `ArCampaignBrowse` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-ArCampaignBrowse) |
| Arabic (RTL) | إنشاء حساب (Sign up, Arabic) | `ArSignup` | [open](https://claude.ai/artifact/Ddedhn4Vjhvdw4MdJGCB15#artboard-ArSignup) |

## Theme

Goes in `web/src/app/globals.css` (task U-01). Values as approved on the canvas:

```css
@plugin "daisyui/theme" {
  name: "wasla";
  default: true;
  prefersdark: false;
  --color-base-100: #ffffff;
  --color-base-200: #f6f5f1;
  --color-base-300: #e7e4dd;
  --color-base-content: #1c1917;
  --color-primary: #0f766e;
  --color-primary-content: #ffffff;
  --color-secondary: #1e3a5f;
  --color-secondary-content: #ffffff;
  --color-accent: #b45309;
  --color-accent-content: #ffffff;
  --color-neutral: #292524;
  --color-neutral-content: #fafaf9;
  --color-info: #0369a1;
  --color-info-content: #ffffff;
  --color-success: #15803d;
  --color-success-content: #ffffff;
  --color-warning: #f59e0b;
  --color-warning-content: #1c1917;
  --color-error: #b91c1c;
  --color-error-content: #ffffff;
  --radius-selector: 1rem;
  --radius-field: .5rem;
  --radius-box: .75rem;
  --size-selector: .25rem;
  --size-field: .25rem;
  --border: 1px;
  --depth: 0;
  --noise: 0;
}
```

Fonts: Noto Sans for Latin, Noto Sans Arabic for Arabic and Kurdish (already loaded in `web/src/app/[lang]/layout.tsx`).
