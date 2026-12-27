/** Read-only helpers that turn the demo's rows into the shapes pages show. */

import type {
  BrandProfile,
  BrandRef,
  Campaign,
  CampaignCounts,
  ContractTerms,
  CreatorCard,
  CreatorProfile,
  CreatorProfileView,
  CreatorRef,
  Deal,
  DealDeliverable,
  DealNextStep,
  DealPayment,
  DealSummary,
  Deliverable,
  FollowerPoint,
  Party,
  Payment,
  PaymentRow,
  PaymentTotals,
  Platform,
  ProfileCompleteness,
  SocialAccount,
  SocialAccountView,
  StatsSnapshot,
  TranslatedText,
  Translations,
} from "../types";
import { DEMO_NOW, DEMO_TODAY, addDays, dayOf, daysBetween, monthOf } from "./clock";
import type { DemoDb } from "./db";

export const STALE_AFTER_DAYS = 7;
export const ALL_PLATFORMS: Platform[] = ["instagram", "tiktok", "youtube"];

export function snapshotsOf(db: DemoDb, accountId: string): StatsSnapshot[] {
  return db.snapshots.filter((s) => s.accountId === accountId).sort((a, b) => a.takenAt.localeCompare(b.takenAt));
}

export function accountView(db: DemoDb, account: SocialAccount): SocialAccountView {
  const snapshots = snapshotsOf(db, account.id);
  const latest = snapshots[snapshots.length - 1] ?? null;
  const byMonth = new Map<string, number>();
  for (const s of snapshots) byMonth.set(monthOf(s.takenAt), s.followers);
  const history: FollowerPoint[] = [...byMonth].map(([month, followers]) => ({ month, followers }));
  const ageDays = account.lastSyncedAt ? daysBetween(dayOf(account.lastSyncedAt), DEMO_TODAY) : null;
  return { ...account, latest, history, ageDays, stale: ageDays !== null && ageDays > STALE_AFTER_DAYS };
}

export function accountsOf(db: DemoDb, creatorId: string): SocialAccountView[] {
  return db.accounts.filter((a) => a.creatorId === creatorId).map((a) => accountView(db, a));
}

/** FR-07: at least one connected account synced in the last 7 days. */
export function isVerified(db: DemoDb, creatorId: string): boolean {
  return accountsOf(db, creatorId).some((a) => a.status === "connected" && a.ageDays !== null && !a.stale);
}

export function translated<F extends string>(entity: Record<F, string> & { i18n?: Translations<string> }, field: F): TranslatedText {
  const i18n: Translations<"text"> = {};
  for (const [locale, fields] of Object.entries(entity.i18n ?? {})) {
    const text = fields?.[field];
    if (text) i18n[locale as keyof typeof i18n] = { text };
  }
  return { text: entity[field], ...(Object.keys(i18n).length ? { i18n } : {}) };
}

/** Notices store only the actor's name: match it back to the brand or creator to get its translations. */
export function translatedName(db: DemoDb, name: string): TranslatedText {
  const brand = db.brands.find((b) => b.name === name);
  if (brand) return translated(brand, "name");
  const creator = db.creators.find((c) => c.displayName === name);
  return creator ? translated(creator, "displayName") : { text: name };
}

export function brandRef(db: DemoDb, brand: BrandProfile): BrandRef {
  return {
    id: brand.id,
    userId: db.users.find((u) => u.brandId === brand.id)?.id ?? "",
    name: brand.name,
    logo: brand.logo,
    cityId: brand.cityId,
    industryId: brand.industryId,
    website: brand.website,
    ...(brand.i18n ? { i18n: brand.i18n } : {}),
  };
}

export function creatorRef(db: DemoDb, creator: CreatorProfile): CreatorRef {
  return {
    id: creator.id,
    userId: creator.userId,
    displayName: creator.displayName,
    photo: creator.photo,
    cityId: creator.cityId,
    nicheIds: creator.nicheIds,
    verified: isVerified(db, creator.id),
    ...(creator.i18n ? { i18n: creator.i18n } : {}),
  };
}

