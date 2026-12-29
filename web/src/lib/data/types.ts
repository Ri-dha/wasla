/**
 * Types for everything the pages read from the data layer. In demo mode they are filled from
 * `demo/seed`; later the same shapes come from the API.
 *
 * Conventions: money is whole Iraqi dinars (number), dates are ISO strings (a full timestamp, or
 * `YYYY-MM-DD` for a calendar day such as a due date), states are string-literal unions.
 */

import type { Locale } from "@/i18n/config";

export type { Locale };

// ---------------------------------------------------------------- shared bits

export type Role = "BRAND" | "CREATOR" | "ADMIN";
export type UserStatus = "active" | "suspended" | "deleted";
export type ReviewStatus = "pending" | "approved" | "rejected";
export type Platform = "instagram" | "tiktok" | "youtube";
export type DeliverableType = "post" | "reel" | "story" | "video";
/** Which side of a deal someone is on. */
export type Party = "brand" | "creator";

/** Text the owner wrote, in other languages. The base field is always present; these are extras. */
export type Translations<F extends string> = Partial<Record<Locale, Partial<Record<F, string>>>>;

/**
 * A name or title as its owner wrote it, with the translations the owner gave:
 * `textOf(item.campaign, "text", locale)`.
 */
export interface TranslatedText {
  text: string;
  i18n?: Translations<"text">;
}

export interface FileRef {
  id: string;
  name: string;
  contentType: string;
  /** Bytes. */
  size: number;
  url: string;
}

/** What an upload is for; the API files it under this. */
export type FilePurpose = "ACCOUNT_DOCUMENT" | "AVATAR" | "LOGO" | "DELIVERABLE_SCREENSHOT" | "PAYMENT_RECEIPT" | "MESSAGE_ATTACHMENT";

export interface ReferenceItem {
  id: string;
  label: Record<Locale, string>;
}

export interface ReferenceLists {
  niches: ReferenceItem[];
  industries: ReferenceItem[];
  /** Iraqi cities. */
  cities: ReferenceItem[];
  languages: ReferenceItem[];
  countries: ReferenceItem[];
}

export interface Page<T> {
  items: T[];
  total: number;
  page: number;
  pageSize: number;
  pageCount: number;
}

export interface PageRequest {
  /** 1-based. */
  page?: number;
  pageSize?: number;
}

// ---------------------------------------------------------------- accounts

export type NotificationTopic = "applications" | "terms" | "deliverables" | "payments" | "messages";
/** Which notices also go to the user's email. In-app notices are always on. */
export type NotificationPrefs = Record<NotificationTopic, boolean>;

export interface User {
  id: string;
  email: string;
  displayName: string;
  role: Role;
  status: UserStatus;
  /** The admin's check of the sign-up document. Admins are always approved. */
  reviewStatus: ReviewStatus;
  emailVerified: boolean;
  locale: Locale;
  createdAt: string;
  passwordChangedAt: string;
  /** A new address that waits for its emailed link to be used; the old one works until then. */
  pendingEmail: string | null;
  googleLinked: boolean;
  /** Set for BRAND users. */
  brandId: string | null;
  /** Set for CREATOR users. */
  creatorId: string | null;
  notificationPrefs: NotificationPrefs;
}

/** What deleting the account closes on the way, and the deals in progress that refuse it. */
export interface DeletePreview {
  activeDeals: number;
  openCampaigns: number;
  draftCampaigns: number;
  applicantsToReject: number;
  /** Invitations the brand sent that are still unanswered. */
  invitationsToWithdraw: number;
  applicationsToWithdraw: number;
  invitationsToDecline: number;
}

export type PersonaKind = "brand" | "creator" | "admin" | "creator_in_review" | "creator_unverified";

/** A ready-made account for one-click sign-in in the demo. */
export interface DemoPersona {
  id: string;
  userId: string;
  kind: PersonaKind;
  email: string;
  displayName: string;
  /** The person behind the account, e.g. "Sara" for Noor Skincare. */
  personName: string;
  role: Role;
  image: FileRef | null;
}

export type DocumentKind = "TRADE_LICENCE" | "NATIONAL_ID";
export type DocumentDecision = "pending" | "approved" | "rejected";

/** The document attached at sign-up: a trade licence for a brand, an ID for a creator. */
export interface AccountDocument {
  id: string;
  userId: string;
  kind: DocumentKind;
  file: FileRef;
  decision: DocumentDecision;
  /** The admin's note, required when rejecting. */
  note: string | null;
  uploadedAt: string;
  decidedAt: string | null;
  decidedByUserId: string | null;
}

// ---------------------------------------------------------------- profiles

export interface BrandProfile {
  id: string;
  userId: string;
  name: string;
  /** First name of the person who runs the account, used in greetings and messages. */
  contactName: string;
  logo: FileRef | null;
  website: string;
  industryId: string;
  country: string;
  cityId: string;
  description: string;
  i18n?: Translations<"name" | "description">;
  createdAt: string;
}

export interface BrandProfileInput {
  name: string;
  logo: FileRef | null;
  website: string;
  industryId: string;
  country: string;
  cityId: string;
  description: string;
}

/** The little a list row needs to show a brand. */
export interface BrandRef {
  id: string;
  userId: string;
  name: string;
  logo: FileRef | null;
  cityId: string;
  industryId: string;
  website: string;
  i18n?: Translations<"name" | "description">;
}

