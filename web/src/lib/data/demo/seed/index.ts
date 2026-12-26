import type { DemoPersona, User } from "../../types";
import { at } from "../clock";
import { DEMO_SCHEMA, type DemoDb } from "../db";
import { seedApplications } from "./applications";
import { brandId, defaultPrefs, seedBrands } from "./brands";
import { seedCampaigns } from "./campaigns";
import { creatorId, seedCreators } from "./creators";
import { seedDeals } from "./deals";
import { avatarOf, logoOf } from "./files";
import { seedNotifications } from "./notifications";

export { referenceLists } from "./reference";

const admin: User = {
  id: "u-admin",
  email: "admin@wasla.iq",
  displayName: "Wasla Admin",
  role: "ADMIN",
  status: "active",
  reviewStatus: "approved",
  emailVerified: true,
  locale: "en",
  createdAt: at("2026-10-01", "09:00"),
  passwordChangedAt: at("2026-10-01", "09:00"),
  pendingEmail: null,
  googleLinked: false,
  brandId: null,
  creatorId: null,
  notificationPrefs: { ...defaultPrefs },
};

/** The one-click sign-in accounts. Any password works for their emails on the login form. */
export const personas: DemoPersona[] = [
  { id: "sara", userId: "u-noor-skincare", kind: "brand", email: "sara@noorskincare.iq", displayName: "Noor Skincare", personName: "Sara", role: "BRAND", image: logoOf("noor-skincare") },
  { id: "ali", userId: "u-ali-eats", kind: "creator", email: "ali@alieats.iq", displayName: "Ali Eats", personName: "Ali", role: "CREATOR", image: avatarOf("ali-eats") },
  { id: "admin", userId: "u-admin", kind: "admin", email: "admin@wasla.iq", displayName: "Wasla Admin", personName: "Admin", role: "ADMIN", image: null },
  { id: "rawan", userId: "u-rawan-vlogs", kind: "creator_in_review", email: "rawan@example.com", displayName: "Rawan Vlogs", personName: "Rawan", role: "CREATOR", image: avatarOf("rawan-vlogs") },
  { id: "hiba", userId: "u-hiba-cooks", kind: "creator_unverified", email: "hiba@example.com", displayName: "Hiba Cooks", personName: "Hiba", role: "CREATOR", image: avatarOf("hiba-cooks") },
];

/** Creators Sara has saved to her shortlist. */
const savedByNoor = ["lana-beauty", "tara-skin", "tabarek-makeup", "sara-glow", "huda-styles", "rebin-travels", "dina-diaries"];

/** A fresh copy of the whole demo data set. Deterministic: no clock, no randomness beyond a fixed seed. */
export function buildSeed(): DemoDb {
  const brands = seedBrands();
  const creators = seedCreators();
  const campaigns = seedCampaigns();
  const applications = seedApplications(campaigns, creators);
  const deals = seedDeals(applications, brands.brands, creators.creators);

  return {
    schema: DEMO_SCHEMA,
    tick: 0,
    nextId: 1,
    sessionUserId: null,
    users: [admin, ...brands.users, ...creators.users],
    brands: brands.brands,
    creators: creators.creators,
    rateCards: creators.rateCards,
    accounts: creators.accounts,
    snapshots: creators.snapshots,
    documents: [...brands.documents, ...creators.documents],
    campaigns,
    applications,
    deals: deals.deals,
    terms: deals.terms,
    deliverables: deals.deliverables,
    payments: deals.payments,
    messages: deals.messages,
    messageReads: [],
    notifications: seedNotifications(),
    audit: deals.audit,
    saved: savedByNoor.map((slug, i) => ({ brandId: brandId("noor-skincare"), creatorId: creatorId(slug), at: at("2027-03-0" + ((i % 8) + 1), "12:00") })),
    uploads: [],
    uploadData: {},
  };
}
