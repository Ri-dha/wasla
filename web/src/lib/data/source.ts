/**
 * The one interface every page reads and writes through. `demo/demoSource.ts` implements it against
 * an in-memory store; `apiSource.ts` implements it against the Spring Boot API, one group at a time.
 *
 * Every method is async. A method that is refused throws a `DataError` whose `code` the page
 * translates; nothing in here returns user-interface text.
 */

import type {
  AccountDocument,
  AdminDealQuery,
  AdminDealRow,
  AdminOverview,
  AdminReport,
  AdminUserQuery,
  AdminUserRow,
  AuditRow,
  AuditSubject,
  ApplicantList,
  ApplicantQuery,
  Application,
  BrandCampaignList,
  BrandDashboard,
  BrandProfile,
  BrandProfileInput,
  BrandReport,
  Campaign,
  CampaignBrowseQuery,
  CampaignDetail,
  CampaignInput,
  CampaignListing,
  CampaignReport,
  CampaignState,
  ConnectablePlatform,
  ContractTerms,
  CreatorCard,
  CreatorDashboard,
  CreatorProfileInput,
  CreatorProfileView,
  CreatorReport,
  CreatorSearchQuery,
  DataErrorCode,
  DealDetail,
  DealList,
  DealTab,
  DeletePreview,
  Deliverable,
  DemoPersona,
  DisputeOutcome,
  FilePurpose,
  FileRef,
  Locale,
  Message,
  MessagePage,
  MyApplications,
  Notification,
  NotificationPrefs,
  Page,
  PageRequest,
  DealPayment,
  FileDownload,
  PaymentList,
  PaymentState,
  Platform,
  RateCard,
  RateCardInput,
  ReferenceLists,
  ReportFilter,
  Role,
  SamplePlatformAccount,
  SocialAccountView,
  SocialSignIn,
  TermsInput,
  User,
} from "./types";

export class DataError extends Error {
  readonly code: DataErrorCode;
  /** Extra facts for the message, e.g. `{ field: "pitch" }` or `{ followerMin: 50000 }`. */
  readonly details: Record<string, string | number>;

  constructor(code: DataErrorCode, details: Record<string, string | number> = {}) {
    super(code);
    this.name = "DataError";
    this.code = code;
    this.details = details;
  }
}

export function isDataError(value: unknown): value is DataError {
  return value instanceof DataError || (typeof value === "object" && value !== null && (value as { name?: string }).name === "DataError");
}

export interface SignUpInput {
  email: string;
  password: string;
  role: Role;
  displayName: string;
  locale?: Locale;
  /** The trade licence (brand) or ID (creator) attached at sign-up. */
  document?: FileRef | null;
}

export interface DataSource {
  /** Who is using the app. In demo mode sign-in is a persona pick; with the API it is AuthProvider's job. */
  session: {
    /** The ready-made demo accounts, for the one-click sign-in buttons. */
    listDemoPersonas(): Promise<DemoPersona[]>;
    /** Signs in a persona by persona id or user id. Throws `account_suspended` for a suspended user. */
    signInAs(personaOrUserId: string): Promise<User>;
    /** Signs in whichever account has this email; any password works in the demo. Throws `wrong_credentials`. */
    signInWithEmail(email: string): Promise<User>;
    /** Creates an account in review (email unverified, document pending) and signs it in. Throws `email_taken`. */
    signUp(input: SignUpInput): Promise<User>;
    signOut(): Promise<void>;
    /** The signed-in user, or null. */
    currentUser(): Promise<User | null>;
    /** Demo stand-in for opening the emailed link: marks the signed-in user's email verified. */
    verifyEmail(): Promise<User>;
    /** Demo stand-in for "send the link again": does nothing but succeed. */
    resendVerification(): Promise<void>;
  };

  reference: {
    /** Niches, industries, Iraqi cities, languages and countries, with labels in all three languages. */
    lists(): Promise<ReferenceLists>;
  };