export interface CreatorProfile {
  id: string;
  userId: string;
  displayName: string;
  /** The creator's own name, e.g. "Ali Kareem" behind "Ali Eats". */
  personName: string;
  photo: FileRef | null;
  bio: string;
  /** 1 to 3 niche ids. */
  nicheIds: string[];
  country: string;
  cityId: string;
  languageIds: string[];
  /** wasla.iq/c/<publicHandle> */
  publicHandle: string;
  publicProfileEnabled: boolean;
  i18n?: Translations<"displayName" | "personName" | "bio">;
  createdAt: string;
}

export interface CreatorProfileInput {
  displayName: string;
  photo: FileRef | null;
  bio: string;
  nicheIds: string[];
  country: string;
  cityId: string;
  languageIds: string[];
}

export interface CreatorRef {
  id: string;
  userId: string;
  displayName: string;
  photo: FileRef | null;
  cityId: string;
  nicheIds: string[];
  verified: boolean;
  i18n?: Translations<"displayName" | "personName" | "bio">;
}

export interface RateCard {
  id: string;
  creatorId: string;
  platform: Platform;
  format: DeliverableType;
  /** Starting price in whole IQD. */
  price: number;
  /** How many pieces the price covers, e.g. 3 for "Story (set of 3)". */
  quantity: number;
}

export interface RateCardInput {
  platform: Platform;
  format: DeliverableType;
  price: number;
  quantity?: number;
}

export type SocialAccountStatus = "connected" | "disconnected";

export interface SocialAccount {
  id: string;
  creatorId: string;
  platform: Platform;
  handle: string;
  status: SocialAccountStatus;
  connectedAt: string;
  /** When stats were last read; null if never. */
  lastSyncedAt: string | null;
}

export interface AudienceSlice {
  /** A country name or an age band such as "18-24". */
  label: string;
  percent: number;
}

export interface StatsSnapshot {
  id: string;
  accountId: string;
  followers: number;
  avgViews: number;
  avgLikes: number;
  avgComments: number;
  /** Percent, one decimal: (likes + comments) per post on the last 12 posts, over followers. */
  engagementRate: number;
  /** Null when the platform does not share it (TikTok). Labels are ISO country codes plus "other". */
  audienceByCountry: AudienceSlice[] | null;
  /** Null when the platform does not share it (TikTok). Labels: "18-24", "25-34", "35-44", "45+". */
  audienceByAge: AudienceSlice[] | null;
  takenAt: string;
}

export interface FollowerPoint {
  /** `YYYY-MM` */
  month: string;
  followers: number;
}

/** A platform a creator can connect right now. `simulated`: served by the development-only sample platform. */
export interface ConnectablePlatform {
  platform: Platform;
  simulated: boolean;
}

/** Where to send the browser so the creator signs in at the platform; it comes back to `routes.socialCallback`. */
export interface SocialSignIn {
  authorizeUrl: string;
}

/** A sample account of the development-only platform sign-in page. */
export interface SamplePlatformAccount {
  /** What the page sends back in the code. */
  key: string;
  handle: string;
  followers: number;
  behaviour: "ok" | "token_refused" | "temporary_failure";
}

/** One connected account with its latest numbers, ready for a profile page. */
export interface SocialAccountView extends SocialAccount {
  latest: StatsSnapshot | null;
  /** One point per month, oldest first, for the followers chart. */
  history: FollowerPoint[];
  /** Whole days since the last sync, by the demo clock; null if never synced. */
  ageDays: number | null;
  /** Older than 7 days: show the warning and ask the creator to reconnect. */
  stale: boolean;
}

export interface ProfileCompleteness {
  percent: number;
  missing: ("photo" | "bio" | "niches" | "languages" | "account" | "rate_card" | "rate_for_every_account")[];
  /** Connected or connectable platforms that have no rate yet. */
  platformsWithoutRate: Platform[];
}

export interface CreatorProfileView {
  profile: CreatorProfile;
  accounts: SocialAccountView[];
  rateCards: RateCard[];
  /** FR-07: at least one connected account synced in the last 7 days. */
  verified: boolean;
  completeness: ProfileCompleteness;
  /** Filled when a brand is looking. */
  viewer: {
    saved: boolean;
    /** Open campaigns of the viewing brand where this creator is invited or still in the running. */
    invitedCampaignIds: string[];
    /** Open campaigns that cannot invite this creator: an invitation or application exists, in any state. */
    unavailableCampaignIds: string[];
  } | null;
}

/** A creator as a search result or an applicant row. */
export interface CreatorCard {
  id: string;
  displayName: string;
  /** For the link to the public page; null when the creator has switched it off. */
  publicHandle: string | null;
  photo: FileRef | null;
  nicheIds: string[];
  cityId: string;
  country: string;
  languageIds: string[];
  verified: boolean;
  /** Connected accounts only; empty means "no connected account". */
  accounts: {
    platform: Platform;
    handle: string;
    followers: number;
    engagementRate: number;
    avgViews: number;
    lastSyncedAt: string | null;
    ageDays: number | null;
    stale: boolean;
  }[];
  /** The account with the most followers (within the platform filter if one was given). */
  primary: CreatorCard["accounts"][number] | null;
  /** Lowest rate on the primary platform, else the lowest of all. */
  startingRate: { platform: Platform; format: DeliverableType; price: number } | null;
  saved: boolean;
  /** Open campaigns of the viewing brand this creator is already invited to or has applied to. */
  invitedCampaignIds: string[];
  joinedAt: string;
  i18n?: Translations<"displayName" | "personName" | "bio">;
}