export function completenessOf(db: DemoDb, creator: CreatorProfile): ProfileCompleteness {
  const rates = db.rateCards.filter((r) => r.creatorId === creator.id);
  const accounts = db.accounts.filter((a) => a.creatorId === creator.id && a.status === "connected");
  const platformsWithoutRate = ALL_PLATFORMS.filter((p) => !rates.some((r) => r.platform === p));
  const missing: ProfileCompleteness["missing"] = [];
  if (!creator.photo) missing.push("photo");
  if (!creator.bio.trim()) missing.push("bio");
  if (creator.nicheIds.length === 0) missing.push("niches");
  else if (creator.languageIds.length === 0) missing.push("languages");
  if (accounts.length === 0) missing.push("account");
  if (rates.length === 0) missing.push("rate_card");
  else if (platformsWithoutRate.length > 0) missing.push("rate_for_every_account");
  return { percent: Math.round(((5 - missing.length) / 5) * 100), missing, platformsWithoutRate };
}

export function creatorProfileView(db: DemoDb, creator: CreatorProfile, viewerBrandId: string | null): CreatorProfileView {
  return {
    profile: creator,
    accounts: accountsOf(db, creator.id),
    rateCards: db.rateCards.filter((r) => r.creatorId === creator.id),
    verified: isVerified(db, creator.id),
    completeness: completenessOf(db, creator),
    viewer: viewerBrandId
      ? {
          saved: db.saved.some((s) => s.brandId === viewerBrandId && s.creatorId === creator.id),
          invitedCampaignIds: invitedCampaignIds(db, viewerBrandId, creator.id),
          unavailableCampaignIds: invitedCampaignIds(db, viewerBrandId, creator.id, true),
        }
      : null,
  };
}

/** Open campaigns of this brand the creator is invited to or has applied to; `anyState` includes ended ones, which `invite` also refuses. */
function invitedCampaignIds(db: DemoDb, brandId: string, creatorId: string, anyState = false): string[] {
  const open = new Set(db.campaigns.filter((c) => c.brandId === brandId && c.state === "open").map((c) => c.id));
  return db.applications
    .filter((a) => a.creatorId === creatorId && open.has(a.campaignId) && (anyState || !["declined", "withdrawn", "rejected"].includes(a.state)))
    .map((a) => a.campaignId);
}

export function creatorCard(db: DemoDb, creator: CreatorProfile, viewerBrandId: string | null, platform?: Platform): CreatorCard {
  const accounts = accountsOf(db, creator.id)
    .filter((a) => a.status === "connected" && a.latest)
    .map((a) => ({
      platform: a.platform,
      handle: a.handle,
      followers: a.latest!.followers,
      engagementRate: a.latest!.engagementRate,
      avgViews: a.latest!.avgViews,
      lastSyncedAt: a.lastSyncedAt,
      ageDays: a.ageDays,
      stale: a.stale,
    }))
    .sort((a, b) => b.followers - a.followers);
  const primary = (platform ? accounts.find((a) => a.platform === platform) : accounts[0]) ?? null;
  const rates = db.rateCards.filter((r) => r.creatorId === creator.id).sort((a, b) => a.price - b.price);
  // The headline format of each platform, so the card reads "Reel from IQD 700,000".
  const headline = (p: Platform) => rates.filter((r) => r.platform === p).sort((a, b) => b.price - a.price)[0];
  const starting = (primary && headline(primary.platform)) || rates[rates.length - 1] || null;
  return {
    id: creator.id,
    displayName: creator.displayName,
    publicHandle: creator.publicProfileEnabled ? creator.publicHandle : null,
    photo: creator.photo,
    nicheIds: creator.nicheIds,
    cityId: creator.cityId,
    country: creator.country,
    languageIds: creator.languageIds,
    verified: isVerified(db, creator.id),
    accounts,
    primary,
    startingRate: starting ? { platform: starting.platform, format: starting.format, price: starting.price } : null,
    saved: viewerBrandId ? db.saved.some((s) => s.brandId === viewerBrandId && s.creatorId === creator.id) : false,
    invitedCampaignIds: viewerBrandId ? invitedCampaignIds(db, viewerBrandId, creator.id) : [],
    joinedAt: creator.createdAt,
    ...(creator.i18n ? { i18n: creator.i18n } : {}),
  };
}