  profiles: {
    /** A brand profile; the signed-in brand's own when no id is given. */
    getBrand(brandId?: string): Promise<BrandProfile>;
    /** Saves the signed-in brand's profile. */
    updateBrand(input: BrandProfileInput): Promise<BrandProfile>;
    /** A creator's profile with accounts, stats and rate card; the signed-in creator's own when no id is given. */
    getCreator(creatorId?: string): Promise<CreatorProfileView>;
    /** Saves the signed-in creator's profile (1 to 3 niches). */
    updateCreator(input: CreatorProfileInput): Promise<CreatorProfileView>;
    /** The public page at /c/<handle>; works signed out. Throws `not_found` if the link is switched off. */
    getPublicCreator(handle: string): Promise<CreatorProfileView>;
    /** Switches the signed-in creator's public link on or off. */
    setPublicProfile(enabled: boolean): Promise<CreatorProfileView>;
    /** The signed-in creator's rate card. */
    listRateCards(): Promise<RateCard[]>;
    /** Throws `validation` (field `format`) when another of the creator's rates has that platform and format. */
    addRateCard(input: RateCardInput): Promise<RateCard>;
    updateRateCard(rateCardId: string, input: RateCardInput): Promise<RateCard>;
    removeRateCard(rateCardId: string): Promise<void>;
    /** The signed-in user's own sign-up document, if any. */
    myDocument(): Promise<AccountDocument | null>;
    /** Attaches or replaces the signed-in user's sign-up document and puts the account back in review. The kind follows the role. */
    submitDocument(file: Blob, name?: string): Promise<AccountDocument>;
  };

  /**
   * Connected platforms of the signed-in creator. The API sends the creator to the platform's own
   * sign-in and back (`connect` and `reconnect` answer with where to go, `completeConnect`
   * finishes); the demo skips the sign-in and answers with the account at once.
   */
  social: {
    /** The platforms that can be connected right now; none means the site shows no platform stats. Open to everyone. */
    platforms(): Promise<ConnectablePlatform[]>;
    list(): Promise<SocialAccountView[]>;
    /** Starts connecting a platform. Throws `already_connected` (the demo: `invalid_state`) or `platform_unavailable`. */
    connect(platform: Platform, handle?: string): Promise<SocialAccountView | SocialSignIn>;
    /** The same for a stale or disconnected account, which must come back as the same platform account. */
    reconnect(accountId: string): Promise<SocialAccountView | SocialSignIn>;
    /**
     * Finishes a sign-in with the code and state the platform sent back. Throws `invalid_state`,
     * `already_connected`, `account_taken`, `account_mismatch` or `platform_unavailable`.
     */
    completeConnect(platform: Platform, input: { code: string; state: string }): Promise<SocialAccountView>;
    /** Removes the account and its stats. */
    disconnect(accountId: string): Promise<void>;
    /** The sample accounts of the development-only platform sign-in page. */
    sampleAccounts(platform: Platform): Promise<SamplePlatformAccount[]>;
  };

  campaigns: {
    /** The signed-in brand's campaigns with applicant and deal counts, plus counts per state for the tabs. */
    listMine(state?: CampaignState): Promise<BrandCampaignList>;
    /** One campaign with its brand. A creator also gets their application and whether they may apply. */
    get(campaignId: string): Promise<CampaignDetail>;
    /** Saves a new draft. */
    create(input: CampaignInput): Promise<Campaign>;
    /** Edits a draft or open campaign the brand owns. */
    update(campaignId: string, input: CampaignInput): Promise<Campaign>;
    /** draft -> open. Needs a verified email, an approved account and every C1 field filled. */
    publish(campaignId: string): Promise<Campaign>;
    /** open -> closed, by the owner or an admin. */
    close(campaignId: string): Promise<Campaign>;
    /** Deletes a draft. */
    deleteDraft(campaignId: string): Promise<void>;
    /** Open campaigns for the signed-in creator, filtered, sorted and paged (6 per page by default). */
    browse(query?: CampaignBrowseQuery): Promise<Page<CampaignListing>>;
  };

  applications: {
    /** The signed-in creator applies: once per campaign, before the deadline, pitch up to 1,000 characters. */
    apply(campaignId: string, input: { pitch: string; proposedPrice: number }): Promise<Application>;
    /** The creator takes back an application that is `applied` or `shortlisted`. */
    withdraw(applicationId: string): Promise<Application>;
    /** The signed-in creator's invitations and applications with tab counts. */
    listMine(): Promise<MyApplications>;
    /** A campaign's applicants for its brand: tab, text and platform filters, sort; verified creators always first. */
    listForCampaign(campaignId: string, query?: ApplicantQuery): Promise<ApplicantList>;
    /** applied -> shortlisted. */
    shortlist(applicationId: string): Promise<Application>;
    /** shortlisted -> applied. */
    removeFromShortlist(applicationId: string): Promise<Application>;
    /** applied or shortlisted -> accepted. `dealId` is the deal that opens, with draft terms (version 1). */
    accept(applicationId: string): Promise<{ application: Application; dealId: string | null }>;
    /** applied or shortlisted -> rejected. */
    reject(applicationId: string): Promise<Application>;
    /** The brand invites a creator to one of its open campaigns. Throws `already_applied` if the creator already has an invitation or application there, in any state, and `invitation_limit` past the day's limit. */
    invite(campaignId: string, creatorId: string): Promise<Application>;
    /** The creator accepts an invitation. The price defaults to the campaign's lower budget. `dealId` is the deal that opens. */
    acceptInvitation(applicationId: string, input?: { proposedPrice?: number }): Promise<{ application: Application; dealId: string | null }>;
    /** invited -> declined. */
    declineInvitation(applicationId: string): Promise<Application>;
  };

