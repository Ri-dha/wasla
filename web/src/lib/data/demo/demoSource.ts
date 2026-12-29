/**
 * `DataSource` against the in-memory demo store. It enforces the same rules the API will (who may
 * act, which state moves are allowed, the email and review gate), so the demo behaves like the
 * real product and pages can be built against it.
 */

import { DataError, type DataSource, type SignUpInput } from "../source";
import type {
  AdminDealRow,
  AdminUserRow,
  Application,
  AttentionItem,
  BrandCampaignRow,
  Campaign,
  CampaignInput,
  CampaignListing,
  ContractTerms,
  CreatorProfile,
  DataErrorCode,
  Deal,
  DealDetail,
  DealState,
  DealTab,
  FileRef,
  MyApplicationRow,
  Notification,
  NotificationKind,
  Party,
  Platform,
  SystemEvent,
  TermsInput,
  User,
} from "../types";
import { DEMO_TODAY, addDays, dayOf, daysBetween, demoTimestamp } from "./clock";
import type { DemoDb } from "./db";
import { adminReport, brandReport, campaignReport, creatorReport } from "./reports";
import { personas, referenceLists } from "./seed";
import { defaultPrefs } from "./seed/brands";
import { demoFile } from "./seed/files";
import { KEPT_UPLOADS_MAX_CHARS, KEPT_UPLOAD_MAX_BYTES, getDemoStore, type DemoStore } from "./store";
import { diffTerms, termsInputOf, viewsByDay } from "./terms";
import {
  ALL_PLATFORMS,
  accountView,
  accountsOf,
  brandRef,
  campaignCounts,
  closesInDays,
  countedPayments,
  creatorCard,
  creatorProfileView,
  creatorRef,
  currentTerms,
  dealSummary,
  unreadMessages,
  deliverableView,
  paginate,
  dealPayment,
  paymentRow,
  paymentsCsv,
  paymentTotals,
  paymentView,
  termsOf,
  translated,
  translatedName,
} from "./views";

const MAX_FILE_BYTES = 10 * 1024 * 1024;
/** FR-23: the two sides write while the deal is negotiating, active or in review. */
/** The thread closes when the deal is completed or cancelled; a disputed deal's two sides keep writing. */
const THREAD_OPEN: DealState[] = ["negotiating", "active", "in_review", "disputed"];
const DISPUTABLE: DealState[] = ["active", "in_review"];
const ATTACHMENT_TYPES = ["image/jpeg", "image/png", "application/pdf"];
const OPEN_DEAL_STATES: DealState[] = ["negotiating", "active", "in_review", "disputed"];

/** Each async method of the interface, as a plain function; `createDemoSource` adds the waiting. */
type Sync<T> = {
  [G in keyof T]: { [M in keyof T[G]]: T[G][M] extends (...args: infer A) => Promise<infer R> ? (...args: A) => R : never };
};

const fail = (code: DataErrorCode, details: Record<string, string | number> = {}): never => {
  throw new DataError(code, details);
};

const isWholeAmount = (value: unknown): value is number => typeof value === "number" && Number.isInteger(value) && value > 0;
const isDay = (value: unknown): value is string => typeof value === "string" && /^\d{4}-\d{2}-\d{2}$/.test(value);

export interface DemoSourceOptions {
  store?: DemoStore;
  /** Artificial wait per call so loading states show. Default 150 ms; tests pass 0. */
  latencyMs?: number;
}