export type CreatorSort = "followers" | "engagement" | "newest";

export interface CreatorSearchQuery extends PageRequest {
  text?: string;
  platform?: Platform;
  followersMin?: number;
  followersMax?: number;
  /** Percent. */
  engagementMin?: number;
  nicheId?: string;
  country?: string;
  languageId?: string;
  /** Starting rate at or under this, in IQD. */
  priceMax?: number;
  sort?: CreatorSort;
  savedOnly?: boolean;
}

// ---------------------------------------------------------------- campaigns

export type CampaignState = "draft" | "open" | "closed" | "completed";

export interface Campaign {
  id: string;
  brandId: string;
  title: string;
  /** One line for cards. */
  summary: string;
  brief: string;
  /** "What you'd deliver" lines, as the brand wrote them. */
  requirements: string[];
  platforms: Platform[];
  deliverableTypes: DeliverableType[];
  /** Per creator, whole IQD. Null in a draft that has not set it. */
  budgetMin: number | null;
  budgetMax: number | null;
  nicheIds: string[];
  targetCountry: string;
  /** 0 means no minimum. */
  followerMin: number;
  /** `YYYY-MM-DD`; null in a draft that has not set it. */
  applicationDeadline: string | null;
  contentDueDate: string | null;
  state: CampaignState;
  createdAt: string;
  publishedAt: string | null;
  closedAt: string | null;
  /** What the admin who closed the campaign wrote to its brand; absent when the brand or the deadline closed it. */
  closingNote?: string | null;
  i18n?: Translations<"title" | "summary" | "brief">;
}

export interface CampaignInput {
  title: string;
  summary?: string;
  brief: string;
  requirements?: string[];
  platforms: Platform[];
  deliverableTypes: DeliverableType[];
  budgetMin: number | null;
  budgetMax: number | null;
  nicheIds: string[];
  targetCountry: string;
  followerMin: number;
  applicationDeadline: string | null;
  contentDueDate: string | null;
}

export interface CampaignCounts {
  /** Applications still in play: applied, shortlisted or accepted. Rejected and invited are counted apart. */
  applicants: number;
  /** Applications the brand has not opened yet. */
  newApplicants: number;
  newVerifiedApplicants: number;
  shortlisted: number;
  /** Invitations still waiting for a reply. */
  invited: number;
  rejected: number;
  deals: number;
  dealsInProgress: number;
}

export interface BrandCampaignRow {
  campaign: Campaign;
  counts: CampaignCounts;
}

export interface BrandCampaignList {
  rows: BrandCampaignRow[];
  countsByState: Record<CampaignState, number> & { all: number };
}

export type BudgetBand = "up_to_500k" | "500k_to_1m" | "over_1m";
export type CampaignSort = "closing_soon" | "newest" | "highest_budget";

export interface CampaignBrowseQuery extends PageRequest {
  text?: string;
  platform?: Platform;
  nicheId?: string;
  budget?: BudgetBand;
  country?: string;
  sort?: CampaignSort;
}

/** An open campaign as a creator sees it in the browse list. */
export interface CampaignListing {
  campaign: Campaign;
  brand: BrandRef;
  /** The viewing creator's application or invitation, if any. */
  myApplication: { id: string; state: ApplicationState; dealId: string | null } | null;
  /** False when the creator is under the follower minimum. */
  eligible: boolean;
  /** Whole days until the application deadline, by the demo clock. */
  closesInDays: number | null;
}

export interface CampaignDetail {
  campaign: Campaign;
  brand: BrandProfile;
  /** Filled for the owning brand and for admins. */
  counts: CampaignCounts | null;
  /** Everything below is filled for a viewing creator. */
  myApplication: Application | null;
  eligible: boolean;
  closesInDays: number | null;
  applyAs: {
    creator: CreatorRef;
    /** Stats the brand will see, one per campaign platform the creator has connected. */
    stats: { platform: Platform; followers: number; engagementRate: number }[];
    /** The creator's lowest matching rate, to hint a price. */
    suggestedRate: { platform: Platform; format: DeliverableType; price: number } | null;
    /** Why applying is blocked right now, as a DataError code; null if it is allowed. */
    blockedBy: DataErrorCode | null;
  } | null;
}

// ---------------------------------------------------------------- applications

export type ApplicationState =
  | "invited"
  | "applied"
  | "shortlisted"
  | "accepted"
  | "rejected"
  | "declined"
  | "withdrawn";

export interface Application {
  id: string;
  campaignId: string;
  creatorId: string;
  state: ApplicationState;
  /** How it started: the creator applied, or the brand invited. */
  origin: "application" | "invitation";
  /** Up to 1,000 characters. Empty for an invitation. */
  pitch: string;
  /** Whole IQD. Null for an invitation that has not been answered. */
  proposedPrice: number | null;
  createdAt: string;
  decidedAt: string | null;
  /** False until the brand opens the applicants list. */
  seenByBrand: boolean;
  dealId: string | null;
  i18n?: Translations<"pitch">;
}