// ---------------------------------------------------------------- campaigns

export function campaignCounts(db: DemoDb, campaignId: string): CampaignCounts {
  const apps = db.applications.filter((a) => a.campaignId === campaignId);
  const live = apps.filter((a) => a.state === "applied" || a.state === "shortlisted" || a.state === "accepted");
  const unseen = apps.filter((a) => !a.seenByBrand && (a.state === "applied" || a.state === "shortlisted"));
  const deals = db.deals.filter((d) => d.campaignId === campaignId);
  return {
    applicants: live.length,
    newApplicants: unseen.length,
    newVerifiedApplicants: unseen.filter((a) => isVerified(db, a.creatorId)).length,
    shortlisted: apps.filter((a) => a.state === "shortlisted").length,
    invited: apps.filter((a) => a.state === "invited").length,
    rejected: apps.filter((a) => a.state === "rejected").length,
    deals: deals.length,
    dealsInProgress: deals.filter((d) => d.state === "negotiating" || d.state === "active" || d.state === "in_review").length,
  };
}

export function closesInDays(campaign: Campaign): number | null {
  return campaign.applicationDeadline ? daysBetween(DEMO_TODAY, campaign.applicationDeadline) : null;
}

/** Most followers among the creator's connected accounts on the given platforms. */
export function followersOn(db: DemoDb, creatorId: string, platforms: Platform[]): number {
  return accountsOf(db, creatorId)
    .filter((a) => a.status === "connected" && a.latest && platforms.includes(a.platform))
    .reduce((best, a) => Math.max(best, a.latest!.followers), 0);
}

// ---------------------------------------------------------------- payments

/** `overdue` is never stored: a pending payment is overdue from the day after its due date. */
export function paymentView(payment: Payment): Payment {
  const overdue = payment.state === "pending" && !payment.closedByAdminAt && daysBetween(payment.dueDate, DEMO_TODAY) > 0;
  return overdue ? { ...payment, state: "overdue" } : { ...payment };
}

export function daysOverdue(payment: Payment): number {
  return payment.state === "pending" && !payment.closedByAdminAt ? Math.max(daysBetween(payment.dueDate, DEMO_TODAY), 0) : 0;
}

export function paymentTotals(payments: Payment[]): PaymentTotals {
  const totals: PaymentTotals = {
    agreed: 0,
    owed: 0,
    owedCount: 0,
    markedPaid: 0,
    markedPaidCount: 0,
    confirmed: 0,
    confirmedCount: 0,
    overdue: 0,
    overdueCount: 0,
    overdueMaxDays: 0,
    outstanding: 0,
    outstandingCount: 0,
  };
  for (const raw of payments) {
    const p = paymentView(raw);
    totals.agreed += p.amount;
    // Closed by an admin at a dispute's settlement: owed no more.
    if (p.closedByAdminAt) continue;
    if (p.state === "confirmed") {
      totals.confirmed += p.amount;
      totals.confirmedCount++;
      continue;
    }
    totals.outstanding += p.amount;
    totals.outstandingCount++;
    if (p.state === "marked_paid") {
      totals.markedPaid += p.amount;
      totals.markedPaidCount++;
      continue;
    }
    totals.owed += p.amount;
    totals.owedCount++;
    if (p.state === "overdue") {
      totals.overdue += p.amount;
      totals.overdueCount++;
      totals.overdueMaxDays = Math.max(totals.overdueMaxDays, daysOverdue(raw));
    }
  }
  return totals;
}