  /** Creator search for brands. */
  creators: {
    /** Filters, sort and paging (12 per page by default). Verified creators always come first. */
    search(query?: CreatorSearchQuery): Promise<Page<CreatorCard>>;
    save(creatorId: string): Promise<void>;
    unsave(creatorId: string): Promise<void>;
    /** The signed-in brand's saved shortlist. */
    listSaved(): Promise<CreatorCard[]>;
  };

  deals: {
    /** The signed-in brand's or creator's deals with tab counts (an admin gets every deal). */
    list(tab?: DealTab): Promise<DealList>;
    /** The whole deal record: current terms, versions, deliverables, payments, totals, what the viewer may do. */
    get(dealId: string): Promise<DealDetail>;
    /** Every terms version, newest first. */
    listTermsVersions(dealId: string): Promise<ContractTerms[]>;
    /** Saves a new draft version while negotiating. The editor accepts it; the other side's acceptance is cleared. */
    editTerms(dealId: string, input: TermsInput): Promise<ContractTerms>;
    /** Accepts the given version (must be the newest). When both have accepted: lock, deal `active`, deliverables and payments created. */
    acceptTerms(dealId: string, version: number): Promise<DealDetail>;
    /** Either side cancels while still negotiating. */
    cancel(dealId: string): Promise<DealDetail>;
    /** Either side flags an active or in-review deal for the admin, with a reason of 20 to 1,000 characters; the deal becomes `disputed`. */
    raiseDispute(dealId: string, reason: string): Promise<DealDetail>;
    /** The side that raised the dispute takes it back; the deal returns to the state it had. */
    withdrawDispute(dealId: string): Promise<DealDetail>;
  };

  deliverables: {
    /**
     * The creator submits a post link (https, on the deliverable's platform) and an optional
     * screenshot; the deal moves to `in_review`. Submitting again before the brand decides replaces
     * the submission and uses no revision.
     */
    submit(deliverableId: string, input: { postUrl: string; screenshot?: FileRef | null }): Promise<Deliverable>;
    /** The brand approves a submitted deliverable. May complete the deal. */
    approve(deliverableId: string): Promise<Deliverable>;
    /** The brand asks for changes with a note. Throws `revisions_exhausted` beyond the agreed count. */
    requestChanges(deliverableId: string, note: string): Promise<Deliverable>;
  };

  payments: {
    /** Every payment across the viewer's deals, optionally one state, with the totals. */
    list(state?: PaymentState): Promise<PaymentList>;
    /** Only the brand: pending or overdue -> marked_paid, with an optional reference and receipt. Clears a "not received" note. */
    markPaid(paymentId: string, input?: { reference?: string; receipt?: FileRef | null }): Promise<DealPayment>;
    /** Only the brand, until the creator confirms: marked_paid -> pending; the reference and receipt are cleared. */
    unmark(paymentId: string): Promise<DealPayment>;
    /** Only the creator: marked_paid -> confirmed, for good. May complete the deal. */
    confirm(paymentId: string): Promise<DealPayment>;
    /** Only the creator: marked_paid -> pending, with a note (required, up to 500 characters) the brand reads. */
    reportNotReceived(paymentId: string, note: string): Promise<DealPayment>;
    /** The list as a CSV file: the same rows as `list`, UTF-8 with a byte order mark. */
    exportCsv(state?: PaymentState): Promise<FileDownload>;
  };