export interface MyApplicationRow {
  application: Application;
  campaign: Pick<
    Campaign,
    "id" | "title" | "platforms" | "deliverableTypes" | "budgetMin" | "budgetMax" | "applicationDeadline" | "state" | "i18n"
  >;
  brand: BrandRef;
  dealState: DealState | null;
}

/** Tabs on the creator's applications page. "waiting" is state `applied`. */
export interface MyApplications {
  invitations: MyApplicationRow[];
  rows: MyApplicationRow[];
  counts: { all: number; waiting: number; shortlisted: number; accepted: number; rejected: number; withdrawn: number };
}

export type ApplicantTab = "applicants" | "shortlist" | "invited" | "rejected";
export type ApplicantSort = "engagement" | "followers" | "price" | "newest";

export interface ApplicantQuery extends PageRequest {
  tab?: ApplicantTab;
  text?: string;
  platform?: Platform;
  sort?: ApplicantSort;
}

export interface ApplicantRow {
  application: Application;
  creator: CreatorCard;
  /** The creator's account stopped being active after they applied: there is no profile to show and they cannot be accepted. */
  unavailable?: boolean;
}

export interface ApplicantList extends Page<ApplicantRow> {
  counts: CampaignCounts;
}

// ---------------------------------------------------------------- deals

export type DealState = "negotiating" | "active" | "in_review" | "completed" | "cancelled" | "disputed";
export type UsageRights = "organic_repost_3m" | "paid_ads_3m" | "creator_only";
/** When a payment falls due: when work starts, after the last approval, or simply on its date. */
export type PaymentTrigger = "on_start" | "after_approval" | "on_date";

export interface TermsDeliverable {
  title: string;
  type: DeliverableType;
  platform: Platform;
  dueDate: string;
}

export interface TermsPayment {
  trigger: PaymentTrigger;
  amount: number;
  dueDate: string;
}

export interface TermsChange {
  field: "price" | "revisions" | "usageRights" | "deliverables" | "deliverableDueDate" | "payments";
  from: string | number | null;
  to: string | number | null;
  /** For `deliverableDueDate`: which deliverable. */
  subject?: string;
}

export interface ContractTerms {
  id: string;
  dealId: string;
  version: number;
  deliverables: TermsDeliverable[];
  /** Total price, whole IQD. */
  price: number;
  /** How many times the brand may ask for changes, across the deal. */
  revisions: number;
  usageRights: UsageRights;
  payments: TermsPayment[];
  /** "system" is version 1, created from the application. */
  editedBy: Party | "system";
  editedByUserId: string | null;
  createdAt: string;
  acceptedByBrandAt: string | null;
  acceptedByCreatorAt: string | null;
  /** Set when both sides accepted; a locked version never changes. */
  lockedAt: string | null;
  /** What differs from the version before; empty for version 1. */
  changes: TermsChange[];
}

export interface TermsInput {
  deliverables: TermsDeliverable[];
  price: number;
  revisions: number;
  usageRights: UsageRights;
  payments: TermsPayment[];
}

/** What an admin may decide on a dispute. */
export type DisputeOutcome = "return_to_active" | "complete" | "cancel";

/** The open dispute of a deal, or the last one it had. A deal can be disputed again after it went back to work. */
export interface DealDispute {
  raisedBy: Party;
  raisedByUserId: string;
  reason: string;
  raisedAt: string;
  /** The state the deal was in, so the admin can return it there. */
  previousState: DealState;
  /** When the admin settled it, or the side that raised it took it back; null while it is open. */
  settledAt: string | null;
  /** The admin's decision, or `withdrawn` when the side that raised it took it back. */
  outcome: DisputeOutcome | "withdrawn" | null;
  adminNote: string | null;
}

export interface Deal {
  id: string;
  campaignId: string;
  brandId: string;
  creatorId: string;
  applicationId: string;
  state: DealState;
  /** The newest terms version, draft or locked. */
  currentVersion: number;
  /** The version both sides accepted; null while negotiating. */
  lockedVersion: number | null;
  /** Price of the current terms, whole IQD. */
  totalPrice: number;
  /** Change requests the brand has used so far. */
  revisionsUsed: number;
  createdAt: string;
  /** When both sides accepted. */
  startedAt: string | null;
  completedAt: string | null;
  cancelledAt: string | null;
  dispute: DealDispute | null;
}

export type DeliverableState = "todo" | "submitted" | "changes_requested" | "approved";

/** Numbers read from the platform for one sponsored post. */
export interface PostMetrics {
  views: number;
  /** Null when the platform does not share it (Instagram stories). */
  likes: number | null;
  comments: number | null;
  /** Views on each of the first 7 days after posting. */
  viewsByDay: number[];
  readAt: string;
}

export interface Deliverable {
  id: string;
  dealId: string;
  title: string;
  type: DeliverableType;
  platform: Platform;
  dueDate: string;
  state: DeliverableState;
  postUrl: string | null;
  screenshot: FileRef | null;
  submittedAt: string | null;
  approvedAt: string | null;
  /** The brand's note on the last change request. */
  changeNote: string | null;
  /** Null until the post is read, or when the creator's account is not connected. */
  metrics: PostMetrics | null;
}