export function createDemoSource(options: DemoSourceOptions = {}): DataSource {
  const store = options.store ?? getDemoStore();
  const latencyMs = options.latencyMs ?? 150;
  const db = (): DemoDb => store.db;

  // ---------------------------------------------------------------- small tools

  const now = () => demoTimestamp(++db().tick);
  const newId = (prefix: string) => `${prefix}-n${db().nextId++}`;

  const currentUser = (): User | null => {
    const user = db().users.find((u) => u.id === db().sessionUserId) ?? null;
    return user && user.status === "active" ? user : null;
  };
  const me = (): User => currentUser() ?? fail("not_signed_in");
  const meAs = (role: User["role"]): User => {
    const user = me();
    return user.role === role ? user : fail("not_allowed");
  };
  const myBrandId = () => meAs("BRAND").brandId!;
  const myCreatorId = () => meAs("CREATOR").creatorId!;
  /** FR-02 and the sign-up review: both must pass before publishing or applying. */
  const gateCode = (user: User): DataErrorCode | null =>
    !user.emailVerified ? "email_unverified" : user.reviewStatus === "pending" ? "review_pending" : user.reviewStatus === "rejected" ? "review_rejected" : null;
  const gate = (user: User) => {
    const code = gateCode(user);
    if (code) fail(code);
  };

  const find = <T extends { id: string }>(rows: T[], id: string): T => rows.find((row) => row.id === id) ?? fail("not_found");
  const brandOf = (id: string) => find(db().brands, id);
  const creatorOf = (id: string) => find(db().creators, id);
  const userOfBrand = (brandId: string) => db().users.find((u) => u.brandId === brandId)!;
  const userOfCreator = (creatorId: string) => db().users.find((u) => u.creatorId === creatorId)!;
  const isActiveUser = (userId: string) => db().users.find((u) => u.id === userId)?.status === "active";
  const nameOf = (user: User): string => {
    if (user.brandId) {
      const brand = brandOf(user.brandId);
      return `${brand.contactName}, ${brand.name}`;
    }
    return user.creatorId ? creatorOf(user.creatorId).displayName : user.displayName;
  };
  const shortNameOf = (user: User): string => (user.brandId ? brandOf(user.brandId).name : nameOf(user));

  function notify(
    userId: string,
    kind: NotificationKind,
    topic: Notification["topic"],
    target: Notification["target"],
    extra: Partial<Pick<Notification, "actorName" | "campaignId" | "campaignTitle" | "dealId" | "amount" | "count" | "detail">> = {},
  ) {
    db().notifications.push({
      id: newId("note"),
      userId,
      kind,
      topic,
      createdAt: now(),
      readAt: null,
      actorName: null,
      campaignId: null,
      campaignTitle: null,
      dealId: null,
      amount: null,
      count: null,
      detail: null,
      ...extra,
      target,
    });
  }

  // ---------------------------------------------------------------- deal tools

  const partyOf = (deal: Deal, user: User): Party | null =>
    user.brandId === deal.brandId ? "brand" : user.creatorId === deal.creatorId ? "creator" : null;
  /** FR-03: only the two sides and admins can open a deal. */
  const readDeal = (dealId: string): { deal: Deal; user: User; party: Party | null } => {
    const user = me();
    const deal = find(db().deals, dealId);
    const party = partyOf(deal, user);
    if (!party && user.role !== "ADMIN") fail("not_allowed");
    return { deal, user, party };
  };
  const actOnDeal = (dealId: string): { deal: Deal; user: User; party: Party } => {
    const { deal, user, party } = readDeal(dealId);
    return party ? { deal, user, party } : fail("not_allowed");
  };
  const otherSide = (deal: Deal, party: Party): User => (party === "brand" ? userOfCreator(deal.creatorId) : userOfBrand(deal.brandId));
  const campaignOf = (deal: Deal) => find(db().campaigns, deal.campaignId);
  const dealContext = (deal: Deal) => ({ dealId: deal.id, campaignId: deal.campaignId, campaignTitle: campaignOf(deal).title });
  const dealAttention = (deal: Deal) => ({ ...dealContext(deal), campaign: translated(campaignOf(deal), "title") });

  function audit(deal: Deal, entity: "deal" | "deliverable" | "payment" | "terms", entityId: string, from: string | null, to: string, by: User | null) {
    db().audit.push({ id: newId("audit"), dealId: deal.id, entity, entityId, from, to, byUserId: by?.id ?? null, byName: by ? nameOf(by) : "Wasla", at: now() });
  }

  function systemLine(deal: Deal, event: SystemEvent, params: Record<string, string | number>, by: User | null) {
    db().messages.push({
      id: newId("msg"),
      dealId: deal.id,
      kind: "system",
      authorUserId: by?.id ?? null,
      authorParty: by ? (by.role === "ADMIN" ? "admin" : partyOf(deal, by)) : null,
      authorName: by ? nameOf(by) : "Wasla",
      body: "",
      attachments: [],
      createdAt: now(),
      system: { event, params },
    });
  }

  function setDealState(deal: Deal, to: DealState, by: User | null) {
    if (deal.state === to) return;
    audit(deal, "deal", deal.id, deal.state, to, by);
    deal.state = to;
  }

  /** FR-09: a closed campaign becomes completed when every deal in it is completed or cancelled. */
  function settleCampaign(campaignId: string) {
    const campaign = find(db().campaigns, campaignId);
    const deals = db().deals.filter((d) => d.campaignId === campaignId);
    if (campaign.state === "closed" && deals.length > 0 && deals.every((d) => d.state === "completed" || d.state === "cancelled")) {
      campaign.state = "completed";
    }
  }

  /** FR-22, and the in_review/active flip that follows deliverable changes. */
  function settleDeal(deal: Deal, by: User | null) {
    if (deal.state !== "active" && deal.state !== "in_review") return;
    const deliverables = db().deliverables.filter((d) => d.dealId === deal.id);
    const payments = db().payments.filter((p) => p.dealId === deal.id);
    if (deliverables.length > 0 && deliverables.every((d) => d.state === "approved") && payments.every((p) => p.state === "confirmed")) {
      setDealState(deal, "completed", by);
      deal.completedAt = now();
      systemLine(deal, "deal_completed", {}, null);
      for (const user of [userOfBrand(deal.brandId), userOfCreator(deal.creatorId)]) {
        notify(user.id, "deal_completed", "terms", { type: "deal", id: deal.id, tab: "work" }, dealContext(deal));
      }
      settleCampaign(deal.campaignId);
      return;
    }
    setDealState(deal, deliverables.some((d) => d.state === "submitted") ? "in_review" : "active", by);
  }

  /** FR-17: a deal in `negotiating` with draft terms copied from the campaign and the creator's price. */
  function openDeal(application: Application, campaign: Campaign, price: number, by: User): Deal {
    const creator = creatorOf(application.creatorId);
    const connected = accountsOf(db(), creator.id).filter((a) => a.status === "connected").map((a) => a.platform);
    const platform: Platform = campaign.platforms.find((p) => connected.includes(p)) ?? campaign.platforms[0] ?? "instagram";
    const due = campaign.contentDueDate ?? addDays(DEMO_TODAY, 21);
    const first = Math.round(price / 2 / 1000) * 1000;
    const deal: Deal = {
      id: newId("deal"),
      campaignId: campaign.id,
      brandId: campaign.brandId,
      creatorId: creator.id,
      applicationId: application.id,
      state: "negotiating",
      currentVersion: 1,
      lockedVersion: null,
      totalPrice: price,
      revisionsUsed: 0,
      createdAt: now(),
      startedAt: null,
      completedAt: null,
      cancelledAt: null,
      dispute: null,
    };
    db().deals.push(deal);
    db().terms.push({
      id: `${deal.id}-v1`,
      dealId: deal.id,
      version: 1,
      deliverables: (campaign.deliverableTypes.length ? campaign.deliverableTypes : (["post"] as const)).map((type) => ({
        // A plain starting title; both sides can reword it in the draft.
        title: type === "story" ? "Stories, set of 3" : `1 ${type}`,
        type,
        platform,
        dueDate: due,
      })),
      price,
      revisions: 1,
      usageRights: "organic_repost_3m",
      payments: [
        { trigger: "on_start", amount: first, dueDate: addDays(DEMO_TODAY, 7) },
        { trigger: "after_approval", amount: price - first, dueDate: addDays(due, 7) },
      ],
      editedBy: "system",
      editedByUserId: null,
      createdAt: deal.createdAt,
      acceptedByBrandAt: null,
      acceptedByCreatorAt: null,
      lockedAt: null,
      changes: [],
    });
    application.dealId = deal.id;
    audit(deal, "deal", deal.id, null, "negotiating", by);
    const opening = { source: application.origin, actor: creator.displayName, amount: price };
    systemLine(deal, "deal_created", application.origin === "application" && application.pitch ? { ...opening, pitch: application.pitch } : opening, userOfCreator(creator.id));
    return deal;
  }

  function dealDetail(deal: Deal, user: User): DealDetail {
    const party = partyOf(deal, user);
    const terms = currentTerms(db(), deal);
    const locked = deal.lockedVersion !== null;
    const payments = db().payments.filter((p) => p.dealId === deal.id).sort((a, b) => a.sequence - b.sequence);
    const iAccepted = party === "brand" ? !!terms.acceptedByBrandAt : party === "creator" ? !!terms.acceptedByCreatorAt : false;
    const revisionsLeft = Math.max(terms.revisions - deal.revisionsUsed, 0);
    return {
      ...dealSummary(db(), deal, party ?? "brand", party ? user.id : undefined),
      viewerParty: party,
      terms,
      versions: termsOf(db(), deal.id),
      deliverables: db()
        .deliverables.filter((d) => d.dealId === deal.id)
        .map((d) => deliverableView(d, deal, party, revisionsLeft)),
      payments: payments.map((p) => dealPayment(p, deal, party)),
      totals: locked ? paymentTotals(payments) : { ...paymentTotals([]), agreed: deal.totalPrice },
      revisionsLeft,
      can: {
        editTerms: !!party && deal.state === "negotiating",
        acceptTerms: !!party && deal.state === "negotiating" && !iAccepted,
        cancel: !!party && deal.state === "negotiating",
        raiseDispute: !!party && DISPUTABLE.includes(deal.state),
        withdrawDispute: !!party && deal.state === "disputed" && deal.dispute?.raisedByUserId === user.id,
        settleDispute: user.role === "ADMIN" && deal.state === "disputed",
        sendMessage: !!party && THREAD_OPEN.includes(deal.state),
      },
      history: db()
        .audit.filter((a) => a.dealId === deal.id)
        .sort((a, b) => b.at.localeCompare(a.at)),
    };
  }

  function validateTerms(input: TermsInput) {
    if (!input.deliverables.length) fail("validation", { field: "deliverables" });
    for (const d of input.deliverables) {
      if (!d.title.trim()) fail("validation", { field: "deliverables.title" });
      if (!isDay(d.dueDate)) fail("validation", { field: "deliverables.dueDate" });
    }
    if (!isWholeAmount(input.price)) fail("validation", { field: "price" });
    if (!Number.isInteger(input.revisions) || input.revisions < 0 || input.revisions > 5) fail("validation", { field: "revisions" });
    if (!input.payments.length) fail("validation", { field: "payments" });
    for (const p of input.payments) {
      if (!isWholeAmount(p.amount)) fail("validation", { field: "payments.amount" });
      if (!isDay(p.dueDate)) fail("validation", { field: "payments.dueDate" });
    }
    const scheduled = input.payments.reduce((sum, p) => sum + p.amount, 0);
    if (scheduled !== input.price) fail("payments_mismatch", { price: input.price, scheduled });
  }

  // ---------------------------------------------------------------- campaign tools

  function validateCampaign(input: CampaignInput, forPublish: boolean) {
    if (!input.title?.trim()) fail("validation", { field: "title" });
    if (input.nicheIds.length > 3) fail("validation", { field: "nicheIds" });
    for (const amount of [input.budgetMin, input.budgetMax]) {
      if (amount !== null && !isWholeAmount(amount)) fail("validation", { field: "budget" });
    }
    if (input.budgetMin !== null && input.budgetMax !== null && input.budgetMin > input.budgetMax) fail("validation", { field: "budget" });
    if (!Number.isInteger(input.followerMin) || input.followerMin < 0) fail("validation", { field: "followerMin" });
    if (!forPublish) return;
    if (!input.brief.trim()) fail("validation", { field: "brief" });
    if (!input.platforms.length) fail("validation", { field: "platforms" });
    if (!input.deliverableTypes.length) fail("validation", { field: "deliverableTypes" });
    if (input.budgetMin === null || input.budgetMax === null) fail("validation", { field: "budget" });
    if (!input.nicheIds.length) fail("validation", { field: "nicheIds" });
    if (!isDay(input.applicationDeadline) || input.applicationDeadline < DEMO_TODAY) fail("validation", { field: "applicationDeadline" });
    if (!isDay(input.contentDueDate) || input.contentDueDate < input.applicationDeadline!) fail("validation", { field: "contentDueDate" });
  }

  /** Once open, only the text changes and the two dates only move later: the API's rule. */
  function checkOpenEdit(campaign: Campaign, input: CampaignInput) {
    const same = (a: string[], b: string[]) => a.length === b.length && a.every((value) => b.includes(value));
    const unchanged: [string, boolean][] = [
      ["platforms", same(campaign.platforms, input.platforms)],
      ["deliverableTypes", same(campaign.deliverableTypes, input.deliverableTypes)],
      ["budgetMin", campaign.budgetMin === input.budgetMin],
      ["budgetMax", campaign.budgetMax === input.budgetMax],
      ["nicheIds", same(campaign.nicheIds, input.nicheIds)],
      ["targetCountry", campaign.targetCountry === (input.targetCountry || "IQ")],
      ["followerMin", campaign.followerMin === input.followerMin],
    ];
    const changed = unchanged.find(([, kept]) => !kept);
    if (changed) fail("invalid_state", { field: changed[0] });
    for (const field of ["applicationDeadline", "contentDueDate"] as const) {
      const wanted = input[field];
      if (!wanted || wanted < (campaign[field] ?? "")) fail("invalid_state", { field });
    }
  }

  const campaignFields = (input: CampaignInput) => ({
    title: input.title.trim(),
    summary: (input.summary ?? input.brief.split(/(?<=[.!?؟])\s/)[0] ?? "").trim().slice(0, 140),
    brief: input.brief,
    requirements: input.requirements ?? [],
    platforms: input.platforms,
    deliverableTypes: input.deliverableTypes,
    budgetMin: input.budgetMin,
    budgetMax: input.budgetMax,
    nicheIds: input.nicheIds,
    targetCountry: input.targetCountry || "IQ",
    followerMin: input.followerMin,
    applicationDeadline: input.applicationDeadline,
    contentDueDate: input.contentDueDate,
  });

  const myCampaign = (campaignId: string): Campaign => {
    const campaign = find(db().campaigns, campaignId);
    return campaign.brandId === myBrandId() ? campaign : fail("not_allowed");
  };

  const campaignRow = (campaign: Campaign): BrandCampaignRow => ({ campaign, counts: campaignCounts(db(), campaign.id) });

  /** Open, not past its deadline, and from a brand that is not suspended. */
  const isBrowsable = (campaign: Campaign) =>
    campaign.state === "open" && (closesInDays(campaign) ?? 0) >= 0 && isActiveUser(brandOf(campaign.brandId).userId);

  // FR-11: a follower minimum is shown but not enforced until follower counts are real (THE-24 to THE-28).
  // Enforcement goes here, as in the API's ApplicationService.
  const ELIGIBLE = true;

  function listing(campaign: Campaign, creatorId: string | null): CampaignListing {
    const mine = creatorId ? db().applications.find((a) => a.campaignId === campaign.id && a.creatorId === creatorId) : undefined;
    return {
      campaign,
      brand: brandRef(db(), brandOf(campaign.brandId)),
      myApplication: mine ? { id: mine.id, state: mine.state, dealId: mine.dealId } : null,
      eligible: ELIGIBLE,
      closesInDays: closesInDays(campaign),
    };
  }

  /** Why this creator cannot apply right now, in the order the checks run; null if they can. */
  function applyBlock(campaign: Campaign, user: User): DataErrorCode | null {
    const gated = gateCode(user);
    if (gated) return gated;
    if (campaign.state !== "open") return "invalid_state";
    if (campaign.applicationDeadline && campaign.applicationDeadline < DEMO_TODAY) return "deadline_passed";
    if (db().applications.some((a) => a.campaignId === campaign.id && a.creatorId === user.creatorId && a.state !== "withdrawn" && a.state !== "declined")) return "already_applied";
    return null;
  }

  const myApplicationOnMyCampaign = (applicationId: string): { application: Application; campaign: Campaign; user: User } => {
    const user = meAs("BRAND");
    const application = find(db().applications, applicationId);
    const campaign = find(db().campaigns, application.campaignId);
    return campaign.brandId === user.brandId ? { application, campaign, user } : fail("not_allowed");
  };
  const myOwnApplication = (applicationId: string): { application: Application; campaign: Campaign; user: User } => {
    const user = meAs("CREATOR");
    const application = find(db().applications, applicationId);
    return application.creatorId === user.creatorId ? { application, campaign: find(db().campaigns, application.campaignId), user } : fail("not_allowed");
  };

  function decide(applicationId: string, from: Application["state"][], to: Application["state"], kind: NotificationKind | null) {
    const { application, campaign, user } = myApplicationOnMyCampaign(applicationId);
    if (!from.includes(application.state)) fail("invalid_state", { state: application.state });
    application.state = to;
    application.decidedAt = now();
    application.seenByBrand = true;
    if (kind) {
      notify(userOfCreator(application.creatorId).id, kind, "applications", { type: "applications" }, {
        actorName: shortNameOf(user),
        campaignId: campaign.id,
        campaignTitle: campaign.title,
      });
    }
    return { application, campaign, user };
  }

  const applicationRow = (application: Application): MyApplicationRow => {
    const campaign = find(db().campaigns, application.campaignId);
    const deal = application.dealId ? db().deals.find((d) => d.id === application.dealId) : undefined;
    return {
      application,
      campaign: {
        id: campaign.id,
        title: campaign.title,
        platforms: campaign.platforms,
        deliverableTypes: campaign.deliverableTypes,
        budgetMin: campaign.budgetMin,
        budgetMax: campaign.budgetMax,
        applicationDeadline: campaign.applicationDeadline,
        state: campaign.state,
        ...(campaign.i18n ? { i18n: campaign.i18n } : {}),
      },
      brand: brandRef(db(), brandOf(campaign.brandId)),
      dealState: deal?.state ?? null,
    };
  };

  // ---------------------------------------------------------------- people tools

  /** FR-16 and the PRD: no suspended creators, none still in review, none whose accounts are all disconnected. */
  function searchable(creator: CreatorProfile): boolean {
    const user = userOfCreator(creator.id);
    if (user.status !== "active" || user.reviewStatus !== "approved") return false;
    const accounts = db().accounts.filter((a) => a.creatorId === creator.id);
    return accounts.length === 0 || accounts.some((a) => a.status === "connected");
  }

  const myCreator = (): CreatorProfile => creatorOf(myCreatorId());
  const myAccount = (accountId: string) => {
    const account = find(db().accounts, accountId);
    return account.creatorId === myCreatorId() ? account : fail("not_allowed");
  };
  const myRate = (rateCardId: string) => {
    const rate = find(db().rateCards, rateCardId);
    return rate.creatorId === myCreatorId() ? rate : fail("not_allowed");
  };

  /** A made-up first reading for a newly connected account, steady for a given handle. */
  function fakeSnapshot(accountId: string, platform: Platform, handle: string, previous?: { followers: number; avgViews: number; engagementRate: number }) {
    const weight = [...handle].reduce((sum, ch) => sum + ch.charCodeAt(0), 0);
    const followers = previous ? Math.round(previous.followers * 1.004) : 4000 + (weight % 90) * 250;
    const engagementRate = previous?.engagementRate ?? 4 + (weight % 40) / 10;
    const interactions = Math.round((engagementRate / 100) * followers);
    const comments = Math.round(interactions * 0.08);
    const shares = platform !== "tiktok";
    db().snapshots.push({
      id: newId("snap"),
      accountId,
      followers,
      avgViews: previous?.avgViews ?? Math.round((followers * (platform === "tiktok" ? 1.2 : 0.4)) / 100) * 100,
      avgLikes: interactions - comments,
      avgComments: comments,
      engagementRate,
      audienceByCountry: shares ? [{ label: "IQ", percent: 82 }, { label: "JO", percent: 5 }, { label: "AE", percent: 5 }, { label: "other", percent: 8 }] : null,
      audienceByAge: shares ? [{ label: "18-24", percent: 40 }, { label: "25-34", percent: 38 }, { label: "35-44", percent: 15 }, { label: "45+", percent: 7 }] : null,
      takenAt: now(),
    });
  }

  function adminUserRow(user: User): AdminUserRow {
    const brand = user.brandId ? brandOf(user.brandId) : null;
    const creator = user.creatorId ? creatorOf(user.creatorId) : null;
    return {
      user,
      name: brand?.name ?? creator?.displayName ?? user.displayName,
      image: brand?.logo ?? creator?.photo ?? null,
      document: db().documents.find((d) => d.userId === user.id) ?? null,
      hasConnectedAccount: creator ? db().accounts.some((a) => a.creatorId === creator.id && a.status === "connected") : null,
    };
  }

  const documentOf = (userId: string) => db().documents.find((d) => d.userId === userId) ?? fail("not_found");

  const needsReview = (user: User) => user.role !== "ADMIN" && user.status === "active" && user.reviewStatus === "pending";

  function storeFile(blob: Blob, name?: string): FileRef {
    if (blob.size > MAX_FILE_BYTES) fail("file_too_large", { maxBytes: MAX_FILE_BYTES });
    const given = name ?? (blob as Blob & { name?: string }).name ?? "file";
    const file: FileRef = {
      id: newId("file"),
      name: given,
      contentType: blob.type || "application/octet-stream",
      size: blob.size,
      url: typeof URL !== "undefined" && typeof URL.createObjectURL === "function" ? URL.createObjectURL(blob) : `demo-upload:${given}`,
    };
    db().uploads.push(file);
    keepBytes(blob, file.id);
    return file;
  }

  /** Keeps a small upload's bytes in the store: its object URL does not survive a reload. */
  function keepBytes(blob: Blob, fileId: string) {
    if (blob.size > KEPT_UPLOAD_MAX_BYTES || typeof FileReader === "undefined") return;
    const reader = new FileReader();
    reader.onload = () => {
      const kept = db().uploadData;
      const used = Object.values(kept).reduce((sum, data) => sum + data.length, 0);
      if (typeof reader.result !== "string" || used + reader.result.length > KEPT_UPLOADS_MAX_CHARS) return;
      if (!db().uploads.some((file) => file.id === fileId)) return;
      kept[fileId] = reader.result;
      store.save();
    };
    reader.readAsDataURL(blob);
  }

  const blankAttention = (id: string, kind: AttentionItem["kind"]): AttentionItem => ({
    id,
    kind,
    actorName: null,
    actor: null,
    actorImage: null,
    campaignId: null,
    campaignTitle: null,
    campaign: null,
    dealId: null,
    paymentId: null,
    deliverableId: null,
    applicationId: null,
    deliverableTitle: null,
    amount: null,
    dueDate: null,
    days: null,
    count: null,
    verifiedCount: null,
    revisionsLeft: null,
    budgetMin: null,
    budgetMax: null,
    changes: [],
  });

  // ---------------------------------------------------------------- the source

  const impl: Sync<DataSource> = {
    session: {
      listDemoPersonas: () => personas,
      signInAs(personaOrUserId) {
        const userId = personas.find((p) => p.id === personaOrUserId)?.userId ?? personaOrUserId;
        const user = find(db().users, userId);
        if (user.status === "suspended") fail("account_suspended");
        if (user.status !== "active") fail("not_found");
        db().sessionUserId = user.id;
        return user;
      },
      signInWithEmail(email) {
        const wanted = email.trim().toLowerCase();
        const user = db().users.find((u) => u.email.toLowerCase() === wanted && u.status !== "deleted") ?? fail("wrong_credentials");
        // FR-04: a suspended user cannot sign in.
        if (user.status === "suspended") fail("account_suspended");
        db().sessionUserId = user.id;
        return user;
      },
      signUp(input: SignUpInput) {
        const email = input.email.trim().toLowerCase();
        if (!/^\S+@\S+\.\S+$/.test(email)) fail("validation", { field: "email" });
        if (input.password.length < 8) fail("validation", { field: "password" });
        if (!input.displayName.trim()) fail("validation", { field: "displayName" });
        if (input.role === "ADMIN") fail("not_allowed");
        if (db().users.some((u) => u.email.toLowerCase() === email && u.status !== "deleted")) fail("email_taken");
        const createdAt = now();
        const userId = newId("u");
        const isBrand = input.role === "BRAND";
        const profileId = newId(isBrand ? "b" : "c");
        const displayName = input.displayName.trim();
        const user: User = {
          id: userId,
          email,
          displayName,
          role: input.role,
          status: "active",
          reviewStatus: "pending",
          emailVerified: false,
          locale: input.locale ?? "ar",
          createdAt,
          passwordChangedAt: createdAt,
          pendingEmail: null,
          googleLinked: false,
          brandId: isBrand ? profileId : null,
          creatorId: isBrand ? null : profileId,
          notificationPrefs: { ...defaultPrefs },
        };
        db().users.push(user);
        if (isBrand) {
          db().brands.push({
            id: profileId,
            userId,
            name: displayName,
            contactName: displayName,
            logo: null,
            website: "",
            industryId: "",
            country: "IQ",
            cityId: "",
            description: "",
            createdAt,
          });
        } else {
          db().creators.push({
            id: profileId,
            userId,
            displayName,
            personName: displayName,
            photo: null,
            bio: "",
            nicheIds: [],
            country: "IQ",
            cityId: "",
            languageIds: [],
            publicHandle: `${displayName.toLowerCase().replace(/[^a-z0-9]+/g, "") || "creator"}${db().nextId}`,
            publicProfileEnabled: false,
            createdAt,
          });
        }
        // Without a chosen file the demo files a sample, so the admin always has something to review.
        {
          db().documents.push({
            id: newId("doc"),
            userId,
            kind: isBrand ? "TRADE_LICENCE" : "NATIONAL_ID",
            file: input.document ?? demoFile(isBrand ? "/demo/documents/sample-trade-licence.pdf" : "/demo/documents/sample-id.pdf"),
            decision: "pending",
            note: null,
            uploadedAt: createdAt,
            decidedAt: null,
            decidedByUserId: null,
          });
        }
        for (const admin of db().users.filter((u) => u.role === "ADMIN")) {
          notify(admin.id, "account_to_review", "account", { type: "admin_users" }, { actorName: displayName });
        }
        db().sessionUserId = userId;
        return user;
      },
      signOut() {
        db().sessionUserId = null;
      },
      currentUser: () => currentUser(),
      verifyEmail() {
        const user = me();
        user.emailVerified = true;
        return user;
      },
      resendVerification() {
        me();
      },
    },

    reference: {
      lists: () => referenceLists,
    },

    profiles: {
      getBrand(brandId) {
        return brandId ? brandOf(brandId) : brandOf(myBrandId());
      },
      updateBrand(input) {
        const brand = brandOf(myBrandId());
        if (!input.name.trim()) fail("validation", { field: "name" });
        if (input.description.length > 600) fail("validation", { field: "description" });
        Object.assign(brand, {
          name: input.name.trim(),
          logo: input.logo,
          website: input.website.trim(),
          industryId: input.industryId,
          country: input.country,
          cityId: input.cityId,
          description: input.description,
        });
        userOfBrand(brand.id).displayName = brand.name;
        return brand;
      },
      getCreator(creatorId) {
        const user = me();
        const creator = creatorId ? creatorOf(creatorId) : myCreator();
        const owner = userOfCreator(creator.id);
        // A suspended or deleted creator is hidden from everyone but admins.
        if (owner.status !== "active" && user.role !== "ADMIN") fail("not_found");
        return creatorProfileView(db(), creator, user.brandId);
      },
      updateCreator(input) {
        const creator = myCreator();
        if (!input.displayName.trim()) fail("validation", { field: "displayName" });
        if (input.nicheIds.length < 1 || input.nicheIds.length > 3) fail("validation", { field: "nicheIds" });
        Object.assign(creator, {
          displayName: input.displayName.trim(),
          photo: input.photo,
          bio: input.bio,
          nicheIds: input.nicheIds,
          country: input.country,
          cityId: input.cityId,
          languageIds: input.languageIds,
        });
        userOfCreator(creator.id).displayName = creator.displayName;
        return creatorProfileView(db(), creator, null);
      },
      getPublicCreator(handle) {
        const creator = db().creators.find((c) => c.publicHandle === handle.toLowerCase()) ?? fail("not_found");
        if (!creator.publicProfileEnabled || !isActiveUser(creator.userId)) fail("not_found");
        return creatorProfileView(db(), creator, currentUser()?.brandId ?? null);
      },
      setPublicProfile(enabled) {
        const creator = myCreator();
        creator.publicProfileEnabled = enabled;
        return creatorProfileView(db(), creator, null);
      },
      listRateCards() {
        const id = myCreatorId();
        return db().rateCards.filter((r) => r.creatorId === id);
      },
      addRateCard(input) {
        const id = myCreatorId();
        if (!isWholeAmount(input.price)) fail("validation", { field: "price" });
        if (db().rateCards.some((r) => r.creatorId === id && r.platform === input.platform && r.format === input.format)) {
          fail("validation", { field: "format" });
        }
        const rate = { id: newId("rate"), creatorId: id, platform: input.platform, format: input.format, price: input.price, quantity: input.quantity ?? 1 };
        db().rateCards.push(rate);
        return rate;
      },
      updateRateCard(rateCardId, input) {
        const rate = myRate(rateCardId);
        if (!isWholeAmount(input.price)) fail("validation", { field: "price" });
        if (db().rateCards.some((r) => r.id !== rate.id && r.creatorId === rate.creatorId && r.platform === input.platform && r.format === input.format)) {
          fail("validation", { field: "format" });
        }
        Object.assign(rate, { platform: input.platform, format: input.format, price: input.price, quantity: input.quantity ?? rate.quantity });
        return rate;
      },
      removeRateCard(rateCardId) {
        const rate = myRate(rateCardId);
        db().rateCards = db().rateCards.filter((r) => r.id !== rate.id);
      },
      myDocument() {
        const user = me();
        return db().documents.find((d) => d.userId === user.id) ?? null;
      },
      submitDocument(blob, name) {
        const user = me();
        if (user.role === "ADMIN") fail("not_allowed");
        const kind = user.role === "BRAND" ? ("TRADE_LICENCE" as const) : ("NATIONAL_ID" as const);
        const file = storeFile(blob, name);
        db().documents = db().documents.filter((d) => d.userId !== user.id);
        const document = { id: newId("doc"), userId: user.id, kind, file, decision: "pending" as const, note: null, uploadedAt: now(), decidedAt: null, decidedByUserId: null };
        db().documents.push(document);
        // An account already waiting for review is already on the admins' list: no second notice.
        const alreadyWaiting = user.reviewStatus === "pending";
        user.reviewStatus = "pending";
        if (!alreadyWaiting) {
          for (const admin of db().users.filter((u) => u.role === "ADMIN")) {
            notify(admin.id, "account_to_review", "account", { type: "admin_users" }, { actorName: shortNameOf(user) });
          }
        }
        return document;
      },
    },

    social: {
      platforms() {
        return ALL_PLATFORMS.map((platform) => ({ platform, simulated: false }));
      },
      list() {
        return accountsOf(db(), myCreatorId());
      },
      // The demo has no platform to come back from: `connect` answers with the account at once.
      completeConnect() {
        return fail("not_implemented");
      },
      sampleAccounts() {
        return [];
      },
      connect(platform, handle) {
        const creator = myCreator();
        if (db().accounts.some((a) => a.creatorId === creator.id && a.platform === platform)) fail("invalid_state");
        const clean = (handle ?? creator.publicHandle).replace(/^@/, "").trim() || creator.publicHandle;
        const connectedAt = now();
        const account = {
          id: newId("acct"),
          creatorId: creator.id,
          platform,
          handle: platform === "youtube" ? clean : `@${clean}`,
          status: "connected" as const,
          connectedAt,
          lastSyncedAt: connectedAt,
        };
        db().accounts.push(account);
        fakeSnapshot(account.id, platform, clean);
        return accountView(db(), account);
      },
      reconnect(accountId) {
        const account = myAccount(accountId);
        const latest = accountView(db(), account).latest;
        account.status = "connected";
        fakeSnapshot(account.id, account.platform, account.handle, latest ?? undefined);
        account.lastSyncedAt = now();
        return accountView(db(), account);
      },
      disconnect(accountId) {
        const account = myAccount(accountId);
        // PRD: disconnecting deletes the tokens and hides that platform's stats.
        db().accounts = db().accounts.filter((a) => a.id !== account.id);
        db().snapshots = db().snapshots.filter((s) => s.accountId !== account.id);
      },
    },

    campaigns: {
      listMine(state) {
        const brandId = myBrandId();
        const mine = db()
          .campaigns.filter((c) => c.brandId === brandId)
          .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
        const count = (s: Campaign["state"]) => mine.filter((c) => c.state === s).length;
        return {
          rows: mine.filter((c) => !state || c.state === state).map(campaignRow),
          countsByState: { all: mine.length, draft: count("draft"), open: count("open"), closed: count("closed"), completed: count("completed") },
        };
      },
      get(campaignId) {
        const user = me();
        const campaign = find(db().campaigns, campaignId);
        const owner = user.role === "ADMIN" || user.brandId === campaign.brandId;
        const creatorId = user.creatorId;
        const mine = creatorId ? (db().applications.find((a) => a.campaignId === campaign.id && a.creatorId === creatorId) ?? null) : null;
        // FR-03: drafts belong to their brand; anything not open is for the owner and creators already in it.
        if (!owner && campaign.state === "draft") fail("not_found");
        if (!owner && campaign.state !== "open" && !mine) fail("not_found");
        const creator = creatorId ? creatorOf(creatorId) : null;
        const accounts = creator ? accountsOf(db(), creator.id).filter((a) => a.status === "connected" && a.latest && campaign.platforms.includes(a.platform)) : [];
        const rates = creator
          ? db()
              .rateCards.filter((r) => r.creatorId === creator.id && campaign.platforms.includes(r.platform) && campaign.deliverableTypes.includes(r.format))
              .sort((a, b) => a.price - b.price)
          : [];
        return {
          campaign,
          brand: brandOf(campaign.brandId),
          counts: owner ? campaignCounts(db(), campaign.id) : null,
          myApplication: mine,
          eligible: ELIGIBLE,
          closesInDays: closesInDays(campaign),
          applyAs: creator
            ? {
                creator: creatorRef(db(), creator),
                stats: accounts.map((a) => ({ platform: a.platform, followers: a.latest!.followers, engagementRate: a.latest!.engagementRate })),
                suggestedRate: rates[0] ? { platform: rates[0].platform, format: rates[0].format, price: rates[0].price } : null,
                blockedBy: applyBlock(campaign, user),
              }
            : null,
        };
      },
      create(input) {
        const brandId = myBrandId();
        validateCampaign(input, false);
        const campaign: Campaign = {
          id: newId("camp"),
          brandId,
          ...campaignFields(input),
          state: "draft",
          createdAt: now(),
          publishedAt: null,
          closedAt: null,
        };
        db().campaigns.push(campaign);
        return campaign;
      },
      update(campaignId, input) {
        const campaign = myCampaign(campaignId);
        if (campaign.state !== "draft" && campaign.state !== "open") fail("invalid_state", { state: campaign.state });
        validateCampaign(input, false);
        if (campaign.state === "open") {
          checkOpenEdit(campaign, input);
          if (!input.brief.trim()) fail("validation", { field: "brief" });
          if (input.contentDueDate! < input.applicationDeadline!) fail("validation", { field: "contentDueDate" });
        }
        Object.assign(campaign, campaignFields(input));
        return campaign;
      },
      publish(campaignId) {
        const campaign = myCampaign(campaignId);
        gate(me());
        if (campaign.state !== "draft") fail("invalid_state", { state: campaign.state });
        validateCampaign(campaign, true);
        campaign.state = "open";
        campaign.publishedAt = now();
        return campaign;
      },
      close(campaignId) {
        const user = me();
        const campaign = find(db().campaigns, campaignId);
        // FR-09: the owner closes its own campaign; an admin can close any.
        if (user.role !== "ADMIN" && user.brandId !== campaign.brandId) fail("not_allowed");
        if (campaign.state !== "open") fail("invalid_state", { state: campaign.state });
        campaign.state = "closed";
        campaign.closedAt = now();
        settleCampaign(campaign.id);
        return campaign;
      },
      deleteDraft(campaignId) {
        const campaign = myCampaign(campaignId);
        if (campaign.state !== "draft") fail("invalid_state", { state: campaign.state });
        db().campaigns = db().campaigns.filter((c) => c.id !== campaign.id);
      },
      browse(query = {}) {
        const user = me();
        const text = query.text?.trim().toLowerCase();
        const band = (c: Campaign) => {
          const top = c.budgetMax ?? 0;
          return top <= 500_000 ? "up_to_500k" : top <= 1_000_000 ? "500k_to_1m" : "over_1m";
        };
        const rows = db()
          .campaigns.filter(isBrowsable)
          .filter((c) => !query.platform || c.platforms.includes(query.platform))
          .filter((c) => !query.nicheId || c.nicheIds.includes(query.nicheId))
          .filter((c) => !query.budget || band(c) === query.budget)
          .filter((c) => !query.country || c.targetCountry === query.country)
          .filter((c) => {
            if (!text) return true;
            const brand = brandOf(c.brandId);
            const haystack = [c.title, c.summary, brand.name, ...Object.values(c.i18n ?? {}).flatMap((t) => Object.values(t ?? {})), ...Object.values(brand.i18n ?? {}).map((t) => t?.name ?? "")];
            return haystack.some((value) => value.toLowerCase().includes(text));
          });
        const sort = query.sort ?? "closing_soon";
        rows.sort((a, b) =>
          sort === "newest"
            ? (b.publishedAt ?? "").localeCompare(a.publishedAt ?? "")
            : sort === "highest_budget"
              ? (b.budgetMax ?? 0) - (a.budgetMax ?? 0)
              : (a.applicationDeadline ?? "").localeCompare(b.applicationDeadline ?? ""),
        );
        return paginate(rows.map((c) => listing(c, user.creatorId)), query.page, query.pageSize ?? 6);
      },
    },

    applications: {
      apply(campaignId, input) {
        const user = meAs("CREATOR");
        const campaign = find(db().campaigns, campaignId);
        const blocked = applyBlock(campaign, user);
        if (blocked) fail(blocked);
        const pitch = input.pitch.trim();
        if (!pitch || pitch.length > 1000) fail("validation", { field: "pitch" });
        if (!isWholeAmount(input.proposedPrice)) fail("validation", { field: "proposedPrice" });
        // A withdrawn application, or a declined invitation, is sent again in the same row: one per campaign and creator.
        const withdrawn = db().applications.find((a) => a.campaignId === campaignId && a.creatorId === user.creatorId);
        const application: Application = Object.assign(withdrawn ?? { id: newId("app"), campaignId, creatorId: user.creatorId!, origin: "application" as const, dealId: null }, {
          state: "applied" as const,
          pitch,
          proposedPrice: input.proposedPrice,
          createdAt: now(),
          decidedAt: null,
          seenByBrand: false,
        });
        delete application.i18n;
        if (!withdrawn) db().applications.push(application);
        notify(userOfBrand(campaign.brandId).id, "application_received", "applications", { type: "applicants", id: campaign.id }, {
          actorName: nameOf(user),
          campaignId: campaign.id,
          campaignTitle: campaign.title,
        });
        return application;
      },
      withdraw(applicationId) {
        const { application } = myOwnApplication(applicationId);
        if (application.state !== "applied" && application.state !== "shortlisted") fail("invalid_state", { state: application.state });
        application.state = "withdrawn";
        application.decidedAt = now();
        return application;
      },
      listMine() {
        const creatorId = myCreatorId();
        const mine = db()
          .applications.filter((a) => a.creatorId === creatorId)
          .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
        const rows = mine.filter((a) => a.state !== "invited" && a.state !== "declined");
        const count = (state: Application["state"]) => rows.filter((a) => a.state === state).length;
        return {
          invitations: mine.filter((a) => a.state === "invited").map(applicationRow),
          rows: rows.map(applicationRow),
          counts: {
            all: rows.length,
            waiting: count("applied"),
            shortlisted: count("shortlisted"),
            accepted: count("accepted"),
            rejected: count("rejected"),
            withdrawn: count("withdrawn"),
          },
        };
      },
      listForCampaign(campaignId, query = {}) {
        const user = me();
        const campaign = find(db().campaigns, campaignId);
        if (user.role !== "ADMIN" && user.brandId !== campaign.brandId) fail("not_allowed");
        const tab = query.tab ?? "applicants";
        const states: Record<typeof tab, Application["state"][]> = {
          applicants: ["applied", "shortlisted", "accepted"],
          shortlist: ["shortlisted"],
          invited: ["invited"],
          rejected: ["rejected"],
        };
        const text = query.text?.trim().toLowerCase();
        const rows = db()
          .applications.filter((a) => a.campaignId === campaignId && states[tab].includes(a.state))
          .map((application) => ({ application, creator: creatorCard(db(), creatorOf(application.creatorId), campaign.brandId, query.platform) }))
          .filter((row) => !query.platform || row.creator.accounts.some((a) => a.platform === query.platform))
          .filter((row) => !text || row.creator.displayName.toLowerCase().includes(text));
        const sort = query.sort ?? "engagement";
        const key = (row: (typeof rows)[number]): number =>
          sort === "followers"
            ? -(row.creator.primary?.followers ?? 0)
            : sort === "price"
              ? (row.application.proposedPrice ?? Number.MAX_SAFE_INTEGER)
              : sort === "newest"
                ? -Date.parse(row.application.createdAt)
                : -(row.creator.primary?.engagementRate ?? 0);
        // FR-11, FR-16: verified creators always come before unverified ones.
        rows.sort((a, b) => Number(b.creator.verified) - Number(a.creator.verified) || key(a) - key(b) || a.application.id.localeCompare(b.application.id));
        const result = { ...paginate(rows, query.page, query.pageSize ?? 5), counts: campaignCounts(db(), campaignId) };
        // "New" lasts until the brand has looked at the list once.
        if (user.brandId === campaign.brandId) {
          const copy = structuredClone(result);
          for (const a of db().applications) if (a.campaignId === campaignId) a.seenByBrand = true;
          return copy;
        }
        return result;
      },
      shortlist(applicationId) {
        return decide(applicationId, ["applied"], "shortlisted", "application_shortlisted").application;
      },
      removeFromShortlist(applicationId) {
        return decide(applicationId, ["shortlisted"], "applied", null).application;
      },
      accept(applicationId) {
        const { application, campaign, user } = decide(applicationId, ["applied", "shortlisted"], "accepted", null);
        if (campaign.state !== "open" && campaign.state !== "closed") fail("invalid_state", { state: campaign.state });
        const deal = openDeal(application, campaign, application.proposedPrice ?? campaign.budgetMin ?? 0, user);
        notify(userOfCreator(application.creatorId).id, "application_accepted", "applications", { type: "deal", id: deal.id, tab: "terms" }, {
          actorName: shortNameOf(user),
          ...dealContext(deal),
        });
        return { application, dealId: deal.id };
      },
      reject(applicationId) {
        return decide(applicationId, ["applied", "shortlisted"], "rejected", "application_rejected").application;
      },
      invite(campaignId, creatorId) {
        const campaign = myCampaign(campaignId);
        const user = me();
        if (campaign.state !== "open") fail("invalid_state", { state: campaign.state });
        const creator = creatorOf(creatorId);
        if (!isActiveUser(creator.userId)) fail("not_found");
        if (db().applications.some((a) => a.campaignId === campaignId && a.creatorId === creatorId)) fail("already_applied");
        const application: Application = {
          id: newId("app"),
          campaignId,
          creatorId,
          state: "invited",
          origin: "invitation",
          pitch: "",
          proposedPrice: null,
          createdAt: now(),
          decidedAt: null,
          seenByBrand: true,
          dealId: null,
        };
        db().applications.push(application);
        notify(creator.userId, "invitation_received", "applications", { type: "applications" }, {
          actorName: shortNameOf(user),
          campaignId: campaign.id,
          campaignTitle: campaign.title,
        });
        return application;
      },
      acceptInvitation(applicationId, input = {}) {
        const { application, campaign, user } = myOwnApplication(applicationId);
        gate(user);
        if (application.state !== "invited") fail("invalid_state", { state: application.state });
        if (campaign.state !== "open" && campaign.state !== "closed") fail("invalid_state", { state: campaign.state });
        const price = input.proposedPrice ?? campaign.budgetMin ?? 0;
        if (!isWholeAmount(price)) fail("validation", { field: "proposedPrice" });
        application.state = "accepted";
        application.proposedPrice = price;
        application.decidedAt = now();
        const deal = openDeal(application, campaign, price, user);
        notify(userOfBrand(campaign.brandId).id, "invitation_accepted", "applications", { type: "deal", id: deal.id, tab: "terms" }, {
          actorName: nameOf(user),
          ...dealContext(deal),
        });
        return { application, dealId: deal.id };
      },
      declineInvitation(applicationId) {
        const { application, campaign, user } = myOwnApplication(applicationId);
        if (application.state !== "invited") fail("invalid_state", { state: application.state });
        application.state = "declined";
        application.decidedAt = now();
        notify(userOfBrand(campaign.brandId).id, "invitation_declined", "applications", { type: "applicants", id: campaign.id }, {
          actorName: nameOf(user),
          campaignId: campaign.id,
          campaignTitle: campaign.title,
        });
        return application;
      },
    },

    creators: {
      search(query = {}) {
        const user = me();
        if (user.role === "CREATOR") fail("not_allowed");
        const brandId = user.brandId;
        const text = query.text?.trim().toLowerCase();
        const cards = db()
          .creators.filter(searchable)
          .filter((c) => !query.nicheId || c.nicheIds.includes(query.nicheId))
          .filter((c) => !query.country || c.country === query.country)
          .filter((c) => !query.languageId || c.languageIds.includes(query.languageId))
          .filter((c) => !text || [c.displayName, c.personName, c.bio].some((value) => value.toLowerCase().includes(text)))
          .map((c) => creatorCard(db(), c, brandId, query.platform))
          .filter((card) => !query.savedOnly || card.saved)
          .filter((card) => !query.platform || card.primary !== null)
          .filter((card) => query.followersMin === undefined || (card.primary?.followers ?? 0) >= query.followersMin)
          .filter((card) => query.followersMax === undefined || (card.primary !== null && card.primary.followers <= query.followersMax))
          .filter((card) => query.engagementMin === undefined || (card.primary?.engagementRate ?? 0) >= query.engagementMin)
          .filter((card) => query.priceMax === undefined || (card.startingRate !== null && card.startingRate.price <= query.priceMax));
        const sort = query.sort ?? "engagement";
        const key = (card: (typeof cards)[number]): number =>
          sort === "followers" ? -(card.primary?.followers ?? 0) : sort === "newest" ? -Date.parse(card.joinedAt) : -(card.primary?.engagementRate ?? 0);
        // FR-16: unverified creators rank below verified ones whatever the sort.
        cards.sort((a, b) => Number(b.verified) - Number(a.verified) || key(a) - key(b) || a.id.localeCompare(b.id));
        return paginate(cards, query.page, query.pageSize ?? 12);
      },
      save(creatorId) {
        const brandId = myBrandId();
        creatorOf(creatorId);
        if (!db().saved.some((s) => s.brandId === brandId && s.creatorId === creatorId)) db().saved.push({ brandId, creatorId, at: now() });
      },
      unsave(creatorId) {
        const brandId = myBrandId();
        db().saved = db().saved.filter((s) => !(s.brandId === brandId && s.creatorId === creatorId));
      },
      listSaved() {
        const brandId = myBrandId();
        return db()
          .saved.filter((s) => s.brandId === brandId)
          .sort((a, b) => b.at.localeCompare(a.at))
          .map((s) => creatorOf(s.creatorId))
          .filter((c) => isActiveUser(c.userId))
          .map((c) => creatorCard(db(), c, brandId));
      },
    },

    deals: {
      list(tab = "all") {
        const user = me();
        const mine = db()
          .deals.filter((d) => user.role === "ADMIN" || partyOf(d, user) !== null)
          .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
        const inTab = (deal: Deal, t: DealTab) =>
          t === "all" || (t === "cancelled_or_disputed" ? deal.state === "cancelled" || deal.state === "disputed" : deal.state === t);
        const tabs: DealTab[] = ["all", "negotiating", "active", "in_review", "completed", "cancelled_or_disputed"];
        return {
          rows: mine.filter((d) => inTab(d, tab)).map((d) => dealSummary(db(), d, partyOf(d, user) ?? "brand", partyOf(d, user) ? user.id : undefined)),
          counts: Object.fromEntries(tabs.map((t) => [t, mine.filter((d) => inTab(d, t)).length])) as Record<DealTab, number>,
        };
      },
      get(dealId) {
        const { deal, user } = readDeal(dealId);
        return dealDetail(deal, user);
      },
      listTermsVersions(dealId) {
        const { deal } = readDeal(dealId);
        return termsOf(db(), deal.id);
      },
      editTerms(dealId, input) {
        const { deal, user, party } = actOnDeal(dealId);
        // Locked terms never change; a change after signing would need a new version both accept.
        if (deal.state !== "negotiating") fail("invalid_state", { state: deal.state });
        validateTerms(input);
        const previous = currentTerms(db(), deal);
        const changes = diffTerms(termsInputOf(previous), input);
        const createdAt = now();
        const terms: ContractTerms = {
          id: `${deal.id}-v${previous.version + 1}`,
          dealId: deal.id,
          version: previous.version + 1,
          deliverables: input.deliverables.map((d) => ({ ...d, title: d.title.trim() })),
          price: input.price,
          revisions: input.revisions,
          usageRights: input.usageRights,
          payments: input.payments.map((p) => ({ ...p })),
          editedBy: party,
          editedByUserId: user.id,
          createdAt,
          // FR-18: the editor stands behind their own version; the other side must accept again.
          acceptedByBrandAt: party === "brand" ? createdAt : null,
          acceptedByCreatorAt: party === "creator" ? createdAt : null,
          lockedAt: null,
          changes,
        };
        db().terms.push(terms);
        deal.currentVersion = terms.version;
        deal.totalPrice = terms.price;
        audit(deal, "terms", terms.id, `v${previous.version}`, `v${terms.version}`, user);
        systemLine(deal, "terms_edited", { version: terms.version, actor: nameOf(user) }, user);
        notify(otherSide(deal, party).id, "terms_changed", "terms", { type: "deal", id: deal.id, tab: "terms" }, {
          actorName: shortNameOf(user),
          ...dealContext(deal),
          detail: String(terms.version),
        });
        return terms;
      },
      acceptTerms(dealId, version) {
        const { deal, user, party } = actOnDeal(dealId);
        if (deal.state !== "negotiating") fail("invalid_state", { state: deal.state });
        if (version !== deal.currentVersion) fail("stale_version", { current: deal.currentVersion });
        const terms = currentTerms(db(), deal);
        const acceptedAt = now();
        if (party === "brand") terms.acceptedByBrandAt ??= acceptedAt;
        else terms.acceptedByCreatorAt ??= acceptedAt;
        systemLine(deal, "terms_accepted", { version, actor: nameOf(user) }, user);
        const other = otherSide(deal, party);
        if (terms.acceptedByBrandAt && terms.acceptedByCreatorAt) {
          // FR-19: lock the version, start the deal, create its deliverables and payments.
          terms.lockedAt = acceptedAt;
          deal.lockedVersion = terms.version;
          deal.startedAt = acceptedAt;
          setDealState(deal, "active", user);
          terms.deliverables.forEach((d, i) =>
            db().deliverables.push({
              id: `${deal.id}-d${i + 1}`,
              dealId: deal.id,
              ...d,
              state: "todo",
              postUrl: null,
              screenshot: null,
              submittedAt: null,
              approvedAt: null,
              changeNote: null,
              metrics: null,
            }),
          );
          terms.payments.forEach((p, i) =>
            db().payments.push({
              id: `${deal.id}-p${i + 1}`,
              dealId: deal.id,
              sequence: i + 1,
              amount: p.amount,
              currency: "IQD",
              dueDate: p.dueDate,
              state: "pending",
              trigger: p.trigger,
              reference: null,
              receipt: null,
              markedPaidAt: null,
              confirmedAt: null,
              notReceivedNote: null,
            }),
          );
          systemLine(deal, "terms_locked", { version }, null);
          notify(other.id, "terms_locked", "terms", { type: "deal", id: deal.id, tab: "work" }, {
            actorName: shortNameOf(user),
            ...dealContext(deal),
            detail: String(version),
          });
        } else {
          notify(other.id, "terms_accepted", "terms", { type: "deal", id: deal.id, tab: "terms" }, {
            actorName: shortNameOf(user),
            ...dealContext(deal),
            detail: String(version),
          });
        }
        return dealDetail(deal, user);
      },
      cancel(dealId) {
        const { deal, user, party } = actOnDeal(dealId);
        if (deal.state !== "negotiating") fail("invalid_state", { state: deal.state });
        setDealState(deal, "cancelled", user);
        deal.cancelledAt = now();
        systemLine(deal, "deal_cancelled", { actor: nameOf(user) }, user);
        notify(otherSide(deal, party).id, "deal_cancelled", "terms", { type: "deal", id: deal.id, tab: "terms" }, { actorName: shortNameOf(user), ...dealContext(deal) });
        settleCampaign(deal.campaignId);
        return dealDetail(deal, user);
      },
      raiseDispute(dealId, reason) {
        const { deal, user, party } = actOnDeal(dealId);
        if (!DISPUTABLE.includes(deal.state)) fail("invalid_state", { state: deal.state });
        if (reason.trim().length < 20 || reason.trim().length > 1000) fail("validation", { field: "reason" });
        deal.dispute = {
          raisedBy: party,
          raisedByUserId: user.id,
          reason: reason.trim(),
          raisedAt: now(),
          previousState: deal.state,
          settledAt: null,
          outcome: null,
          adminNote: null,
        };
        setDealState(deal, "disputed", user);
        systemLine(deal, "dispute_raised", { actor: nameOf(user) }, user);
        // FR-24: the admin is told, and so is the other side.
        for (const admin of db().users.filter((u) => u.role === "ADMIN")) {
          notify(admin.id, "dispute_raised", "account", { type: "admin_deal", id: deal.id }, { actorName: shortNameOf(user), ...dealContext(deal) });
        }
        notify(otherSide(deal, party).id, "dispute_raised", "terms", { type: "deal", id: deal.id, tab: "terms" }, { actorName: shortNameOf(user), ...dealContext(deal) });
        return dealDetail(deal, user);
      },
      withdrawDispute(dealId) {
        const { deal, user, party } = actOnDeal(dealId);
        const dispute = deal.dispute;
        if (deal.state !== "disputed" || !dispute) return fail("invalid_state", { state: deal.state });
        if (dispute.raisedByUserId !== user.id) fail("not_allowed");
        dispute.settledAt = now();
        dispute.outcome = "withdrawn";
        setDealState(deal, dispute.previousState, user);
        systemLine(deal, "dispute_withdrawn", { actor: nameOf(user) }, user);
        for (const admin of db().users.filter((u) => u.role === "ADMIN")) {
          notify(admin.id, "dispute_withdrawn", "account", { type: "admin_deal", id: deal.id }, { actorName: shortNameOf(user), ...dealContext(deal) });
        }
        notify(otherSide(deal, party).id, "dispute_withdrawn", "terms", { type: "deal", id: deal.id, tab: "terms" }, { actorName: shortNameOf(user), ...dealContext(deal) });
        return dealDetail(deal, user);
      },
    },

    deliverables: {
      submit(deliverableId, input) {
        const deliverable = find(db().deliverables, deliverableId);
        const { deal, user, party } = actOnDeal(deliverable.dealId);
        if (party !== "creator") fail("not_allowed");
        if (deal.state !== "active" && deal.state !== "in_review") fail("invalid_state", { state: deal.state });
        // A submission the brand has not decided on can be replaced; an approval is final.
        if (deliverable.state === "approved") fail("invalid_state", { state: deliverable.state });
        if (!/^https?:\/\/\S+\.\S+/.test(input.postUrl.trim())) fail("validation", { field: "postUrl" });
        audit(deal, "deliverable", deliverable.id, deliverable.state, "submitted", user);
        deliverable.state = "submitted";
        deliverable.postUrl = input.postUrl.trim();
        deliverable.screenshot = input.screenshot ?? null;
        deliverable.submittedAt = now();
        // Stats come through the creator's connected account; a fresh post starts near their average.
        const account = accountsOf(db(), deal.creatorId).find((a) => a.platform === deliverable.platform && a.status === "connected");
        if (account?.latest) {
          const views = Math.round((account.latest.avgViews * 0.3) / 100) * 100;
          const shares = deliverable.type !== "story";
          deliverable.metrics = {
            views,
            likes: shares ? Math.round(account.latest.avgLikes * 0.3) : null,
            comments: shares ? Math.round(account.latest.avgComments * 0.3) : null,
            viewsByDay: viewsByDay(views),
            readAt: deliverable.submittedAt,
          };
        }
        systemLine(deal, "deliverable_submitted", { actor: nameOf(user), title: deliverable.title }, user);
        settleDeal(deal, user);
        notify(userOfBrand(deal.brandId).id, "deliverable_submitted", "deliverables", { type: "deal", id: deal.id, tab: "work" }, {
          actorName: nameOf(user),
          ...dealContext(deal),
          detail: deliverable.title,
        });
        return deliverable;
      },
      approve(deliverableId) {
        const deliverable = find(db().deliverables, deliverableId);
        const { deal, user, party } = actOnDeal(deliverable.dealId);
        if (party !== "brand") fail("not_allowed");
        if (deal.state !== "active" && deal.state !== "in_review") fail("invalid_state", { state: deal.state });
        if (deliverable.state !== "submitted") fail("invalid_state", { state: deliverable.state });
        audit(deal, "deliverable", deliverable.id, "submitted", "approved", user);
        deliverable.state = "approved";
        deliverable.approvedAt = now();
        systemLine(deal, "deliverable_approved", { actor: nameOf(user), title: deliverable.title }, user);
        notify(userOfCreator(deal.creatorId).id, "deliverable_approved", "deliverables", { type: "deal", id: deal.id, tab: "work" }, {
          actorName: shortNameOf(user),
          ...dealContext(deal),
          detail: deliverable.title,
        });
        settleDeal(deal, user);
        return deliverable;
      },
      requestChanges(deliverableId, note) {
        const deliverable = find(db().deliverables, deliverableId);
        const { deal, user, party } = actOnDeal(deliverable.dealId);
        if (party !== "brand") fail("not_allowed");
        if (deal.state !== "active" && deal.state !== "in_review") fail("invalid_state", { state: deal.state });
        if (deliverable.state !== "submitted") fail("invalid_state", { state: deliverable.state });
        if (!note.trim()) fail("note_required");
        const allowed = currentTerms(db(), deal).revisions;
        // FR-21: change requests beyond the agreed revision count are blocked.
        if (deal.revisionsUsed >= allowed) fail("revisions_exhausted", { revisions: allowed });
        deal.revisionsUsed++;
        audit(deal, "deliverable", deliverable.id, "submitted", "changes_requested", user);
        deliverable.state = "changes_requested";
        deliverable.changeNote = note.trim();
        systemLine(deal, "changes_requested", { actor: nameOf(user), title: deliverable.title }, user);
        notify(userOfCreator(deal.creatorId).id, "changes_requested", "deliverables", { type: "deal", id: deal.id, tab: "work" }, {
          actorName: shortNameOf(user),
          ...dealContext(deal),
          detail: deliverable.title,
        });
        settleDeal(deal, user);
        return deliverable;
      },
    },

    payments: {
      list(state) {
        const user = me();
        const dealIds = new Set(db().deals.filter((d) => user.role === "ADMIN" || partyOf(d, user) !== null).map((d) => d.id));
        const counted = countedPayments(db(), dealIds);
        const order = { overdue: 0, marked_paid: 1, pending: 2, confirmed: 3 };
        const rows = counted
          .map((p) => paymentRow(db(), p, (deal) => partyOf(deal, user)))
          .filter((row) => !state || row.payment.state === state)
          .sort((a, b) => {
            const byState = order[a.payment.state] - order[b.payment.state];
            if (byState) return byState;
            // Open payments soonest first; confirmed ones newest first.
            return a.payment.state === "confirmed" ? b.payment.dueDate.localeCompare(a.payment.dueDate) : a.payment.dueDate.localeCompare(b.payment.dueDate);
          });
        return { rows, totals: paymentTotals(counted) };
      },
      markPaid(paymentId, input = {}) {
        const payment = find(db().payments, paymentId);
        const { deal, user, party } = actOnDeal(payment.dealId);
        // FR-26: only the brand marks a payment paid.
        if (party !== "brand") fail("not_allowed");
        if (deal.state !== "active" && deal.state !== "in_review") fail("invalid_state", { state: deal.state });
        if (payment.state !== "pending") fail("invalid_state", { state: payment.state });
        audit(deal, "payment", payment.id, paymentView(payment).state, "marked_paid", user);
        payment.state = "marked_paid";
        payment.markedPaidAt = now();
        payment.reference = input.reference?.trim() || null;
        payment.receipt = input.receipt ?? null;
        payment.notReceivedNote = null;
        systemLine(deal, "payment_marked_paid", { actor: nameOf(user), amount: payment.amount, sequence: payment.sequence }, user);
        notify(userOfCreator(deal.creatorId).id, "payment_marked_paid", "payments", { type: "deal", id: deal.id, tab: "work" }, {
          actorName: shortNameOf(user),
          ...dealContext(deal),
          amount: payment.amount,
        });
        return dealPayment(payment, deal, party);
      },
      unmark(paymentId) {
        const payment = find(db().payments, paymentId);
        const { deal, user, party } = actOnDeal(payment.dealId);
        if (party !== "brand") fail("not_allowed");
        if (deal.state !== "active" && deal.state !== "in_review") fail("invalid_state", { state: deal.state });
        if (payment.state !== "marked_paid") fail("invalid_state", { state: paymentView(payment).state });
        audit(deal, "payment", payment.id, "marked_paid", "pending", user);
        Object.assign(payment, { state: "pending", reference: null, receipt: null, markedPaidAt: null });
        systemLine(deal, "payment_unmarked", { actor: nameOf(user), amount: payment.amount, sequence: payment.sequence }, user);
        return dealPayment(payment, deal, party);
      },
      reportNotReceived(paymentId, note) {
        const payment = find(db().payments, paymentId);
        const { deal, user, party } = actOnDeal(payment.dealId);
        if (party !== "creator") fail("not_allowed");
        if (deal.state !== "active" && deal.state !== "in_review") fail("invalid_state", { state: deal.state });
        if (payment.state !== "marked_paid") fail("invalid_state", { state: paymentView(payment).state });
        const text = note.trim();
        if (!text || text.length > 500) fail("validation", { field: "note" });
        audit(deal, "payment", payment.id, "marked_paid", "pending", user);
        Object.assign(payment, { state: "pending", reference: null, receipt: null, markedPaidAt: null, notReceivedNote: text });
        systemLine(deal, "payment_not_received", { actor: nameOf(user), amount: payment.amount, sequence: payment.sequence }, user);
        return dealPayment(payment, deal, party);
      },
      exportCsv(state) {
        const { rows } = impl.payments.list(state);
        return { name: `wasla-payments-${DEMO_TODAY}.csv`, blob: new Blob([paymentsCsv(rows)], { type: "text/csv;charset=utf-8" }) };
      },
      confirm(paymentId) {
        const payment = find(db().payments, paymentId);
        const { deal, user, party } = actOnDeal(payment.dealId);
        // FR-26: only the creator confirms it.
        if (party !== "creator") fail("not_allowed");
        if (deal.state !== "active" && deal.state !== "in_review") fail("invalid_state", { state: deal.state });
        if (payment.state !== "marked_paid") fail("invalid_state", { state: paymentView(payment).state });
        audit(deal, "payment", payment.id, "marked_paid", "confirmed", user);
        payment.state = "confirmed";
        payment.confirmedAt = now();
        systemLine(deal, "payment_confirmed", { actor: nameOf(user), amount: payment.amount, sequence: payment.sequence }, user);
        notify(userOfBrand(deal.brandId).id, "payment_confirmed", "payments", { type: "deal", id: deal.id, tab: "work" }, {
          actorName: nameOf(user),
          ...dealContext(deal),
          amount: payment.amount,
        });
        settleDeal(deal, user);
        return dealPayment(payment, deal, party);
      },
    },

    messages: {
      list(dealId, query = {}) {
        const { deal, user, party } = readDeal(dealId);
        // FR-03: an admin reads a thread only while its deal is disputed.
        if (!party && deal.state !== "disputed") fail("deal_not_found");
        const all = db()
          .messages.filter((m) => m.dealId === deal.id)
          .sort((a, b) => a.createdAt.localeCompare(b.createdAt) || a.id.localeCompare(b.id));
        const limit = Math.min(Math.max(query.limit ?? 50, 1), 100);
        const end = query.before ? all.findIndex((m) => m.id === query.before) : all.length;
        if (end < 0) fail("validation", { field: "before" });
        if (party && all.length > 0) {
          const read = db().messageReads.find((r) => r.dealId === deal.id && r.userId === user.id);
          const at = all[all.length - 1].createdAt;
          if (read) read.at = at > read.at ? at : read.at;
          else db().messageReads.push({ dealId: deal.id, userId: user.id, at });
        }
        return { messages: all.slice(Math.max(end - limit, 0), end), hasMore: end > limit };
      },
      unreadTotal() {
        const user = me();
        return db()
          .deals.filter((deal) => partyOf(deal, user) !== null)
          .reduce((total, deal) => total + unreadMessages(db(), deal.id, user.id), 0);
      },
      send(dealId, input) {
        const { deal, user, party } = actOnDeal(dealId);
        if (!THREAD_OPEN.includes(deal.state)) fail("invalid_state", { state: deal.state });
        const attachments = input.attachments ?? [];
        if (!input.body.trim() && attachments.length === 0) fail("validation", { field: "body" });
        if (input.body.trim().length > 2000) fail("validation", { field: "body" });
        if (attachments.length > 5) fail("validation", { field: "attachmentFileIds" });
        if (attachments.some((file) => !ATTACHMENT_TYPES.includes(file.contentType))) fail("file_type_not_allowed");
        // FR-23: attachments up to 10 MB each.
        if (attachments.some((file) => file.size > MAX_FILE_BYTES)) fail("file_too_large", { maxBytes: MAX_FILE_BYTES });
        const message = {
          id: newId("msg"),
          dealId: deal.id,
          kind: "user" as const,
          authorUserId: user.id,
          authorParty: party,
          authorName: nameOf(user),
          body: input.body.trim(),
          attachments,
          createdAt: now(),
          system: null,
        };
        db().messages.push(message);
        notify(otherSide(deal, party).id, "message_received", "messages", { type: "deal", id: deal.id, tab: "messages" }, {
          actorName: shortNameOf(user),
          ...dealContext(deal),
          detail: message.body.slice(0, 80),
        });
        return message;
      },
    },

    notifications: {
      list(query = {}) {
        const user = me();
        const mine = db()
          .notifications.filter((n) => n.userId === user.id)
          .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
        const page = paginate(mine, query.page, query.pageSize ?? 20);
        const withText = (n: Notification): Notification => {
          const campaign = n.campaignId ? db().campaigns.find((c) => c.id === n.campaignId) : undefined;
          return {
            ...n,
            actor: n.actorName ? translatedName(db(), n.actorName) : null,
            campaign: campaign ? translated(campaign, "title") : n.campaignTitle ? { text: n.campaignTitle } : null,
          };
        };
        return { ...page, items: page.items.map(withText) };
      },
      unreadCount() {
        const user = me();
        return db().notifications.filter((n) => n.userId === user.id && !n.readAt).length;
      },
      markRead(notificationId) {
        const user = me();
        const notification = find(db().notifications, notificationId);
        if (notification.userId !== user.id) fail("not_allowed");
        notification.readAt ??= now();
      },
      markAllRead() {
        const user = me();
        const readAt = now();
        for (const n of db().notifications) if (n.userId === user.id) n.readAt ??= readAt;
      },
    },

    settings: {
      setLanguage(locale) {
        const user = me();
        user.locale = locale;
        return user;
      },
      getNotificationPrefs: () => me().notificationPrefs,
      setNotificationPrefs(prefs) {
        const user = me();
        user.notificationPrefs = { ...prefs };
        return user.notificationPrefs;
      },
      changeEmail({ email, password }) {
        const user = me();
        const wanted = email.trim().toLowerCase();
        if (!password) fail("wrong_credentials");
        if (!/^\S+@\S+\.\S+$/.test(wanted) || wanted === user.email.toLowerCase()) fail("validation", { field: "email" });
        if (db().users.some((u) => u.id !== user.id && u.email.toLowerCase() === wanted && u.status !== "deleted")) fail("email_taken");
        user.pendingEmail = wanted;
        return user;
      },
      // The demo sends no email: any token confirms the signed-in user's pending address.
      confirmEmailChange() {
        const user = me();
        const wanted = user.pendingEmail;
        if (!wanted) return fail("invalid_token");
        if (db().users.some((u) => u.id !== user.id && u.email.toLowerCase() === wanted && u.status !== "deleted")) fail("email_taken");
        user.email = wanted;
        user.emailVerified = true;
        user.pendingEmail = null;
        return user;
      },
      changePassword(input) {
        const user = me();
        if (!input.current) fail("wrong_credentials");
        if (input.next.length < 8) fail("validation", { field: "next" });
        user.passwordChangedAt = now();
      },
      exportMyData() {
        const user = me();
        const dealIds = new Set(db().deals.filter((d) => partyOf(d, user) !== null).map((d) => d.id));
        const data = {
          exportedAt: now(),
          user,
          brand: user.brandId ? brandOf(user.brandId) : null,
          creator: user.creatorId ? creatorProfileView(db(), creatorOf(user.creatorId), null) : null,
          document: db().documents.find((d) => d.userId === user.id) ?? null,
          campaigns: db().campaigns.filter((c) => c.brandId === user.brandId),
          applications: db().applications.filter((a) => a.creatorId === user.creatorId),
          deals: db().deals.filter((d) => dealIds.has(d.id)),
          terms: db().terms.filter((t) => dealIds.has(t.dealId)),
          deliverables: db().deliverables.filter((d) => dealIds.has(d.dealId)),
          payments: db().payments.filter((p) => dealIds.has(p.dealId)).map(paymentView),
          messages: db().messages.filter((m) => dealIds.has(m.dealId)),
          notifications: db().notifications.filter((n) => n.userId === user.id),
        };
        const blob = new Blob([JSON.stringify(data, null, 2)], { type: "application/json" });
        return storeFile(blob, "wasla-my-data.json");
      },
      deletePreview() {
        const user = me();
        const mine = db().campaigns.filter((c) => c.brandId !== null && c.brandId === user.brandId);
        const campaignIds = new Set(mine.map((c) => c.id));
        const own = db().applications.filter((a) => a.creatorId !== null && a.creatorId === user.creatorId);
        const undecided = (state: string) => state === "applied" || state === "shortlisted";
        return {
          activeDeals: db().deals.filter((d) => partyOf(d, user) !== null && OPEN_DEAL_STATES.includes(d.state)).length,
          openCampaigns: mine.filter((c) => c.state === "open").length,
          draftCampaigns: mine.filter((c) => c.state === "draft").length,
          applicantsToReject: db().applications.filter((a) => campaignIds.has(a.campaignId) && undecided(a.state)).length,
          invitationsToWithdraw: db().applications.filter((a) => campaignIds.has(a.campaignId) && a.state === "invited").length,
          applicationsToWithdraw: own.filter((a) => undecided(a.state)).length,
          invitationsToDecline: own.filter((a) => a.state === "invited").length,
        };
      },
      deleteAccount(password) {
        const user = me();
        if (user.role === "ADMIN") fail("not_allowed");
        if (!password) fail("wrong_credentials");
        // Deals still in progress must be completed or cancelled first.
        const open = db().deals.filter((d) => partyOf(d, user) !== null && OPEN_DEAL_STATES.includes(d.state));
        if (open.length) fail("active_deals", { count: open.length });
        user.status = "deleted";
        user.email = `deleted-${user.id}@wasla.invalid`;
        user.pendingEmail = null;
        user.displayName = "Deleted account";
        // SRS: profile, tokens and snapshots go; deal records stay, anonymised, for the other side.
        if (user.brandId) {
          Object.assign(brandOf(user.brandId), { name: "Deleted brand", contactName: "Deleted", logo: null, website: "", description: "", i18n: undefined });
          const closing = new Set(db().campaigns.filter((c) => c.brandId === user.brandId).map((c) => c.id));
          for (const a of db().applications) {
            if (!closing.has(a.campaignId)) continue;
            if (a.state === "applied" || a.state === "shortlisted") a.state = "rejected";
            else if (a.state === "invited") a.state = "declined";
          }
          for (const c of db().campaigns) {
            if (c.brandId !== user.brandId || c.state !== "open") continue;
            c.state = "closed";
            c.closedAt = now();
          }
          db().campaigns = db().campaigns.filter((c) => !(c.brandId === user.brandId && c.state === "draft"));
          db().saved = db().saved.filter((s) => s.brandId !== user.brandId);
        }
        if (user.creatorId) {
          const creatorId = user.creatorId;
          Object.assign(creatorOf(creatorId), { displayName: "Deleted creator", personName: "Deleted", photo: null, bio: "", publicProfileEnabled: false, i18n: undefined });
          const accountIds = new Set(db().accounts.filter((a) => a.creatorId === creatorId).map((a) => a.id));
          db().accounts = db().accounts.filter((a) => a.creatorId !== creatorId);
          db().snapshots = db().snapshots.filter((s) => !accountIds.has(s.accountId));
          db().rateCards = db().rateCards.filter((r) => r.creatorId !== creatorId);
          db().saved = db().saved.filter((s) => s.creatorId !== creatorId);
          for (const a of db().applications) {
            if (a.creatorId !== creatorId) continue;
            if (a.state === "applied" || a.state === "shortlisted") a.state = "withdrawn";
            else if (a.state === "invited") a.state = "declined";
          }
        }
        db().documents = db().documents.filter((d) => d.userId !== user.id);
        db().notifications = db().notifications.filter((n) => n.userId !== user.id);
        db().sessionUserId = null;
      },
    },

    files: {
      upload: (file, name) => storeFile(file, name),
    },

    dashboards: {
      brand() {
        const user = meAs("BRAND");
        const brand = brandOf(user.brandId!);
        const campaigns = db()
          .campaigns.filter((c) => c.brandId === brand.id)
          .sort((a, b) => (b.publishedAt ?? b.createdAt).localeCompare(a.publishedAt ?? a.createdAt));
        const deals = db().deals.filter((d) => d.brandId === brand.id);
        const totals = paymentTotals(countedPayments(db(), new Set(deals.map((d) => d.id))));
        const attention: AttentionItem[] = [];
        const live = deals.filter((d) => d.state === "active" || d.state === "in_review");
        for (const deal of live) {
          const creator = creatorOf(deal.creatorId);
          const base = { actorName: creator.displayName, actor: translated(creator, "displayName"), actorImage: creator.photo, ...dealAttention(deal) };
          for (const d of db().deliverables.filter((x) => x.dealId === deal.id && x.state === "submitted")) {
            attention.push({
              ...blankAttention(`review-${d.id}`, "review_deliverable"),
              ...base,
              deliverableId: d.id,
              deliverableTitle: d.title,
              dueDate: d.dueDate,
              revisionsLeft: Math.max(currentTerms(db(), deal).revisions - deal.revisionsUsed, 0),
            });
          }
        }
        for (const deal of live) {
          const creator = creatorOf(deal.creatorId);
          for (const p of db().payments.filter((x) => x.dealId === deal.id && paymentView(x).state === "overdue")) {
            attention.push({
              ...blankAttention(`overdue-${p.id}`, "payment_overdue"),
              actorName: creator.displayName,
              actor: translated(creator, "displayName"),
              actorImage: creator.photo,
              ...dealAttention(deal),
              paymentId: p.id,
              amount: p.amount,
              dueDate: p.dueDate,
              days: daysBetween(p.dueDate, DEMO_TODAY),
            });
          }
        }
        for (const deal of deals.filter((d) => d.state === "negotiating")) {
          const terms = currentTerms(db(), deal);
          if (terms.editedBy !== "creator" || terms.acceptedByBrandAt) continue;
          const creator = creatorOf(deal.creatorId);
          attention.push({ ...blankAttention(`terms-${terms.id}`, "terms_changed"), actorName: creator.displayName, actor: translated(creator, "displayName"), actorImage: creator.photo, ...dealAttention(deal), changes: terms.changes });
        }
        for (const campaign of campaigns.filter((c) => c.state === "open")) {
          const counts = campaignCounts(db(), campaign.id);
          if (!counts.newApplicants) continue;
          attention.push({
            ...blankAttention(`applicants-${campaign.id}`, "new_applicants"),
            campaignId: campaign.id,
            campaignTitle: campaign.title,
            campaign: translated(campaign, "title"),
            count: counts.newApplicants,
            verifiedCount: counts.newVerifiedApplicants,
            dueDate: campaign.applicationDeadline,
            days: closesInDays(campaign),
          });
        }
        const open = campaigns.filter((c) => c.state === "open");
        return {
          brand,
          stats: {
            openCampaigns: open.length,
            campaignsClosingThisWeek: open.filter((c) => {
              const days = closesInDays(c);
              return days !== null && days >= 0 && days <= 8;
            }).length,
            newApplicants: campaigns.reduce((sum, c) => sum + campaignCounts(db(), c.id).newApplicants, 0),
            activeDeals: live.length,
            dealsWaitingForReview: deals.filter((d) => d.state === "in_review").length,
            owed: totals.owed,
            overdue: totals.overdue,
          },
          attention,
          campaigns: campaigns.filter((c) => c.state !== "draft").slice(0, 3).map(campaignRow),
        };
      },
      creator() {
        const user = meAs("CREATOR");
        const creator = creatorOf(user.creatorId!);
        const profile = creatorProfileView(db(), creator, null);
        const applications = db().applications.filter((a) => a.creatorId === creator.id);
        const invitations = applications.filter((a) => a.state === "invited").sort((a, b) => b.createdAt.localeCompare(a.createdAt));
        const deals = db().deals.filter((d) => d.creatorId === creator.id);
        const live = deals.filter((d) => d.state === "active" || d.state === "in_review");
        const totals = paymentTotals(countedPayments(db(), new Set(deals.map((d) => d.id))));
        const attention: AttentionItem[] = [];
        let dueThisWeek = 0;
        for (const deal of live) {
          const brand = brandOf(deal.brandId);
          const base = { actorName: brand.name, actor: translated(brand, "name"), actorImage: brand.logo, ...dealAttention(deal) };
          for (const p of db().payments.filter((x) => x.dealId === deal.id && x.state === "marked_paid")) {
            attention.push({ ...blankAttention(`confirm-${p.id}`, "confirm_payment"), ...base, paymentId: p.id, amount: p.amount, dueDate: p.dueDate });
          }
        }
        for (const deal of live) {
          const brand = brandOf(deal.brandId);
          const base = { actorName: brand.name, actor: translated(brand, "name"), actorImage: brand.logo, ...dealAttention(deal) };
          for (const d of db().deliverables.filter((x) => x.dealId === deal.id && (x.state === "todo" || x.state === "changes_requested"))) {
            const days = daysBetween(DEMO_TODAY, d.dueDate);
            if (days <= 7) dueThisWeek++;
            attention.push({
              ...blankAttention(`due-${d.id}`, d.state === "todo" ? "deliverable_due" : "changes_requested"),
              ...base,
              deliverableId: d.id,
              deliverableTitle: d.title,
              dueDate: d.dueDate,
              days,
            });
          }
        }
        for (const invitation of invitations) {
          const campaign = find(db().campaigns, invitation.campaignId);
          const brand = brandOf(campaign.brandId);
          attention.push({
            ...blankAttention(`invite-${invitation.id}`, "invitation"),
            actorName: brand.name,
            actor: translated(brand, "name"),
            actorImage: brand.logo,
            campaignId: campaign.id,
            campaignTitle: campaign.title,
            campaign: translated(campaign, "title"),
            applicationId: invitation.id,
            budgetMin: campaign.budgetMin,
            budgetMax: campaign.budgetMax,
            dueDate: campaign.applicationDeadline,
            days: closesInDays(campaign),
          });
        }
        const invitationBrand = invitations[0] ? brandOf(find(db().campaigns, invitations[0].campaignId).brandId) : null;
        const mineIds = new Set(applications.filter((a) => a.state !== "invited").map((a) => a.campaignId));
        const suggested = db()
          .campaigns.filter(isBrowsable)
          .filter((c) => !mineIds.has(c.id) && c.nicheIds.some((n) => creator.nicheIds.includes(n)))
          .sort((a, b) => (a.applicationDeadline ?? "").localeCompare(b.applicationDeadline ?? ""))
          .slice(0, 3)
          .map((c) => listing(c, creator.id));
        return {
          profile,
          staleAccounts: profile.accounts.filter((a) => a.status === "connected" && a.stale),
          stats: {
            applicationsWaiting: applications.filter((a) => a.state === "applied" || a.state === "shortlisted").length,
            shortlisted: applications.filter((a) => a.state === "shortlisted").length,
            invitations: invitations.length,
            invitationFrom: invitationBrand?.name ?? null,
            invitationFromBrand: invitationBrand ? translated(invitationBrand, "name") : null,
            activeDeals: live.length,
            deliverablesDueThisWeek: dueThisWeek,
            owedToYou: totals.outstanding,
            markedPaidToConfirm: totals.markedPaid,
          },
          attention,
          suggestedCampaigns: suggested,
        };
      },
    },

    admin: {
      overview() {
        meAs("ADMIN");
        const people = db().users.filter((u) => u.role !== "ADMIN" && u.status !== "deleted");
        const disputed = db()
          .deals.filter((d) => d.state === "disputed")
          .sort((a, b) => (a.dispute?.raisedAt ?? "").localeCompare(b.dispute?.raisedAt ?? ""));
        const states: DealState[] = ["negotiating", "active", "in_review", "completed", "cancelled", "disputed"];
        return {
          users: { total: people.length, brands: people.filter((u) => u.role === "BRAND").length, creators: people.filter((u) => u.role === "CREATOR").length },
          campaigns: { open: db().campaigns.filter((c) => c.state === "open").length, drafts: db().campaigns.filter((c) => c.state === "draft").length },
          signedContracts: db().deals.filter((d) => d.lockedVersion !== null).length,
          pilotGate: 20,
          disputes: { open: disputed.length, oldestDays: disputed[0]?.dispute ? daysBetween(dayOf(disputed[0].dispute.raisedAt), DEMO_TODAY) : 0 },
          dealsByState: Object.fromEntries(states.map((s) => [s, db().deals.filter((d) => d.state === s).length])) as Record<DealState, number>,
          disputesWaiting: disputed.map((d) => dealSummary(db(), d, "brand")),
          accountsToReview: db()
            .users.filter(needsReview)
            .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
            .map(adminUserRow),
        };
      },
      listUsers(query = {}) {
        meAs("ADMIN");
        const text = query.text?.trim().toLowerCase();
        const rows = db()
          .users.filter((u) => u.status !== "deleted")
          .filter((u) => !query.role || u.role === query.role)
          .filter((u) =>
            !query.status
              ? true
              : query.status === "needs_review"
                ? needsReview(u)
                : query.status === "suspended"
                  ? u.status === "suspended"
                  : u.status === "active" && !needsReview(u),
          )
          .map(adminUserRow)
          .filter((row) => !text || row.name.toLowerCase().includes(text) || row.user.email.toLowerCase().includes(text))
          .sort((a, b) => Number(needsReview(b.user)) - Number(needsReview(a.user)) || b.user.createdAt.localeCompare(a.user.createdAt));
        return paginate(rows, query.page, query.pageSize ?? 6);
      },
      getUser(userId) {
        meAs("ADMIN");
        const user = find(db().users, userId);
        if (user.status === "deleted") fail("not_found");
        return adminUserRow(user);
      },
      getDocument(userId) {
        meAs("ADMIN");
        return db().documents.find((d) => d.userId === userId) ?? null;
      },
      approveDocument(userId) {
        const admin = meAs("ADMIN");
        const document = documentOf(userId);
        document.decision = "approved";
        document.note = null;
        document.decidedAt = now();
        document.decidedByUserId = admin.id;
        find(db().users, document.userId).reviewStatus = "approved";
        notify(document.userId, "account_approved", "account", { type: "profile" });
        return adminUserRow(find(db().users, userId));
      },
      rejectDocument(userId, note) {
        const admin = meAs("ADMIN");
        const document = documentOf(userId);
        if (!note.trim()) fail("note_required");
        document.decision = "rejected";
        document.note = note.trim();
        document.decidedAt = now();
        document.decidedByUserId = admin.id;
        find(db().users, document.userId).reviewStatus = "rejected";
        notify(document.userId, "account_rejected", "account", { type: "profile" }, { detail: document.note });
        return adminUserRow(find(db().users, userId));
      },
      suspendUser(userId) {
        meAs("ADMIN");
        const user = find(db().users, userId);
        if (user.role === "ADMIN") fail("not_allowed");
        if (user.status !== "active") fail("invalid_state", { state: user.status });
        user.status = "suspended";
        return adminUserRow(user);
      },
      liftSuspension(userId) {
        meAs("ADMIN");
        const user = find(db().users, userId);
        if (user.status !== "suspended") fail("invalid_state", { state: user.status });
        user.status = "active";
        return adminUserRow(user);
      },
      listDeals(query = {}) {
        meAs("ADMIN");
        return db()
          .deals.filter((d) => (!query.disputesOnly || d.state === "disputed") && (!query.state || d.state === query.state))
          .filter((d) => {
            const text = query.text?.trim().toLowerCase();
            if (!text) return true;
            const names = [campaignOf(d).title, find(db().brands, d.brandId).name, creatorOf(d.creatorId).displayName];
            return names.some((name) => name.toLowerCase().includes(text));
          })
          .sort(
            (a, b) =>
              Number(b.state === "disputed") - Number(a.state === "disputed") ||
              (a.dispute?.raisedAt ?? "").localeCompare(b.dispute?.raisedAt ?? "") ||
              b.createdAt.localeCompare(a.createdAt),
          )
          .map(
            (d): AdminDealRow => ({
              ...dealSummary(db(), d, "brand"),
              disputeRaisedDaysAgo: d.state === "disputed" && d.dispute ? daysBetween(dayOf(d.dispute.raisedAt), DEMO_TODAY) : null,
            }),
          );
      },
      getDeal(dealId) {
        const admin = meAs("ADMIN");
        return dealDetail(find(db().deals, dealId), admin);
      },
      settleDispute(dealId, input) {
        const admin = meAs("ADMIN");
        const deal = find(db().deals, dealId);
        if (deal.state !== "disputed" || !deal.dispute) fail("invalid_state", { state: deal.state });
        if (!input.note.trim()) fail("note_required");
        if (input.note.trim().length > 1000) fail("note_too_long");
        const dispute = deal.dispute!;
        dispute.settledAt = now();
        dispute.outcome = input.outcome;
        dispute.adminNote = input.note.trim();
        if (input.outcome === "return_to_active") {
          setDealState(deal, dispute.previousState, admin);
          settleDeal(deal, admin);
        } else {
          // Each payment not yet confirmed is closed as it stands.
          for (const payment of db().payments.filter((p) => p.dealId === deal.id && p.state !== "confirmed")) {
            audit(deal, "payment", payment.id, payment.state, payment.state, admin);
            payment.closedByAdminAt = dispute.settledAt;
          }
          setDealState(deal, input.outcome === "cancel" ? "cancelled" : "completed", admin);
          if (input.outcome === "cancel") deal.cancelledAt = dispute.settledAt;
          else deal.completedAt = dispute.settledAt;
        }
        systemLine(deal, "dispute_settled", { outcome: input.outcome, note: dispute.adminNote! }, admin);
        for (const user of [userOfBrand(deal.brandId), userOfCreator(deal.creatorId)]) {
          notify(user.id, "dispute_settled", "terms", { type: "deal", id: deal.id, tab: "terms" }, { ...dealContext(deal), detail: input.outcome });
        }
        settleCampaign(deal.campaignId);
        return dealDetail(deal, admin);
      },
      closeCampaign(campaignId, note) {
        meAs("ADMIN");
        const campaign = find(db().campaigns, campaignId);
        if (!note.trim()) fail("note_required");
        if (note.trim().length > 1000) fail("note_too_long");
        if (campaign.state !== "open") fail("invalid_state", { state: campaign.state });
        campaign.state = "closed";
        campaign.closedAt = now();
        campaign.closingNote = note.trim();
        notify(userOfBrand(campaign.brandId).id, "campaign_closed_by_admin", "applications", { type: "campaign", id: campaign.id }, {
          campaignId: campaign.id,
          campaignTitle: campaign.title,
          detail: campaign.closingNote,
        });
        settleCampaign(campaign.id);
        return campaign;
      },
      history(subject, id) {
        meAs("ADMIN");
        // The demo keeps a trail for deals only.
        if (subject !== "deal") return [];
        const roleOf = (userId: string | null) => {
          const role = db().users.find((u) => u.id === userId)?.role;
          return role ? (role.toLowerCase() as "admin" | "brand" | "creator") : null;
        };
        return db()
          .audit.filter((entry) => entry.dealId === id)
          .sort((a, b) => a.at.localeCompare(b.at))
          .map((entry) => ({
            id: entry.id,
            entityType: entry.entity === "terms" ? "contract_terms" : entry.entity,
            entityId: entry.entityId,
            action: entry.entity === "deal" && entry.to === "disputed" ? "dispute_raised" : "changed",
            from: entry.from,
            to: entry.to,
            actorId: entry.byUserId,
            actorName: entry.byUserId ? entry.byName : null,
            actorRole: roleOf(entry.byUserId),
            at: entry.at,
          }));
      },
    },

    reports: {
      brand: (filter) => brandReport(db(), myBrandId(), filter),
      campaign(campaignId) {
        const user = me();
        const campaign = find(db().campaigns, campaignId);
        if (user.role !== "ADMIN" && user.brandId !== campaign.brandId) fail("not_allowed");
        return campaignReport(db(), campaignId);
      },
      creator: (filter) => creatorReport(db(), myCreatorId(), filter),
      admin(filter) {
        meAs("ADMIN");
        return adminReport(db(), filter);
      },
    },
  };

  // ---------------------------------------------------------------- async wrapper

  const wait = () => (latencyMs > 0 ? new Promise<void>((resolve) => setTimeout(resolve, latencyMs)) : Promise.resolve());
  const source: Record<string, Record<string, unknown>> = {};
  for (const [group, methods] of Object.entries(impl)) {
    source[group] = {};
    for (const [name, method] of Object.entries(methods as Record<string, (...args: unknown[]) => unknown>)) {
      source[group][name] = async (...args: unknown[]) => {
        await wait();
        const result = method(...args);
        store.save();
        // A copy, so a page can never change the store by changing what it was given.
        return result === undefined ? undefined : structuredClone(result);
      };
    }
  }
  return source as unknown as DataSource;
}

let shared: DataSource | null = null;

/** The demo source the app uses, on the shared store. */
export function getDemoSource(): DataSource {
  if (!shared) shared = createDemoSource();
  return shared;
}