  messages: {
    /**
     * A page of the deal's thread, oldest first, system lines included: the newest messages, or
     * those before the message `before`; 50 unless `limit` says otherwise (100 at most). Reading
     * marks the thread read for the viewer.
     */
    list(dealId: string, query?: { before?: string; limit?: number }): Promise<MessagePage>;
    /** Sends a message of up to 2,000 characters with up to 5 attachments (JPG, PNG or PDF, 10 MB each); it needs text or a file. */
    send(dealId: string, input: { body: string; attachments?: FileRef[] }): Promise<Message>;
    /** Messages the signed-in user has not read, across their deals. */
    unreadTotal(): Promise<number>;
  };

  notifications: {
    /** The signed-in user's notices, newest first. */
    list(query?: PageRequest): Promise<Page<Notification>>;
    unreadCount(): Promise<number>;
    markRead(notificationId: string): Promise<void>;
    markAllRead(): Promise<void>;
  };

  settings: {
    /** Saves the user's language. */
    setLanguage(locale: Locale): Promise<User>;
    getNotificationPrefs(): Promise<NotificationPrefs>;
    setNotificationPrefs(prefs: NotificationPrefs): Promise<NotificationPrefs>;
    /**
     * Asks for a new email address; it becomes `pendingEmail` until the link mailed to it is used.
     * Throws `wrong_credentials` for a wrong password and `email_taken`.
     */
    changeEmail(input: { email: string; password: string }): Promise<User>;
    /** Uses the link mailed to the new address. Works signed in or not. Throws `invalid_token`, `email_taken`. */
    confirmEmailChange(token: string): Promise<User>;
    /** Signs out every other session. Throws `wrong_credentials` for a wrong current password. */
    changePassword(input: { current: string; next: string }): Promise<void>;
    /** NFR-06: a JSON file of the user's own data. */
    exportMyData(): Promise<FileRef>;
    /** What deleting the account would close, for the dialog to list. */
    deletePreview(): Promise<DeletePreview>;
    /** Deletes the account. Throws `wrong_credentials`, and `active_deals` while any deal is not completed or cancelled. */
    deleteAccount(password: string): Promise<void>;
  };

  files: {
    /** Stores a file and returns its reference. In the demo it lives in memory behind an object URL. Max 10 MB. */
    upload(file: Blob, name?: string, purpose?: FilePurpose): Promise<FileRef>;
  };

  dashboards: {
    brand(): Promise<BrandDashboard>;
    creator(): Promise<CreatorDashboard>;
  };

  admin: {
    overview(): Promise<AdminOverview>;
    /** Users with text, role and status filters (6 per page by default); accounts to review first. */
    listUsers(query?: AdminUserQuery): Promise<Page<AdminUserRow>>;
    /** One user as a row of the list. Throws `not_found`. */
    getUser(userId: string): Promise<AdminUserRow>;
    /** A user's sign-up document. */
    getDocument(userId: string): Promise<AccountDocument | null>;
    /** Approves the document and the account ("Verify"). */
    approveDocument(userId: string): Promise<AdminUserRow>;
    /** Rejects the document with a note; the account stays blocked from publishing and applying. */
    rejectDocument(userId: string, note: string): Promise<AdminUserRow>;
    /** FR-04: a suspended user cannot sign in and is hidden from search and browse. */
    suspendUser(userId: string): Promise<AdminUserRow>;
    liftSuspension(userId: string): Promise<AdminUserRow>;
    /** Every deal, disputed first. */
    listDeals(query?: AdminDealQuery): Promise<AdminDealRow[]>;
    /** Same record the two sides see. */
    getDeal(dealId: string): Promise<DealDetail>;
    /** Closes a dispute: back to work, completed, or cancelled, with a note to both sides. */
    settleDispute(dealId: string, input: { outcome: DisputeOutcome; note: string }): Promise<DealDetail>;
    /** FR-09: closes an open campaign, with a required note its brand reads. */
    closeCampaign(campaignId: string, note: string): Promise<Campaign>;
    /** The history of one deal, campaign or user, oldest first. */
    history(subject: AuditSubject, id: string): Promise<AuditRow[]>;
  };

  reports: {
    /** The signed-in brand's spend and results. Filters: period, campaign, platform. */
    brand(filter?: ReportFilter): Promise<BrandReport>;
    /** One campaign of the signed-in brand, with a row per post. */
    campaign(campaignId: string): Promise<CampaignReport>;
    /** The signed-in creator's earnings, posts and follower growth. Filters: period, platform. */
    creator(filter?: ReportFilter): Promise<CreatorReport>;
    /** Platform-wide numbers against the pilot targets. Filters: period, city. */
    admin(filter?: ReportFilter): Promise<AdminReport>;
  };
}