/** A deliverable on its deal's page, with what is worked out for the viewer. */
export interface DealDeliverable extends Deliverable {
  /**
   * Whole days past the due date in Baghdad, 0 when on time: counted to today while the creator
   * still has to submit, and to the day it was submitted after that. Never stored.
   */
  daysLate: number;
  /** What the viewer may do right now. `requestChanges` is false once the revisions are used up. */
  can: { submit: boolean; approve: boolean; requestChanges: boolean };
}

export type PaymentState = "pending" | "marked_paid" | "confirmed" | "overdue";

export interface Payment {
  id: string;
  dealId: string;
  /** 1-based position among the deal's payments. */
  sequence: number;
  /** Whole IQD. */
  amount: number;
  currency: "IQD";
  dueDate: string;
  /** `overdue` is worked out from the due date and the clock; it is never stored. */
  state: PaymentState;
  trigger: PaymentTrigger;
  reference: string | null;
  receipt: FileRef | null;
  markedPaidAt: string | null;
  confirmedAt: string | null;
  /** What the creator wrote when reporting the last marking as not received; cleared when it is marked paid again. */
  notReceivedNote: string | null;
  /** See `DealPayment.closedByAdminAt`. */
  closedByAdminAt?: string | null;
}

/** A payment as its viewer sees it, with what is worked out for them. */
export interface DealPayment extends Payment {
  /** The day (in Baghdad) the system confirms a marked payment if the creator does nothing; null unless marked paid on a running deal. After a dispute the days count again from the return to work. */
  autoConfirmsOn: string | null;
  /**
   * Set when an admin settled the deal's dispute as completed or cancelled before this payment was
   * confirmed: it keeps its state, is never overdue, takes no further action and counts in no total.
   */
  closedByAdminAt: string | null;
  /** What the viewer may do right now; all false for an admin. */
  can: { markPaid: boolean; unmark: boolean; confirm: boolean; reportNotReceived: boolean };
}

/** A file the data layer hands the page to save. */
export interface FileDownload {
  name: string;
  blob: Blob;
}

export interface PaymentTotals {
  /** Everything in the deal(s): agreed price. */
  agreed: number;
  /** Not yet marked paid: pending plus overdue. */
  owed: number;
  owedCount: number;
  markedPaid: number;
  markedPaidCount: number;
  confirmed: number;
  confirmedCount: number;
  /** The part of `owed` that is past its due date. */
  overdue: number;
  overdueCount: number;
  /** Days late of the oldest overdue payment; 0 if none. */
  overdueMaxDays: number;
  /** Not yet confirmed by the creator: owed plus marked paid. What a creator is still waiting for. */
  outstanding: number;
  outstandingCount: number;
}

export interface PaymentRow {
  payment: DealPayment;
  /** How many payments the deal has, for "Payment 1 of 2". */
  of: number;
  deal: { id: string; state: DealState };
  campaign: { id: string; title: string; i18n?: Campaign["i18n"] };
  brand: BrandRef;
  creator: CreatorRef;
  /** Days past the due date; 0 unless overdue. */
  daysOverdue: number;
}

export interface PaymentList {
  rows: PaymentRow[];
  totals: PaymentTotals;
}

export type DealNextStep =
  | "review_terms"
  | "waiting_for_other_side"
  | "review_deliverable"
  | "submit_deliverable"
  | "waiting_for_creator"
  | "payment_overdue"
  | "mark_payment"
  | "confirm_payment"
  | "waiting_for_payment"
  | "paid_and_confirmed"
  | "with_admin"
  | "cancelled";

export interface DealSummary {
  deal: Deal;
  campaign: { id: string; title: string; i18n?: Campaign["i18n"] };
  brand: BrandRef;
  creator: CreatorRef;
  deliverablesApproved: number;
  deliverablesTotal: number;
  /** What the viewer (or, for an admin, the brand) should do next. */
  nextStep: DealNextStep;
  /** What the viewer has not read of the deal's thread, leaving out the opening line and what they or their side did; 0 for an admin. */
  unreadMessages: number;
}

export type DealTab = "all" | "negotiating" | "active" | "in_review" | "completed" | "cancelled_or_disputed";

export interface DealList {
  rows: DealSummary[];
  counts: Record<DealTab, number>;
}

export interface DealDetail extends DealSummary {
  /** Which side the viewer is on; null for an admin. */
  viewerParty: Party | null;
  /** The newest version: the draft while negotiating, the locked terms after. */
  terms: ContractTerms;
  /** Every version, newest first. */
  versions: ContractTerms[];
  deliverables: DealDeliverable[];
  payments: DealPayment[];
  totals: PaymentTotals;
  revisionsLeft: number;
  /** What the viewer may do right now. */
  can: {
    editTerms: boolean;
    acceptTerms: boolean;
    cancel: boolean;
    /** Either side, while the deal is active or in review. */
    raiseDispute: boolean;
    /** The user who raised the open dispute. */
    withdrawDispute: boolean;
    /** An admin, while the deal is disputed. */
    settleDispute: boolean;
    sendMessage: boolean;
  };
  /** Who changed what and when, newest first. */
  history: AuditEntry[];
}

export interface AuditEntry {
  id: string;
  dealId: string;
  entity: "deal" | "deliverable" | "payment" | "terms";
  entityId: string;
  from: string | null;
  to: string;
  byUserId: string | null;
  byName: string;
  at: string;
}