/** Payments of deals that were signed and not cancelled: the ones that count in totals. */
export function countedPayments(db: DemoDb, dealIds: Set<string>): Payment[] {
  const cancelled = new Set(db.deals.filter((d) => d.state === "cancelled").map((d) => d.id));
  return db.payments.filter((p) => dealIds.has(p.dealId) && !cancelled.has(p.dealId));
}

/** The API's `wasla.payments.auto-confirm-days`. */
export const AUTO_CONFIRM_DAYS = 14;

/** A payment with what its viewer may do, by the API's rules; `party` is null for an admin. */
export function dealPayment(payment: Payment, deal: Deal, party: Party | null): DealPayment {
  const live = deal.state === "active" || deal.state === "in_review";
  const marked = live && payment.state === "marked_paid";
  return {
    ...paymentView(payment),
    notReceivedNote: payment.notReceivedNote ?? null,
    autoConfirmsOn: marked && payment.markedPaidAt ? addDays(dayOf(payment.markedPaidAt), AUTO_CONFIRM_DAYS) : null,
    closedByAdminAt: payment.closedByAdminAt ?? null,
    can: {
      markPaid: live && party === "brand" && payment.state === "pending",
      unmark: marked && party === "brand",
      confirm: marked && party === "creator",
      reportNotReceived: marked && party === "creator",
    },
  };
}

export function paymentRow(db: DemoDb, payment: Payment, party: (deal: Deal) => Party | null): PaymentRow {
  const deal = db.deals.find((d) => d.id === payment.dealId)!;
  const campaign = db.campaigns.find((c) => c.id === deal.campaignId)!;
  return {
    payment: dealPayment(payment, deal, party(deal)),
    of: db.payments.filter((p) => p.dealId === deal.id).length,
    deal: { id: deal.id, state: deal.state },
    campaign: { id: campaign.id, title: campaign.title, ...(campaign.i18n ? { i18n: campaign.i18n } : {}) },
    brand: brandRef(db, db.brands.find((b) => b.id === deal.brandId)!),
    creator: creatorRef(db, db.creators.find((c) => c.id === deal.creatorId)!),
    daysOverdue: daysOverdue(payment),
  };
}

export const PAYMENTS_CSV_HEADER =
  "campaign,brand,creator,payment,of,amount,currency,due_date,state,days_overdue,reference,marked_paid_at,confirmed_at,deal_id,payment_id";

