import type {
  AccountDocument,
  Application,
  AuditEntry,
  BrandProfile,
  Campaign,
  ContractTerms,
  CreatorProfile,
  Deal,
  Deliverable,
  FileRef,
  Message,
  Notification,
  Payment,
  RateCard,
  SocialAccount,
  StatsSnapshot,
  User,
} from "../types";

/** Bump when the shape or the seed changes, so a stale copy in sessionStorage is thrown away. */
export const DEMO_SCHEMA = 3;

/** Everything the demo knows, as plain JSON-safe rows. */
export interface DemoDb {
  schema: number;
  /** Minutes past DEMO_NOW; each change moves it on by one so new rows sort after old ones. */
  tick: number;
  nextId: number;
  sessionUserId: string | null;
  users: User[];
  brands: BrandProfile[];
  creators: CreatorProfile[];
  rateCards: RateCard[];
  accounts: SocialAccount[];
  /** Several per account, one a month, so profiles can show growth. */
  snapshots: StatsSnapshot[];
  documents: AccountDocument[];
  campaigns: Campaign[];
  applications: Application[];
  deals: Deal[];
  terms: ContractTerms[];
  deliverables: Deliverable[];
  /** `state` here is never "overdue": that is worked out from the due date when read. */
  payments: Payment[];
  messages: Message[];
  /** How far each user has read each deal's thread. With no row, the seeded thread counts as read. */
  messageReads: { dealId: string; userId: string; at: string }[];
  notifications: Notification[];
  audit: AuditEntry[];
  /** A brand's saved shortlist of creators. */
  saved: { brandId: string; creatorId: string; at: string }[];
  /** Files uploaded in this tab. */
  uploads: FileRef[];
  /**
   * The bytes of small uploads as data URLs, by file id. An upload's `url` is an object URL, which
   * dies with the page; after a reload (switching demo account is one) it is made again from here.
   */
  uploadData: Record<string, string>;
}