// ---------------------------------------------------------------- messages

export type SystemEvent =
  | "deal_created"
  | "terms_edited"
  | "terms_accepted"
  | "terms_locked"
  | "deliverable_submitted"
  | "deliverable_approved"
  | "changes_requested"
  | "payment_marked_paid"
  | "payment_unmarked"
  | "payment_not_received"
  | "payment_confirmed"
  | "payment_auto_confirmed"
  | "deal_completed"
  | "deal_cancelled"
  | "dispute_raised"
  | "dispute_withdrawn"
  | "dispute_settled";

export interface Message {
  id: string;
  dealId: string;
  /** A system line records a change to terms, deliverables or payments in the thread. */
  kind: "user" | "system";
  authorUserId: string | null;
  authorParty: Party | "admin" | null;
  /** e.g. "Ali Eats" or "Sara, Noor Skincare". */
  authorName: string;
  /** What the person wrote. Empty for system lines: pages build the sentence from `system`. */
  body: string;
  attachments: FileRef[];
  createdAt: string;
  system: {
    event: SystemEvent;
    /**
     * e.g. { version: 3, actor: "Ali Eats", title: "1 reel, 30 to 45 seconds", amount: 750000 }.
     * The opening line (`deal_created`) has `source` ("application" or "invitation"), the creator
     * as `actor`, the price as `amount` and, from an application, the creator's `pitch`.
     */
    params: Record<string, string | number>;
  } | null;
  i18n?: Translations<"body">;
}

/** A page of a thread, oldest first. `hasMore`: there are older messages before the first one. */
export interface MessagePage {
  messages: Message[];
  hasMore: boolean;
}

// ---------------------------------------------------------------- notifications

export type NotificationKind =
  | "application_received"
  | "applications_received"
  | "application_shortlisted"
  | "application_accepted"
  | "application_rejected"
  | "invitation_received"
  | "invitation_accepted"
  | "invitation_declined"
  | "terms_changed"
  | "terms_accepted"
  | "terms_locked"
  | "deliverable_submitted"
  | "deliverable_approved"
  | "changes_requested"
  | "payment_marked_paid"
  | "payment_unmarked"
  | "payment_not_received"
  | "payment_confirmed"
  | "payment_auto_confirmed"
  | "payment_overdue"
  | "payment_due_soon"
  | "payment_confirm_soon"
  | "message_received"
  | "deal_completed"
  | "deal_cancelled"
  | "dispute_raised"
  | "dispute_withdrawn"
  | "dispute_settled"
  | "campaign_closed_by_admin"
  | "account_approved"
  | "account_rejected"
  | "account_to_review"
  | "platform_disconnected"
  | "stats_stale";

export interface Notification {
  id: string;
  userId: string;
  kind: NotificationKind;
  topic: NotificationTopic | "account";
  createdAt: string;
  readAt: string | null;
  /** Who did it, e.g. "Ali Eats". */
  actorName: string | null;
  /** `actorName` with translations; filled in when notices are read. */
  actor?: TranslatedText | null;
  campaignId: string | null;
  campaignTitle: string | null;
  /** `campaignTitle` with translations; filled in when notices are read. */
  campaign?: TranslatedText | null;
  dealId: string | null;
  /** Whole IQD, for payment notices. */
  amount: number | null;
  /** For grouped notices such as "5 new applications". */
  count: number | null;
  /** Extra text: a deliverable title, a message preview, "version 2", a platform, a due date, the day a marked payment confirms itself, a dispute's outcome, the note of the admin who closed a campaign. */
  detail: string | null;
  /** Where the notice leads. */
  target:
    | { type: "deal"; id: string; tab: "terms" | "work" | "messages" }
    | { type: "campaign"; id: string }
    | { type: "applicants"; id: string }
    | { type: "applications" }
    | { type: "payments" }
    | { type: "profile" }
    | { type: "admin_users" }
    | { type: "admin_deal"; id: string };
}

// ---------------------------------------------------------------- dashboards

export type AttentionKind =
  | "review_deliverable"
  | "payment_overdue"
  | "terms_changed"
  | "new_applicants"
  | "confirm_payment"
  | "deliverable_due"
  | "changes_requested"
  | "invitation"
  | "payment_marked_unconfirmed";

/** One row of "Needs your attention". Pages build the sentence from the kind and the fields. */
export interface AttentionItem {
  id: string;
  kind: AttentionKind;
  /** The other side: a creator for a brand, a brand for a creator. */
  actorName: string | null;
  /** `actorName` with translations. */
  actor: TranslatedText | null;
  actorImage: FileRef | null;
  campaignId: string | null;
  campaignTitle: string | null;
  /** `campaignTitle` with translations. */
  campaign: TranslatedText | null;
  dealId: string | null;
  paymentId: string | null;
  deliverableId: string | null;
  applicationId: string | null;
  deliverableTitle: string | null;
  amount: number | null;
  dueDate: string | null;
  /** Days late (payment_overdue) or days left (deliverable_due, new_applicants deadline). */
  days: number | null;
  count: number | null;
  verifiedCount: number | null;
  revisionsLeft: number | null;
  budgetMin: number | null;
  budgetMax: number | null;
  /** What changed, for terms_changed. */
  changes: TermsChange[];
}