/** The payments list as the API's CSV: a byte order mark, the same header and columns, text kept from running as a formula. */
export function paymentsCsv(rows: PaymentRow[]): string {
  const cell = (value: string | number | null) => {
    const text = String(value ?? "");
    const safe = /^[=+\-@\t\r]/.test(text) ? `'${text}` : text;
    return /[",\r\n]/.test(safe) ? `"${safe.replace(/"/g, '""')}"` : safe;
  };
  const lines = rows.map(({ payment: p, ...row }) =>
    [row.campaign.title, row.brand.name, row.creator.displayName, p.sequence, row.of, p.amount, p.currency, p.dueDate, p.closedByAdminAt ? `${p.state}_closed` : p.state, row.daysOverdue, p.reference, p.markedPaidAt, p.confirmedAt, row.deal.id, p.id]
      .map(cell)
      .join(","),
  );
  return "\uFEFF" + [PAYMENTS_CSV_HEADER, ...lines].map((line) => line + "\r\n").join("");
}

// ---------------------------------------------------------------- deals

export function termsOf(db: DemoDb, dealId: string): ContractTerms[] {
  return db.terms.filter((t) => t.dealId === dealId).sort((a, b) => b.version - a.version);
}

export function currentTerms(db: DemoDb, deal: Deal): ContractTerms {
  return db.terms.find((t) => t.dealId === deal.id && t.version === deal.currentVersion)!;
}

export function nextStep(db: DemoDb, deal: Deal, viewer: Party): DealNextStep {
  if (deal.state === "cancelled") return "cancelled";
  if (deal.state === "disputed") return "with_admin";
  if (deal.state === "completed") return "paid_and_confirmed";
  if (deal.state === "negotiating") {
    const terms = currentTerms(db, deal);
    const mine = viewer === "brand" ? terms.acceptedByBrandAt : terms.acceptedByCreatorAt;
    return mine ? "waiting_for_other_side" : "review_terms";
  }
  const deliverables = db.deliverables.filter((d) => d.dealId === deal.id);
  const payments = db.payments.filter((p) => p.dealId === deal.id).map(paymentView);
  const toSubmit = deliverables.some((d) => d.state === "todo" || d.state === "changes_requested");
  const submitted = deliverables.some((d) => d.state === "submitted");
  if (viewer === "brand") {
    if (submitted) return "review_deliverable";
    if (payments.some((p) => p.state === "overdue")) return "payment_overdue";
    if (toSubmit) return "waiting_for_creator";
    if (payments.some((p) => p.state === "pending")) return "mark_payment";
    return "waiting_for_creator";
  }
  if (payments.some((p) => p.state === "marked_paid")) return "confirm_payment";
  if (toSubmit) return "submit_deliverable";
  if (submitted) return "waiting_for_other_side";
  return "waiting_for_payment";
}

/** Days late and what the viewer may do, by the API's rules (THE-19). */
export function deliverableView(deliverable: Deliverable, deal: Deal, viewer: Party | null, revisionsLeft: number): DealDeliverable {
  const live = deal.state === "active" || deal.state === "in_review";
  const open = deliverable.state === "todo" || deliverable.state === "changes_requested";
  const reached = open || !deliverable.submittedAt ? DEMO_TODAY : dayOf(deliverable.submittedAt);
  const review = live && viewer === "brand" && deliverable.state === "submitted";
  return {
    ...deliverable,
    daysLate: Math.max(daysBetween(deliverable.dueDate, reached), 0),
    can: { submit: live && viewer === "creator" && deliverable.state !== "approved", approve: review, requestChanges: review && revisionsLeft > 0 },
  };
}

/**
 * What `userId`, a party, has not read of the deal's thread: everything after their mark except
 * the opening line, their own messages and the system lines their own side caused.
 */
export function unreadMessages(db: DemoDb, dealId: string, userId: string): number {
  const mark = db.messageReads.find((r) => r.dealId === dealId && r.userId === userId)?.at ?? DEMO_NOW;
  const deal = db.deals.find((d) => d.id === dealId)!;
  const side: Party = db.brands.find((b) => b.id === deal.brandId)?.userId === userId ? "brand" : "creator";
  return db.messages.filter(
    (m) =>
      m.dealId === dealId &&
      m.createdAt > mark &&
      m.system?.event !== "deal_created" &&
      (m.kind === "system" ? m.authorParty !== side : m.authorUserId !== userId),
  ).length;
}

/** `readerId` is the party whose unread count the row carries; without one (an admin) it is 0. */
export function dealSummary(db: DemoDb, deal: Deal, viewer: Party, readerId?: string): DealSummary {
  const campaign = db.campaigns.find((c) => c.id === deal.campaignId)!;
  const deliverables = db.deliverables.filter((d) => d.dealId === deal.id);
  return {
    deal,
    campaign: { id: campaign.id, title: campaign.title, ...(campaign.i18n ? { i18n: campaign.i18n } : {}) },
    brand: brandRef(db, db.brands.find((b) => b.id === deal.brandId)!),
    creator: creatorRef(db, db.creators.find((c) => c.id === deal.creatorId)!),
    deliverablesApproved: deliverables.filter((d) => d.state === "approved").length,
    deliverablesTotal: deliverables.length,
    nextStep: nextStep(db, deal, viewer),
    unreadMessages: readerId ? unreadMessages(db, deal.id, readerId) : 0,
  };
}

export function paginate<T>(items: T[], page = 1, pageSize = 10) {
  const size = Math.max(1, pageSize);
  const pageCount = Math.max(1, Math.ceil(items.length / size));
  const current = Math.min(Math.max(1, page), pageCount);
  return { items: items.slice((current - 1) * size, current * size), total: items.length, page: current, pageSize: size, pageCount };
}