export interface BrandDashboard {
  brand: BrandProfile;
  stats: {
    openCampaigns: number;
    campaignsClosingThisWeek: number;
    newApplicants: number;
    /** Deals in `active` or `in_review`. */
    activeDeals: number;
    dealsWaitingForReview: number;
    owed: number;
    overdue: number;
  };
  attention: AttentionItem[];
  /** The brand's newest campaigns that are not drafts. */
  campaigns: BrandCampaignRow[];
}

export interface CreatorDashboard {
  profile: CreatorProfileView;
  /** Accounts whose stats are over 7 days old. */
  staleAccounts: SocialAccountView[];
  stats: {
    /** Applications in `applied` or `shortlisted`. */
    applicationsWaiting: number;
    shortlisted: number;
    invitations: number;
    invitationFrom: string | null;
    /** `invitationFrom` with translations. */
    invitationFromBrand: TranslatedText | null;
    activeDeals: number;
    deliverablesDueThisWeek: number;
    /** Not yet confirmed: pending, overdue and marked paid. */
    owedToYou: number;
    markedPaidToConfirm: number;
  };
  attention: AttentionItem[];
  /** Open campaigns in the creator's niches that they have not applied to. */
  suggestedCampaigns: CampaignListing[];
}

// ---------------------------------------------------------------- admin

export interface AdminOverview {
  users: { total: number; brands: number; creators: number };
  campaigns: { open: number; drafts: number };
  /** Deals whose terms both sides accepted, against the pilot gate. */
  signedContracts: number;
  pilotGate: number;
  disputes: { open: number; oldestDays: number };
  dealsByState: Record<DealState, number>;
  disputesWaiting: DealSummary[];
  accountsToReview: AdminUserRow[];
}

export type AdminUserStatusFilter = "active" | "suspended" | "needs_review";

export interface AdminUserQuery extends PageRequest {
  text?: string;
  role?: Role;
  status?: AdminUserStatusFilter;
}

export interface AdminUserRow {
  user: User;
  /** The brand or creator name; the user's own name for an admin. */
  name: string;
  image: FileRef | null;
  document: AccountDocument | null;
  /** For creators: whether any account is connected. */
  hasConnectedAccount: boolean | null;
}

export interface AdminDealQuery {
  disputesOnly?: boolean;
  state?: DealState;
  /** Looked for in the campaign's title and the two names. */
  text?: string;
}

export type AuditSubject = "deal" | "campaign" | "user";

/** One row of the audit trail an admin reads: who, from, to, when. */
export interface AuditRow {
  id: string;
  /** deal, contract_terms, deliverable, payment, campaign, user or account_document. */
  entityType: string;
  entityId: string;
  /** What happened, as the API names it, e.g. `dispute_raised`. */
  action: string;
  from: string | null;
  to: string | null;
  /** Null when the system did it. */
  actorId: string | null;
  actorName: string | null;
  actorRole: "admin" | "brand" | "creator" | null;
  at: string;
}

export interface AdminDealRow extends DealSummary {
  /** Whole days since the dispute was raised; null if not disputed. */
  disputeRaisedDaysAgo: number | null;
}

// ---------------------------------------------------------------- reports

export type ReportPeriod = "last_6_months" | "this_month" | "this_year" | "custom";

export interface ReportFilter {
  period?: ReportPeriod;
  /** `YYYY-MM-DD`, for `custom`. */
  from?: string;
  to?: string;
  campaignId?: string;
  platform?: Platform;
  /** Admin report only. */
  cityId?: string;
}

export interface ReportRange {
  period: ReportPeriod;
  from: string;
  to: string;
}

export interface MonthAmount {
  /** `YYYY-MM` */
  month: string;
  amount: number;
}

export interface MonthCount {
  month: string;
  count: number;
}

export interface BrandReportCampaignRow {
  campaignId: string;
  title: string;
  state: CampaignState;
  creators: number;
  postsApproved: number;
  postsTotal: number;
  /** Views of the approved posts that have numbers; null, like every number read from a post, when none has. */
  views: number | null;
  /** Likes plus comments over views, percent; null without views. */
  engagement: number | null;
  /** Payments the creator confirmed. */
  spend: number;
  costPerThousandViews: number | null;
}

export interface BrandReportCreatorRow {
  creator: CreatorRef;
  deals: number;
  views: number | null;
  engagement: number | null;
  /** What the creator was paid over their posts' views. */
  costPerThousandViews: number | null;
  paid: number;
  /** Deliverables submitted on or before their due date, of those submitted. */
  onTime: number;
  delivered: number;
  revisionsUsed: number;
}

export interface BrandReport {
  range: ReportRange;
  summary: {
    spend: number;
    paymentsConfirmed: number;
    dealsCompleted: number;
    dealsStarted: number;
    views: number | null;
    postsApproved: number;
    costPerThousandViews: number | null;
    avgEngagement: number | null;
  };
  spendByMonth: MonthAmount[];
  byCampaign: BrandReportCampaignRow[];
  /** The "Total" row. */
  totals: Omit<BrandReportCampaignRow, "campaignId" | "title" | "state">;
  byCreator: BrandReportCreatorRow[];
}

/** Why an approved post has never been read: no account on its platform, the account disconnected, or the post not found under it. */
export type PostUnavailable = "no_account" | "disconnected" | "not_found";

export interface CampaignReportPostRow {
  deliverableId: string;
  creator: CreatorRef;
  title: string;
  type: DeliverableType;
  platform: Platform;
  postedAt: string | null;
  postUrl: string | null;
  /** Null: not available. */
  views: number | null;
  likes: number | null;
  comments: number | null;
  /** (likes + comments) over views, percent. */
  engagement: number | null;
  /** Set when the post was never read; null when it has numbers or the reason is not known. */
  unavailable: PostUnavailable | null;
}

export interface CampaignReport {
  campaign: Campaign;
  creators: number;
  /** First deal start to last content due date. */
  ranFrom: string | null;
  ranTo: string | null;
  summary: {
    spend: number;
    agreed: number;
    views: number | null;
    posts: number;
    likesAndComments: number | null;
    engagement: number | null;
    costPerThousandViews: number | null;
    /** The brand's cost per 1,000 views across all its campaigns. */
    brandAvgCostPerThousandViews: number | null;
  };
  /** Seven numbers: views gained on day 1 to day 7 after posting, all approved posts together. */
  viewsByDay: number[];
  funnel: { applications: number; withConnectedAccount: number | null; shortlisted: number; dealsSigned: number; postsApproved: number };
  posts: CampaignReportPostRow[];
  payments: {
    creator: CreatorRef;
    agreed: number;
    confirmed: number;
    /** Payments marked paid on or before the due date, of those marked paid. */
    paidOnTime: number;
    paymentsTotal: number;
  }[];
  metricsReadAt: string | null;
}

export interface CreatorReportBrandRow {
  brand: BrandRef;
  deals: number;
  agreed: number;
  confirmed: number;
  stillOwed: number;
  paidOnTime: number;
  paymentsPaid: number;
}

export interface CreatorReportPostRow {
  deliverableId: string;
  title: string;
  type: DeliverableType;
  platform: Platform;
  brand: BrandRef;
  postedAt: string | null;
  views: number | null;
  engagement: number | null;
  /** Percent above (+) or below (-) the creator's average views on that platform; null if unknown. */
  againstAverage: number | null;
  /** True when the platform account is not connected, so nothing more is read. */
  platformNotConnected: boolean;
  unavailable: PostUnavailable | null;
}

export interface CreatorReport {
  range: ReportRange;
  summary: {
    earned: number;
    paymentsConfirmed: number;
    stillOwed: number;
    overdue: number;
    dealsCompleted: number;
    dealsTotal: number;
    brands: number;
    deliveredOnTime: number;
    delivered: number;
    /** Average days from when a payment could first be made (deal start, last approval, or its date) to when the brand marked it paid. */
    avgDaysToBePaid: number | null;
    /** Average days past the due date when marked paid; on-time payments count as 0. */
    avgDaysLate: number;
  };
  earningsByMonth: MonthAmount[];
  followers: { platform: Platform; history: FollowerPoint[]; change: number }[];
  byBrand: CreatorReportBrandRow[];
  totals: Omit<CreatorReportBrandRow, "brand">;
  posts: CreatorReportPostRow[];
}

export interface AdminReport {
  range: ReportRange;
  summary: {
    signedContracts: number;
    pilotGate: number;
    activeBrands: number;
    brands: number;
    /** Null until platforms connect: a creator is verified through a connected account. */
    verifiedCreators: number | null;
    creators: number;
    paymentsTracked: number;
    /** Percent of paid payments that were marked paid after their due date. */
    paidLatePercent: number;
  };
  newAccountsByMonth: MonthCount[];
  funnel: { campaignsPublished: number; applications: number; dealsStarted: number; termsSigned: number; dealsCompleted: number };
  reviews: { kind: DocumentKind; waiting: number; approved: number; rejected: number }[];
  medianReviewHours: number | null;
  platformConnections: { platform: Platform; connected: number; stale: number; syncFailuresToday: number }[];
  byNiche: { nicheId: string; campaigns: number; applications: number; deals: number; averageDeal: number | null; disputes: number }[];
}

// ---------------------------------------------------------------- errors

/** Every code a data-layer call can fail with. Pages translate these. */
export type DataErrorCode =
  | "not_implemented"
  | "not_signed_in"
  | "not_found"
  | "not_allowed"
  | "invalid_state"
  | "validation"
  | "email_unverified"
  | "review_pending"
  | "review_rejected"
  | "account_suspended"
  | "wrong_credentials"
  | "email_taken"
  | "invalid_token"
  | "already_applied"
  | "already_connected"
  | "account_taken"
  | "account_mismatch"
  | "platform_unavailable"
  | "social_account_not_found"
  | "invitation_limit"
  | "deadline_passed"
  | "follower_minimum"
  | "stale_version"
  | "payments_mismatch"
  | "note_required"
  | "revisions_exhausted"
  | "file_too_large"
  | "active_deals"
  | "document_required"
  | "document_already_submitted"
  | "document_not_found"
  | "file_empty"
  | "file_purpose_invalid"
  | "file_type_not_allowed"
  | "file_not_found"
  | "storage_unavailable"
  | "user_not_found"
  | "campaign_not_found"
  | "application_not_found"
  | "deal_not_found"
  | "deliverable_not_found"
  | "payment_not_found"
  | "creator_unavailable"
  | "note_too_long"
  | "rate_limited"
  | "network"
  | "generic";
