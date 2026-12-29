import { existsSync, statSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { textOf } from "../text";
import type { DataErrorCode } from "../types";
import { DEMO_NOW, DEMO_TODAY, addDays } from "./clock";
import { createDemoSource } from "./demoSource";
import { buildSeed, personas } from "./seed";
import roster from "./seed/roster.json";
import { createDemoStore, reviveUploads } from "./store";
import { paymentsCsv } from "./views";

function setup() {
  const store = createDemoStore({ persist: false });
  const ds = createDemoSource({ store, latencyMs: 0 });
  return { store, ds, as: (id: string) => ds.session.signInAs(id) };
}

async function codeOf(call: Promise<unknown>): Promise<DataErrorCode | "no error"> {
  try {
    await call;
    return "no error";
  } catch (error) {
    return (error as { code: DataErrorCode }).code;
  }
}

const sum = (values: number[]) => values.reduce((a, b) => a + b, 0);

describe("the seed", () => {
  it("is the same on every build and uses the fixed clock", () => {
    expect(JSON.stringify(buildSeed())).toEqual(JSON.stringify(buildSeed()));
    expect(DEMO_NOW.startsWith("2027-03-12")).toBe(true);
  });

  it("has the people, campaigns and deals the designs show", () => {
    const db = buildSeed();
    expect(db.creators.length).toBeGreaterThanOrEqual(40);
    expect(db.brands.length).toBeGreaterThanOrEqual(12);
    expect(db.campaigns.length).toBeGreaterThanOrEqual(20);
    expect(db.applications.length).toBeGreaterThanOrEqual(60);
    expect(db.deals.length).toBeGreaterThanOrEqual(12);
    expect(db.notifications.length).toBeGreaterThanOrEqual(25);
    for (const state of ["negotiating", "active", "in_review", "completed", "cancelled", "disputed"]) {
      expect(db.deals.some((d) => d.state === state), state).toBe(true);
    }
    for (const state of ["draft", "open", "closed", "completed"]) {
      expect(db.campaigns.some((c) => c.state === state), state).toBe(true);
    }
    for (const name of ["Ali Eats", "Zainab Style", "Hawre Kitchen", "Lana Beauty", "Mariam Routine", "Dana Notes", "Sara Glow"]) {
      expect(db.creators.some((c) => c.displayName === name), name).toBe(true);
    }
    for (const name of ["Noor Skincare", "Baghdad Tea House", "Sufra", "Dijla Mills", "Zagros Coffee", "Al-Mansour Market", "Iron House", "Fast Boost"]) {
      expect(db.brands.some((b) => b.name === name), name).toBe(true);
    }
    expect(db.campaigns.filter((c) => c.state === "open")).toHaveLength(12);
  });

  it("points only at files that exist under public/, with their real sizes", () => {
    const text = JSON.stringify(buildSeed());
    const urls = new Set([...text.matchAll(/"url":"(\/demo\/[^"]+)"/g)].map((m) => m[1]));
    expect(urls.size).toBeGreaterThan(100);
    for (const url of urls) expect(existsSync(join(process.cwd(), "public", url)), url).toBe(true);
    const logo = buildSeed().brands[0].logo!;
    expect(statSync(join(process.cwd(), "public", logo.url)).size).toBe(logo.size);
  });

  it("matches the roster the file script reads", () => {
    const db = buildSeed();
    expect(db.brands.map((b) => b.name).sort()).toEqual(roster.brands.map((b) => b.name).sort());
    expect(db.creators.map((c) => c.displayName).sort()).toEqual(roster.creators.map((c) => c.name).sort());
  });

  it("gives every persona a user who can sign in", async () => {
    const { ds } = setup();
    for (const persona of personas) {
      const user = await ds.session.signInAs(persona.id);
      expect(user.email).toBe(persona.email);
      expect((await ds.session.signInWithEmail(persona.email.toUpperCase())).id).toBe(user.id);
    }
  });
});

describe("totals add up from the rows", () => {
  it("brand: payments page, dashboard and report agree", async () => {
    const { ds, as } = setup();
    await as("sara");
    const { rows, totals } = await ds.payments.list();
    const of = (state: string) => rows.filter((r) => r.payment.state === state).map((r) => r.payment.amount);
    expect(totals.confirmed).toBe(sum(of("confirmed")));
    expect(totals.markedPaid).toBe(sum(of("marked_paid")));
    expect(totals.overdue).toBe(sum(of("overdue")));
    expect(totals.owed).toBe(sum(of("pending")) + sum(of("overdue")));
    expect(totals.agreed).toBe(sum(rows.map((r) => r.payment.amount)));
    // The numbers the approved designs show.
    expect(totals.owed).toBe(1_750_000);
    expect(totals.overdue).toBe(500_000);
    expect(totals.overdueMaxDays).toBe(3);

    const dashboard = await ds.dashboards.brand();
    expect(dashboard.stats.owed).toBe(totals.owed);
    expect(dashboard.stats.overdue).toBe(totals.overdue);
    expect(dashboard.stats).toMatchObject({ openCampaigns: 2, newApplicants: 14, activeDeals: 3, dealsWaitingForReview: 1 });

    const report = await ds.reports.brand();
    expect(report.summary.spend).toBe(totals.confirmed);
    expect(sum(report.spendByMonth.map((m) => m.amount))).toBe(report.summary.spend);
    expect(sum(report.byCampaign.map((c) => c.spend))).toBe(report.summary.spend);
    expect(sum(report.byCreator.map((c) => c.paid))).toBe(report.summary.spend);
    expect(sum(report.byCampaign.map((c) => c.views ?? 0))).toBe(report.summary.views);
    expect(sum(report.byCampaign.map((c) => c.postsApproved))).toBe(report.summary.postsApproved);
  });

  it("brand: campaign and deal counts match the lists", async () => {
    const { ds, as } = setup();
    await as("sara");
    const campaigns = await ds.campaigns.listMine();
    expect(campaigns.countsByState).toEqual({ all: 5, draft: 1, open: 2, closed: 1, completed: 1 });
    const ramadan = campaigns.rows.find((r) => r.campaign.id === "camp-ramadan")!;
    expect(ramadan.counts).toMatchObject({ applicants: 23, shortlisted: 4, invited: 2, rejected: 5, deals: 1, newApplicants: 14, newVerifiedApplicants: 9 });
    const deals = await ds.deals.list();
    expect(deals.counts.all).toBe(deals.rows.length);
    expect(sum(campaigns.rows.map((r) => r.counts.deals))).toBe(deals.counts.all);
    expect(deals.counts.negotiating + deals.counts.active + deals.counts.in_review + deals.counts.completed + deals.counts.cancelled_or_disputed).toBe(deals.counts.all);
    const applicants = await ds.applications.listForCampaign("camp-ramadan", { pageSize: 100 });
    expect(applicants.total).toBe(23);
  });

  it("one campaign's report adds up from its posts and payments", async () => {
    const { ds, as } = setup();
    await as("sara");
    const report = await ds.reports.campaign("camp-eid");
    expect(report.summary.views).toBe(sum(report.posts.map((p) => p.views ?? 0)));
    expect(report.summary.views).toBe(131_000);
    expect(sum(report.viewsByDay)).toBe(report.summary.views);
    expect(report.summary.likesAndComments).toBe(sum(report.posts.map((p) => (p.likes ?? 0) + (p.comments ?? 0))));
    expect(report.summary.agreed).toBe(sum(report.payments.map((p) => p.agreed)));
    expect(report.summary.spend).toBe(sum(report.payments.map((p) => p.confirmed)));
  });

  it("creator: dashboard, payments and report agree", async () => {
    const { ds, as } = setup();
    await as("ali");
    const { totals } = await ds.payments.list();
    const dashboard = await ds.dashboards.creator();
    expect(dashboard.stats.owedToYou).toBe(totals.outstanding);
    expect(dashboard.stats.owedToYou).toBe(1_150_000);
    expect(dashboard.stats).toMatchObject({ applicationsWaiting: 4, shortlisted: 1, invitations: 1, activeDeals: 2 });
    const report = await ds.reports.creator();
    expect(report.summary.earned).toBe(totals.confirmed);
    expect(report.summary.earned).toBe(4_350_000);
    expect(report.summary.stillOwed).toBe(totals.outstanding);
    expect(sum(report.earningsByMonth.map((m) => m.amount))).toBe(report.summary.earned);
    expect(sum(report.byBrand.map((b) => b.confirmed))).toBe(report.totals.confirmed);
    expect(sum(report.byBrand.map((b) => b.agreed))).toBe(report.totals.agreed);
    expect(report.totals.agreed).toBe(report.totals.confirmed + report.totals.stillOwed);
    const applications = await ds.applications.listMine();
    const { all, ...tabs } = applications.counts;
    expect(sum(Object.values(tabs))).toBe(all);
    expect(applications.rows).toHaveLength(all);
  });

  it("admin: overview counts match the deal list", async () => {
    const { ds, as, store } = setup();
    await as("admin");
    const overview = await ds.admin.overview();
    expect(sum(Object.values(overview.dealsByState))).toBe(store.db.deals.length);
    expect(overview.users.total).toBe(overview.users.brands + overview.users.creators);
    expect(overview.disputes.open).toBe((await ds.admin.listDeals({ disputesOnly: true })).length);
    expect((await ds.admin.listDeals())[0].deal.state).toBe("disputed");
    expect(overview.accountsToReview.every((row) => row.document?.decision === "pending")).toBe(true);
  });
});

describe("verified creators come first", () => {
  it("in a campaign's applicants, whatever the sort", async () => {
    const { ds, as } = setup();
    await as("sara");
    for (const sort of ["engagement", "followers", "price", "newest"] as const) {
      const { items } = await ds.applications.listForCampaign("camp-ramadan", { sort, pageSize: 100 });
      const flags = items.map((row) => row.creator.verified);
      expect(flags.includes(false)).toBe(true);
      expect(flags.lastIndexOf(true), sort).toBeLessThan(flags.indexOf(false));
    }
  });

  it("in creator search, and suspended or disconnected creators are left out", async () => {
    const { ds, as } = setup();
    await as("sara");
    for (const sort of ["engagement", "followers", "newest"] as const) {
      const { items } = await ds.creators.search({ sort, pageSize: 100 });
      const flags = items.map((card) => card.verified);
      expect(flags.includes(false)).toBe(true);
      expect(flags.lastIndexOf(true), sort).toBeLessThan(flags.indexOf(false));
      expect(items.some((card) => card.displayName === "Quick Fame" || card.displayName === "Baran Vlogs")).toBe(false);
    }
    const byFollowers = (await ds.creators.search({ sort: "followers", platform: "instagram", pageSize: 100 })).items.filter((c) => c.verified);
    const followers = byFollowers.map((c) => c.primary!.followers);
    expect(followers).toEqual([...followers].sort((a, b) => b - a));
  });
});

describe("applying to a campaign", () => {
  const pitch = { pitch: "I would film this at home.", proposedPrice: 500_000 };

  it("is blocked for an unverified email", async () => {
    const { ds, as } = setup();
    await as("hiba");
    expect(await codeOf(ds.applications.apply("camp-honey", pitch))).toBe("email_unverified");
    await ds.session.verifyEmail();
    expect((await ds.applications.apply("camp-honey", pitch)).state).toBe("applied");
  });

  it("is blocked while the account is in review, until an admin approves the document", async () => {
    const { ds, as } = setup();
    const rawan = await as("rawan");
    expect(await codeOf(ds.applications.apply("camp-honey", pitch))).toBe("review_pending");
    await as("admin");
    expect((await ds.admin.getDocument(rawan.id))?.decision).toBe("pending");
    const row = await ds.admin.approveDocument(rawan.id);
    expect(row.user.reviewStatus).toBe("approved");
    expect(row.document?.decision).toBe("approved");
    await as("rawan");
    expect((await ds.applications.apply("camp-honey", pitch)).state).toBe("applied");
  });

  it("is blocked after the deadline and when the campaign is not open", async () => {
    const { ds, as, store } = setup();
    await as("ali");
    store.db.campaigns.find((c) => c.id === "camp-oud")!.applicationDeadline = addDays(DEMO_TODAY, -1);
    expect(await codeOf(ds.applications.apply("camp-oud", pitch))).toBe("deadline_passed");
    expect(await codeOf(ds.applications.apply("camp-eid", pitch))).toBe("invalid_state");
  });

  it("is allowed once per campaign", async () => {
    const { ds, as } = setup();
    await as("ali");
    expect((await ds.applications.apply("camp-oud", pitch)).state).toBe("applied");
    expect(await codeOf(ds.applications.apply("camp-oud", pitch))).toBe("already_applied");
    expect(await codeOf(ds.applications.apply("camp-ramadan", pitch))).toBe("already_applied");
  });

  it("shows a follower minimum without enforcing it, and checks the pitch and the price (FR-11, PRD C4)", async () => {
    const { ds, as, store } = setup();
    await as("ali");
    expect(store.db.campaigns.find((c) => c.id === "camp-meal-boxes")!.followerMin).toBeGreaterThan(0);
    const detail = await ds.campaigns.get("camp-meal-boxes");
    expect(detail.eligible).toBe(true);
    expect(detail.applyAs?.blockedBy).toBeNull();
    expect((await ds.campaigns.browse({ pageSize: 50 })).items.every((listing) => listing.eligible)).toBe(true);
    expect((await ds.applications.apply("camp-meal-boxes", pitch)).state).toBe("applied");
    expect(await codeOf(ds.applications.apply("camp-oud", { pitch: "x".repeat(1001), proposedPrice: 500_000 }))).toBe("validation");
    expect(await codeOf(ds.applications.apply("camp-oud", { pitch: "ok", proposedPrice: 500_000.5 }))).toBe("validation");
    expect((await ds.applications.apply("camp-oud", { pitch: "ok", proposedPrice: 900_000_000 })).proposedPrice).toBe(900_000_000);
  });

  it("can be withdrawn and sent again in the same row while the campaign is open (FR-11)", async () => {
    const { ds, as, store } = setup();
    await as("ali");
    const first = await ds.applications.apply("camp-oud", pitch);
    store.db.applications.find((a) => a.id === first.id)!.seenByBrand = true;
    await ds.applications.withdraw(first.id);
    expect((await ds.campaigns.get("camp-oud")).applyAs?.blockedBy).toBeNull();

    const again = await ds.applications.apply("camp-oud", { pitch: "A better idea", proposedPrice: 300_000 });
    expect(again).toMatchObject({ id: first.id, state: "applied", pitch: "A better idea", proposedPrice: 300_000, decidedAt: null, seenByBrand: false });
    expect(store.db.applications.filter((a) => a.campaignId === "camp-oud" && a.creatorId === again.creatorId)).toHaveLength(1);
    expect(await codeOf(ds.applications.apply("camp-oud", pitch))).toBe("already_applied");
  });

  it("only brands and only the owner decide on it", async () => {
    const { ds, as, store } = setup();
    const application = store.db.applications.find((a) => a.campaignId === "camp-ramadan" && a.state === "applied")!;
    await as("ali");
    expect(await codeOf(ds.applications.shortlist(application.id))).toBe("not_allowed");
    await ds.session.signInAs("u-sufra");
    expect(await codeOf(ds.applications.accept(application.id))).toBe("not_allowed");
    await as("sara");
    const { dealId } = await ds.applications.accept(application.id);
    const deal = await ds.deals.get(dealId!);
    expect(deal.deal.state).toBe("negotiating");
    expect(deal.terms.version).toBe(1);
    expect(deal.terms.price).toBe(application.proposedPrice);
    expect(sum(deal.terms.payments.map((p) => p.amount))).toBe(deal.terms.price);
    expect(await codeOf(ds.applications.reject(application.id))).toBe("invalid_state");
  });
});

describe("editing an open campaign (THE-14, PRD C1)", () => {
  async function openCampaign() {
    const { ds, as } = setup();
    await as("sara");
    const { campaign } = await ds.campaigns.get("camp-ramadan");
    expect(campaign.state).toBe("open");
    const { id, brandId, state, createdAt, publishedAt, closedAt, i18n, ...input } = campaign;
    void [id, brandId, state, createdAt, publishedAt, closedAt, i18n];
    return { ds, campaign, input };
  }
  const failure = async (call: Promise<unknown>) => call.then(() => null, (error: { code: string; details: Record<string, unknown> }) => ({ code: error.code, field: error.details.field }));

  it("changes the text and moves the two dates later", async () => {
    const { ds, campaign, input } = await openCampaign();
    const saved = await ds.campaigns.update(campaign.id, {
      ...input,
      title: "A new title",
      brief: "A new brief.",
      requirements: ["One reel"],
      applicationDeadline: addDays(campaign.applicationDeadline!, 2),
      contentDueDate: addDays(campaign.contentDueDate!, 2),
    });
    expect(saved).toMatchObject({ state: "open", title: "A new title", brief: "A new brief.", requirements: ["One reel"] });
    expect(saved.applicationDeadline).toBe(addDays(campaign.applicationDeadline!, 2));
    expect(saved.budgetMin).toBe(campaign.budgetMin);
  });

  it("refuses a change to a locked field or an earlier date, naming the field", async () => {
    const { ds, campaign, input } = await openCampaign();
    const before = JSON.stringify(campaign);
    const changes: Partial<typeof input>[] = [
      { budgetMin: campaign.budgetMin! + 1000 },
      { budgetMax: campaign.budgetMax! + 1000 },
      { platforms: [...campaign.platforms, "youtube"] },
      { deliverableTypes: [...campaign.deliverableTypes, "video"] },
      { nicheIds: [] },
      { targetCountry: "other" },
      { followerMin: campaign.followerMin + 1000 },
      { applicationDeadline: addDays(campaign.applicationDeadline!, -1) },
      { contentDueDate: addDays(campaign.contentDueDate!, -1) },
    ];
    for (const change of changes) {
      expect(await failure(ds.campaigns.update(campaign.id, { ...input, ...change })), Object.keys(change)[0]).toEqual({ code: "invalid_state", field: Object.keys(change)[0] });
    }
    expect(JSON.stringify((await ds.campaigns.get(campaign.id)).campaign)).toBe(before);
  });

  it("a draft still changes freely, and a closed campaign not at all", async () => {
    const { ds, input } = await openCampaign();
    const draft = await ds.campaigns.update("camp-university", { ...input, title: "Any terms", budgetMin: 1000, budgetMax: 2000, platforms: ["youtube"] });
    expect(draft).toMatchObject({ state: "draft", budgetMin: 1000, platforms: ["youtube"] });
    expect(await failure(ds.campaigns.update("camp-eid", input))).toMatchObject({ code: "invalid_state" });
  });
});

describe("publishing a campaign", () => {
  it("needs a verified email and an approved account", async () => {
    const { ds } = setup();
    await ds.session.signInAs("u-karbala-sweets");
    const draft = await ds.campaigns.create({
      title: "Eid sweets box",
      brief: "Open the box on camera.",
      platforms: ["instagram"],
      deliverableTypes: ["reel"],
      budgetMin: 200_000,
      budgetMax: 400_000,
      nicheIds: ["food"],
      targetCountry: "IQ",
      followerMin: 0,
      applicationDeadline: addDays(DEMO_TODAY, 10),
      contentDueDate: addDays(DEMO_TODAY, 20),
    });
    expect(draft.state).toBe("draft");
    expect(await codeOf(ds.campaigns.publish(draft.id))).toBe("review_pending");
    await ds.session.signInAs("u-babil-books");
    expect(await codeOf(ds.campaigns.publish(draft.id))).toBe("not_allowed");
  });

  it("moves only draft to open to closed, and a draft needs every field", async () => {
    const { ds, as } = setup();
    await as("sara");
    expect(await codeOf(ds.campaigns.publish("camp-university"))).toBe("validation");
    expect(await codeOf(ds.campaigns.publish("camp-ramadan"))).toBe("invalid_state");
    expect(await codeOf(ds.campaigns.close("camp-eid"))).toBe("invalid_state");
    expect((await ds.campaigns.close("camp-summer")).state).toBe("closed");
  });
});

describe("deal terms", () => {
  it("editing creates a new version and clears the other side's acceptance", async () => {
    const { ds, as } = setup();
    await as("sara");
    const before = await ds.deals.get("deal-summer-hawre");
    expect(before.terms.version).toBe(2);
    expect(before.terms.acceptedByCreatorAt).not.toBeNull();
    expect(before.terms.acceptedByBrandAt).toBeNull();

    const edited = await ds.deals.editTerms("deal-summer-hawre", {
      deliverables: before.terms.deliverables,
      price: 900_000,
      revisions: 2,
      usageRights: before.terms.usageRights,
      payments: [
        { trigger: "on_start", amount: 450_000, dueDate: "2027-03-20" },
        { trigger: "after_approval", amount: 450_000, dueDate: "2027-05-02" },
      ],
    });
    expect(edited.version).toBe(3);
    expect(edited.editedBy).toBe("brand");
    expect(edited.acceptedByBrandAt).not.toBeNull();
    expect(edited.acceptedByCreatorAt).toBeNull();
    expect(edited.changes.map((c) => c.field)).toEqual(expect.arrayContaining(["price", "revisions"]));

    const versions = await ds.deals.listTermsVersions("deal-summer-hawre");
    expect(versions.map((v) => v.version)).toEqual([3, 2, 1]);
    // The old version keeps what it had: locked or not, a version row is never rewritten.
    expect(versions[1].acceptedByCreatorAt).not.toBeNull();
    expect((await ds.deals.get("deal-summer-hawre")).deal.state).toBe("negotiating");
  });

  it("rejects a schedule that does not add up to the price, and an old version", async () => {
    const { ds, as } = setup();
    await as("sara");
    const { terms } = await ds.deals.get("deal-summer-hawre");
    expect(await codeOf(ds.deals.editTerms("deal-summer-hawre", { ...terms, price: 999_000 }))).toBe("payments_mismatch");
    expect(await codeOf(ds.deals.acceptTerms("deal-summer-hawre", 1))).toBe("stale_version");
  });

  it("when both accept: locked, deal active, deliverables and payments created", async () => {
    const { ds, as, store } = setup();
    await as("sara");
    expect(store.db.deliverables.filter((d) => d.dealId === "deal-summer-hawre")).toHaveLength(0);
    const deal = await ds.deals.acceptTerms("deal-summer-hawre", 2);
    expect(deal.deal.state).toBe("active");
    expect(deal.deal.lockedVersion).toBe(2);
    expect(deal.terms.lockedAt).not.toBeNull();
    expect(deal.deliverables.map((d) => d.state)).toEqual(["todo"]);
    expect(deal.deliverables[0].title).toBe(deal.terms.deliverables[0].title);
    expect(deal.payments.map((p) => p.state)).toEqual(["pending", "pending"]);
    expect(sum(deal.payments.map((p) => p.amount))).toBe(deal.terms.price);
    expect(deal.totals.agreed).toBe(850_000);
    // Locked terms cannot be edited or cancelled away.
    expect(await codeOf(ds.deals.editTerms(deal.deal.id, deal.terms))).toBe("invalid_state");
    expect(await codeOf(ds.deals.cancel(deal.deal.id))).toBe("invalid_state");
    const lines = (await ds.messages.list(deal.deal.id)).messages;
    expect(lines.some((m) => m.system?.event === "terms_locked")).toBe(true);
  });

  it("the Noor Skincare and Ali Eats deal has its three versions", async () => {
    const { ds, as } = setup();
    await as("ali");
    const deal = await ds.deals.get("deal-ramadan-ali");
    expect(deal.versions.map((v) => [v.version, v.editedBy, v.price])).toEqual([
      [3, "creator", 1_500_000],
      [2, "brand", 1_300_000],
      [1, "system", 900_000],
    ]);
    expect(deal.deal.lockedVersion).toBe(3);
    expect(deal.payments.map((p) => [p.amount, p.state])).toEqual([
      [750_000, "confirmed"],
      [750_000, "pending"],
    ]);
    expect(deal.revisionsLeft).toBe(2);
  });
});

describe("deliverables", () => {
  it("only the creator submits and only the brand reviews", async () => {
    const { ds, as } = setup();
    await as("sara");
    expect(await codeOf(ds.deliverables.submit("deal-ramadan-ali-d2", { postUrl: "https://instagram.com/stories/x" }))).toBe("not_allowed");
    await as("ali");
    expect(await codeOf(ds.deliverables.approve("deal-ramadan-ali-d1"))).toBe("not_allowed");
    expect(await codeOf(ds.deliverables.submit("deal-ramadan-ali-d2", { postUrl: "not a link" }))).toBe("validation");
  });

  it("THE-19: a waiting submission can be replaced without using a revision, and the deal page says what each side may do", async () => {
    const { ds, as } = setup();
    await as("ali");
    const before = await ds.deals.get("deal-ramadan-ali");
    const waiting = before.deliverables.find((d) => d.id === "deal-ramadan-ali-d1")!;
    expect(waiting.state).toBe("submitted");
    expect(waiting.can).toEqual({ submit: true, approve: false, requestChanges: false });
    expect((await ds.deliverables.submit(waiting.id, { postUrl: "https://instagram.com/reel/replaced" })).postUrl).toBe("https://instagram.com/reel/replaced");
    expect((await ds.deals.get("deal-ramadan-ali")).revisionsLeft).toBe(before.revisionsLeft);
    await as("sara");
    const forBrand = (await ds.deals.get("deal-ramadan-ali")).deliverables.find((d) => d.id === waiting.id)!;
    expect(forBrand.can).toEqual({ submit: false, approve: true, requestChanges: true });
    expect(forBrand.daysLate).toBeGreaterThanOrEqual(0);
    await ds.deliverables.approve(waiting.id);
    await as("ali");
    expect(await codeOf(ds.deliverables.submit(waiting.id, { postUrl: "https://instagram.com/reel/again" }))).toBe("invalid_state");
  });

  it("change requests stop at the agreed revision count", async () => {
    const { ds, as } = setup();
    const resubmit = async () => {
      await as("ali");
      await ds.deliverables.submit("deal-ramadan-ali-d1", { postUrl: "https://instagram.com/reel/C4xRamadanRoutine2" });
      await as("sara");
    };
    await as("sara");
    expect(await codeOf(ds.deliverables.requestChanges("deal-ramadan-ali-d1", " "))).toBe("note_required");
    expect((await ds.deliverables.requestChanges("deal-ramadan-ali-d1", "Show the bottle sooner.")).state).toBe("changes_requested");
    expect((await ds.deals.get("deal-ramadan-ali")).deal.state).toBe("active");
    await resubmit();
    expect((await ds.deals.get("deal-ramadan-ali")).deal.state).toBe("in_review");
    await ds.deliverables.requestChanges("deal-ramadan-ali-d1", "Shorter intro.");
    expect((await ds.deals.get("deal-ramadan-ali")).revisionsLeft).toBe(0);
    await resubmit();
    expect(await codeOf(ds.deliverables.requestChanges("deal-ramadan-ali-d1", "One more."))).toBe("revisions_exhausted");
    expect((await ds.deliverables.approve("deal-ramadan-ali-d1")).state).toBe("approved");
  });
});

describe("payments", () => {
  it("only the brand marks paid and only the creator confirms", async () => {
    const { ds, as } = setup();
    await as("ali");
    expect(await codeOf(ds.payments.markPaid("deal-ramadan-ali-p2"))).toBe("not_allowed");
    expect(await codeOf(ds.payments.confirm("deal-ramadan-ali-p2"))).toBe("invalid_state");
    await as("sara");
    const marked = await ds.payments.markPaid("deal-ramadan-ali-p2", { reference: "ZC-49001" });
    expect(marked).toMatchObject({ state: "marked_paid", reference: "ZC-49001" });
    expect(await codeOf(ds.payments.confirm("deal-ramadan-ali-p2"))).toBe("not_allowed");
    expect(await codeOf(ds.payments.markPaid("deal-ramadan-ali-p2"))).toBe("invalid_state");
    await as("ali");
    expect((await ds.payments.confirm("deal-ramadan-ali-p2")).state).toBe("confirmed");
  });

  it("overdue is worked out from DEMO_NOW, never stored", async () => {
    const { ds, as, store } = setup();
    const stored = store.db.payments.find((p) => p.id === "deal-eid-zainab-p2")!;
    expect(stored.state).toBe("pending");
    expect(store.db.payments.some((p) => p.state === "overdue")).toBe(false);
    await as("sara");
    const row = async () => (await ds.payments.list()).rows.find((r) => r.payment.id === stored.id)!;
    expect((await row()).payment.state).toBe("overdue");
    expect((await row()).daysOverdue).toBe(3);
    // Due today is not late yet; due yesterday is.
    stored.dueDate = DEMO_TODAY;
    expect((await row()).payment.state).toBe("pending");
    expect((await ds.payments.list()).totals.overdue).toBe(0);
    stored.dueDate = addDays(DEMO_TODAY, -1);
    expect((await row()).payment.state).toBe("overdue");
    expect((await row()).daysOverdue).toBe(1);
    // An overdue payment can still be marked paid.
    expect((await ds.payments.markPaid(stored.id)).state).toBe("marked_paid");
  });

  it("THE-20: the brand takes a marked payment back until the creator confirms; the reference and receipt go with it", async () => {
    const { ds, as } = setup();
    await as("sara");
    expect(await codeOf(ds.payments.unmark("deal-ramadan-ali-p2"))).toBe("invalid_state");
    const marked = await ds.payments.markPaid("deal-ramadan-ali-p2", { reference: "ZC-49001" });
    expect(marked.can).toEqual({ markPaid: false, unmark: true, confirm: false, reportNotReceived: false });
    await as("ali");
    expect(await codeOf(ds.payments.unmark("deal-ramadan-ali-p2"))).toBe("not_allowed");
    await as("sara");
    expect(await ds.payments.unmark("deal-ramadan-ali-p2")).toMatchObject({ state: "pending", reference: null, receipt: null, markedPaidAt: null, autoConfirmsOn: null });
    expect(await codeOf(ds.payments.unmark("deal-ramadan-ali-p1"))).toBe("invalid_state");
  });

  it("THE-20: the creator reports a marked payment as not received with a note, which the brand reads until it marks the payment paid again", async () => {
    const { ds, as } = setup();
    await as("sara");
    await ds.payments.markPaid("deal-ramadan-ali-p2", { reference: "ZC-49001" });
    expect(await codeOf(ds.payments.reportNotReceived("deal-ramadan-ali-p2", "Nothing"))).toBe("not_allowed");
    await as("ali");
    expect(await codeOf(ds.payments.reportNotReceived("deal-ramadan-ali-p2", "  "))).toBe("validation");
    expect(await codeOf(ds.payments.reportNotReceived("deal-ramadan-ali-p2", "x".repeat(501)))).toBe("validation");
    const reported = await ds.payments.reportNotReceived("deal-ramadan-ali-p2", " Nothing arrived ");
    expect(reported).toMatchObject({ state: "pending", notReceivedNote: "Nothing arrived", reference: null, markedPaidAt: null });
    expect(await codeOf(ds.payments.reportNotReceived("deal-ramadan-ali-p2", "Again"))).toBe("invalid_state");
    await as("sara");
    const seen = (await ds.deals.get("deal-ramadan-ali")).payments[1];
    expect(seen).toMatchObject({ notReceivedNote: "Nothing arrived", can: { markPaid: true } });
    expect((await ds.payments.markPaid("deal-ramadan-ali-p2")).notReceivedNote).toBeNull();
  });

  it("THE-20: a marked payment says when it confirms itself, 14 days after the day it was marked, and what each side may do", async () => {
    const { ds, as } = setup();
    await as("sara");
    const marked = await ds.payments.markPaid("deal-ramadan-ali-p2");
    expect(marked.autoConfirmsOn).toBe(addDays(DEMO_TODAY, 14));
    await as("ali");
    const mine = (await ds.deals.get("deal-ramadan-ali")).payments;
    expect(mine[1]).toMatchObject({ autoConfirmsOn: addDays(DEMO_TODAY, 14), can: { markPaid: false, unmark: false, confirm: true, reportNotReceived: true } });
    expect(mine[0]).toMatchObject({ state: "confirmed", autoConfirmsOn: null, can: { markPaid: false, unmark: false, confirm: false, reportNotReceived: false } });
    await as("admin");
    const row = (await ds.payments.list("marked_paid")).rows.find((r) => r.payment.id === "deal-ramadan-ali-p2")!;
    expect(row.payment.can).toEqual({ markPaid: false, unmark: false, confirm: false, reportNotReceived: false });
  });

  it("THE-20 PY-07: the CSV holds the listed rows under the API's header, with a byte order mark", async () => {
    const { ds, as } = setup();
    await as("sara");
    const { rows } = await ds.payments.list("confirmed");
    const file = await ds.payments.exportCsv("confirmed");
    expect(file.name).toBe(`wasla-payments-${DEMO_TODAY}.csv`);
    const bytes = new Uint8Array(await file.blob.arrayBuffer());
    expect([...bytes.slice(0, 3)]).toEqual([0xef, 0xbb, 0xbf]);
    const lines = new TextDecoder().decode(bytes.slice(3)).trimEnd().split("\r\n");
    expect(lines[0]).toBe("campaign,brand,creator,payment,of,amount,currency,due_date,state,days_overdue,reference,marked_paid_at,confirmed_at,deal_id,payment_id");
    expect(lines).toHaveLength(rows.length + 1);
    expect(lines[1].endsWith(`,${rows[0].deal.id},${rows[0].payment.id}`)).toBe(true);
    expect(paymentsCsv([{ ...rows[0], payment: { ...rows[0].payment, reference: '=1+1, "x"' } }])).toContain(`,"'=1+1, ""x""",`);
  });

  it("all four states are in the seed as a brand sees them", async () => {
    const { ds, as } = setup();
    await as("sara");
    const states = new Set((await ds.payments.list()).rows.map((r) => r.payment.state));
    expect([...states].sort()).toEqual(["confirmed", "marked_paid", "overdue", "pending"]);
    expect((await ds.payments.list("overdue")).rows).toHaveLength(1);
  });
});

describe("a deal completes", () => {
  it("when every deliverable is approved and every payment confirmed, not before", async () => {
    const { ds, as } = setup();
    const state = async () => (await ds.deals.get("deal-ramadan-ali")).deal.state;
    await as("sara");
    await ds.deliverables.approve("deal-ramadan-ali-d1");
    expect(await state()).toBe("active");
    await as("ali");
    await ds.deliverables.submit("deal-ramadan-ali-d2", { postUrl: "https://instagram.com/stories/alieats.iq/1" });
    expect(await state()).toBe("in_review");
    await as("sara");
    await ds.deliverables.approve("deal-ramadan-ali-d2");
    await ds.payments.markPaid("deal-ramadan-ali-p2");
    expect(await state()).toBe("active");
    await as("ali");
    await ds.payments.confirm("deal-ramadan-ali-p2");
    expect(await state()).toBe("completed");
    const deal = await ds.deals.get("deal-ramadan-ali");
    expect(deal.deal.completedAt).not.toBeNull();
    expect(deal.totals).toMatchObject({ confirmed: 1_500_000, outstanding: 0 });
    expect(deal.history.some((h) => h.entity === "deal" && h.to === "completed")).toBe(true);
  });

  it("and a closed campaign completes with its last deal", async () => {
    const { ds, as, store } = setup();
    const eid = () => store.db.campaigns.find((c) => c.id === "camp-eid")!.state;
    await as("sara");
    await ds.payments.markPaid("deal-eid-zainab-p2");
    await ds.payments.markPaid("deal-eid-zainab-p3");
    await ds.session.signInAs("u-zainab-style");
    await ds.payments.confirm("deal-eid-zainab-p2");
    await ds.payments.confirm("deal-eid-zainab-p3");
    expect(eid()).toBe("closed");
    await ds.session.signInAs("u-lana-beauty");
    await ds.payments.confirm("deal-eid-lana-p2");
    expect(eid()).toBe("completed");
  });
});

describe("a deal's thread (THE-21, FR-23)", () => {
  it("opens with the creator's pitch and price, or with the accepted invitation", async () => {
    const { ds, as, store } = setup();
    await as("ali");
    const { messages } = await ds.messages.list("deal-ramadan-ali", { limit: 100 });
    const application = store.db.applications.find((a) => a.id === store.db.deals.find((d) => d.id === "deal-ramadan-ali")!.applicationId)!;
    expect(messages[0].system).toEqual({
      event: "deal_created",
      params: { source: application.origin, actor: "Ali Eats", amount: application.proposedPrice, ...(application.origin === "application" ? { pitch: application.pitch } : {}) },
    });
    for (const deal of store.db.deals) {
      const opening = store.db.messages.filter((m) => m.dealId === deal.id && m.system?.event === "deal_created");
      expect(opening).toHaveLength(1);
      const from = store.db.applications.find((a) => a.id === deal.applicationId)!;
      expect(opening[0].system!.params.source).toBe(from.origin);
      expect("pitch" in opening[0].system!.params).toBe(from.origin === "application" && from.pitch !== "");
    }
  });

  it("is read in pages that go backwards from the newest, oldest first", async () => {
    const { ds, as } = setup();
    await as("ali");
    const all = (await ds.messages.list("deal-ramadan-ali", { limit: 100 })).messages;
    expect(all.length).toBeGreaterThan(4);
    const newest = await ds.messages.list("deal-ramadan-ali", { limit: 2 });
    expect(newest).toEqual({ messages: all.slice(-2), hasMore: true });
    const earlier = await ds.messages.list("deal-ramadan-ali", { limit: 2, before: newest.messages[0].id });
    expect(earlier.messages).toEqual(all.slice(-4, -2));
    expect((await ds.messages.list("deal-ramadan-ali", { before: all[1].id })).hasMore).toBe(false);
    expect(await codeOf(ds.messages.list("deal-ramadan-ali", { before: "msg-nowhere" }))).toBe("validation");
  });

  it("counts what the other side wrote as unread, never your own, until the thread is read", async () => {
    const { ds, as } = setup();
    await as("sara");
    expect(await ds.messages.unreadTotal()).toBe(0);
    await ds.messages.send("deal-ramadan-ali", { body: "Mine does not count for me" });
    expect((await ds.deals.get("deal-ramadan-ali")).unreadMessages).toBe(0);

    await as("ali");
    expect((await ds.deals.get("deal-ramadan-ali")).unreadMessages).toBe(1);
    expect((await ds.deals.list()).rows.find((row) => row.deal.id === "deal-ramadan-ali")!.unreadMessages).toBe(1);
    expect(await ds.messages.unreadTotal()).toBe(1);
    await ds.messages.send("deal-ramadan-ali", { body: "Thanks" });
    await ds.messages.send("deal-sufra-ali", { body: "Hello Sufra" });
    await ds.messages.list("deal-ramadan-ali");
    expect(await ds.messages.unreadTotal()).toBe(0);

    await as("sara");
    expect(await ds.messages.unreadTotal()).toBe(1);
    await as("admin");
    expect(await ds.messages.unreadTotal()).toBe(0);
    expect((await ds.deals.list()).rows.every((row) => row.unreadMessages === 0)).toBe(true);
  });

  it("a line your side caused is not unread for you but is for the other side; a line nobody caused counts for both; the opening line for nobody", async () => {
    const { ds, as, store } = setup();
    const unread = async (who: string, dealId: string) => {
      await as(who);
      return (await ds.deals.get(dealId)).unreadMessages;
    };
    await as("sara");
    const { terms } = await ds.deals.get("deal-summer-hawre");
    await ds.deals.editTerms("deal-summer-hawre", { ...terms, revisions: terms.revisions + 1 });
    expect(await unread("sara", "deal-summer-hawre")).toBe(0);
    expect(await unread("u-hawre-kitchen", "deal-summer-hawre")).toBe(1);

    // Accepting writes the creator's line and, with both sides in, the line nobody caused.
    await ds.deals.acceptTerms("deal-summer-hawre", terms.version + 1);
    expect(store.db.messages.filter((m) => m.dealId === "deal-summer-hawre").slice(-2).map((m) => [m.system?.event, m.authorParty])).toEqual([
      ["terms_accepted", "creator"],
      ["terms_locked", null],
    ]);
    expect(await unread("u-hawre-kitchen", "deal-summer-hawre")).toBe(2);
    expect(await unread("sara", "deal-summer-hawre")).toBe(2);

    store.db.messages.find((m) => m.dealId === "deal-winter-ali" && m.system?.event === "deal_created")!.createdAt = "2099-01-01T00:00:00+03:00";
    expect(await unread("sara", "deal-winter-ali")).toBe(0);
    expect(await unread("ali", "deal-winter-ali")).toBe(0);
  });

  it("is written in only while the deal is negotiating, active or in review, with up to 5 JPG, PNG or PDF files and 2,000 characters", async () => {
    const { ds, as, store } = setup();
    await as("ali");
    const file = (name: string, contentType = "image/png") => ({ id: name, name, contentType, size: 1000, url: "/x" });
    expect(await codeOf(ds.messages.send("deal-ramadan-ali", { body: "" }))).toBe("validation");
    expect(await codeOf(ds.messages.send("deal-ramadan-ali", { body: "x".repeat(2001) }))).toBe("validation");
    expect(await codeOf(ds.messages.send("deal-ramadan-ali", { body: "Six", attachments: [1, 2, 3, 4, 5, 6].map((n) => file(`f-${n}`)) }))).toBe("validation");
    expect(await codeOf(ds.messages.send("deal-ramadan-ali", { body: "A clip", attachments: [file("clip.mp4", "video/mp4")] }))).toBe("file_type_not_allowed");
    const sent = await ds.messages.send("deal-ramadan-ali", { body: "", attachments: [file("brief.pdf", "application/pdf")] });
    expect(sent.attachments).toHaveLength(1);

    expect((await ds.deals.get("deal-winter-ali")).can.sendMessage).toBe(false);
    expect(await codeOf(ds.messages.send("deal-winter-ali", { body: "After the end" }))).toBe("invalid_state");
    // FR-24: a disputed deal's two sides keep writing; a cancelled deal's thread is closed.
    store.db.deals.find((d) => d.id === "deal-ramadan-ali")!.state = "disputed";
    expect((await ds.deals.get("deal-ramadan-ali")).can.sendMessage).toBe(true);
    expect((await ds.messages.send("deal-ramadan-ali", { body: "While disputed" })).body).toBe("While disputed");
    store.db.deals.find((d) => d.id === "deal-ramadan-ali")!.state = "cancelled";
    expect((await ds.deals.get("deal-ramadan-ali")).can.sendMessage).toBe(false);
    expect(await codeOf(ds.messages.send("deal-ramadan-ali", { body: "Too late" }))).toBe("invalid_state");
    expect((await ds.messages.list("deal-ramadan-ali")).messages.length).toBeGreaterThan(0);
  });

  it("gets a line when a payment is taken back or reported as not received", async () => {
    const { ds, as, store } = setup();
    const pending = store.db.payments.find((p) => p.dealId === "deal-ramadan-ali" && p.state === "pending")!;
    const events = () => store.db.messages.filter((m) => m.dealId === "deal-ramadan-ali" && m.kind === "system").map((m) => m.system!.event).slice(-2);
    await as("sara");
    await ds.payments.markPaid(pending.id);
    await ds.payments.unmark(pending.id);
    expect(events()).toEqual(["payment_marked_paid", "payment_unmarked"]);
    await ds.payments.markPaid(pending.id);
    await as("ali");
    await ds.payments.reportNotReceived(pending.id, "Nothing arrived");
    expect(events()).toEqual(["payment_marked_paid", "payment_not_received"]);
    expect(store.db.messages.at(-1)!.system!.params).toEqual({ actor: "Ali Eats", amount: pending.amount, sequence: pending.sequence });
  });

  it("is read by an admin only while the deal is disputed (FR-03)", async () => {
    const { ds, as, store } = setup();
    await as("admin");
    expect(await codeOf(ds.messages.list("deal-ramadan-ali"))).toBe("deal_not_found");
    store.db.deals.find((d) => d.id === "deal-ramadan-ali")!.state = "disputed";
    expect((await ds.messages.list("deal-ramadan-ali")).messages.length).toBeGreaterThan(0);
    expect(await codeOf(ds.messages.send("deal-ramadan-ali", { body: "From the admin" }))).toBe("not_allowed");
  });
});

describe("who can see what", () => {
  it("a brand cannot read another brand's deals, messages, drafts or applicants", async () => {
    const { ds } = setup();
    await ds.session.signInAs("u-sufra");
    expect(await codeOf(ds.deals.get("deal-ramadan-ali"))).toBe("not_allowed");
    expect(await codeOf(ds.deals.listTermsVersions("deal-ramadan-ali"))).toBe("not_allowed");
    expect(await codeOf(ds.messages.list("deal-ramadan-ali"))).toBe("not_allowed");
    expect(await codeOf(ds.messages.send("deal-ramadan-ali", { body: "hello" }))).toBe("not_allowed");
    expect(await codeOf(ds.payments.markPaid("deal-ramadan-ali-p2"))).toBe("not_allowed");
    expect(await codeOf(ds.campaigns.get("camp-university"))).toBe("not_found");
    expect(await codeOf(ds.applications.listForCampaign("camp-ramadan"))).toBe("not_allowed");
    expect(await codeOf(ds.reports.campaign("camp-eid"))).toBe("not_allowed");
    const deals = await ds.deals.list();
    expect(deals.rows.length).toBeGreaterThan(0);
    expect(deals.rows.every((row) => row.brand.name === "Sufra")).toBe(true);
    expect((await ds.payments.list()).rows.every((row) => row.brand.name === "Sufra")).toBe(true);
  });

  it("a creator sees only their own deals; an admin sees all", async () => {
    const { ds, as, store } = setup();
    await ds.session.signInAs("u-zainab-style");
    expect(await codeOf(ds.deals.get("deal-ramadan-ali"))).toBe("not_allowed");
    expect(await codeOf(ds.admin.overview())).toBe("not_allowed");
    await as("admin");
    expect((await ds.deals.get("deal-ramadan-ali")).viewerParty).toBeNull();
    expect(await ds.admin.listDeals()).toHaveLength(store.db.deals.length);
  });

  it("nothing works signed out, and a suspended user cannot sign in", async () => {
    const { ds } = setup();
    expect(await codeOf(ds.deals.list())).toBe("not_signed_in");
    expect(await codeOf(ds.session.signInWithEmail("deals@example.net"))).toBe("account_suspended");
    expect(await codeOf(ds.session.signInWithEmail("nobody@example.com"))).toBe("wrong_credentials");
    expect(await ds.session.currentUser()).toBeNull();
  });
});

describe("admin", () => {
  it("suspending signs the user out and hides them; lifting brings them back", async () => {
    const { ds, as } = setup();
    await as("admin");
    expect((await ds.admin.suspendUser("u-lana-beauty")).user.status).toBe("suspended");
    expect(await codeOf(ds.session.signInAs("u-lana-beauty"))).toBe("account_suspended");
    await as("sara");
    expect((await ds.creators.search({ pageSize: 100 })).items.some((c) => c.displayName === "Lana Beauty")).toBe(false);
    await as("admin");
    expect((await ds.admin.liftSuspension("u-lana-beauty")).user.status).toBe("active");
    expect((await ds.session.signInAs("u-lana-beauty")).status).toBe("active");
  });

  it("settles a dispute and tells both sides", async () => {
    const { ds, as, store } = setup();
    await as("admin");
    expect(await codeOf(ds.admin.settleDispute("deal-winter-mariam", { outcome: "return_to_active", note: "" }))).toBe("note_required");
    const deal = await ds.admin.settleDispute("deal-winter-mariam", { outcome: "return_to_active", note: "Brand to resend to the right wallet." });
    expect(deal.deal.state).toBe("active");
    expect(deal.deal.dispute).toMatchObject({ outcome: "return_to_active" });
    const told = store.db.notifications.filter((n) => n.kind === "dispute_settled").map((n) => n.userId);
    expect(told.sort()).toEqual(["u-mariam-routine", "u-noor-skincare"]);
    expect(await codeOf(ds.admin.settleDispute("deal-winter-mariam", { outcome: "cancel", note: "again" }))).toBe("invalid_state");
  });

  it("either side can raise a dispute, which flags the deal for the admin", async () => {
    const { ds, as, store } = setup();
    await as("ali");
    const deal = await ds.deals.raiseDispute("deal-ramadan-ali", "The product never arrived.");
    expect(deal.deal.state).toBe("disputed");
    expect(deal.nextStep).toBe("with_admin");
    expect(store.db.notifications.some((n) => n.userId === "u-admin" && n.kind === "dispute_raised" && n.dealId === deal.deal.id)).toBe(true);
    expect(await codeOf(ds.deliverables.submit("deal-ramadan-ali-d2", { postUrl: "https://instagram.com/x/y" }))).toBe("invalid_state");
  });

  it("a dispute needs a running deal and a reason of 20 to 1,000 characters (FR-24)", async () => {
    const { ds, as, store } = setup();
    await as("ali");
    expect(await codeOf(ds.deals.raiseDispute("deal-ramadan-ali", "Too short"))).toBe("validation");
    expect(await codeOf(ds.deals.raiseDispute("deal-ramadan-ali", "x".repeat(1001)))).toBe("validation");
    expect((await ds.deals.get("deal-ramadan-ali")).can.raiseDispute).toBe(true);
    const negotiating = store.db.deals.find((d) => d.state === "negotiating")!;
    await ds.session.signInAs(store.db.users.find((u) => u.creatorId === negotiating.creatorId)!.id);
    expect((await ds.deals.get(negotiating.id)).can.raiseDispute).toBe(false);
    expect(await codeOf(ds.deals.raiseDispute(negotiating.id, "The product never arrived."))).toBe("invalid_state");
  });

  it("only the side that raised a dispute takes it back, and the deal returns to its state (FR-24)", async () => {
    const { ds, as, store } = setup();
    await as("ali");
    const before = store.db.deals.find((d) => d.id === "deal-ramadan-ali")!.state;
    const raised = await ds.deals.raiseDispute("deal-ramadan-ali", "The product never arrived.");
    expect(raised.can).toMatchObject({ withdrawDispute: true, raiseDispute: false, settleDispute: false });
    await as("sara");
    expect((await ds.deals.get("deal-ramadan-ali")).can.withdrawDispute).toBe(false);
    expect(await codeOf(ds.deals.withdrawDispute("deal-ramadan-ali"))).toBe("not_allowed");
    await as("ali");
    const back = await ds.deals.withdrawDispute("deal-ramadan-ali");
    expect(back.deal.state).toBe(before);
    expect(back.deal.dispute).toMatchObject({ outcome: "withdrawn" });
    expect(back.can).toMatchObject({ withdrawDispute: false, raiseDispute: true });
    expect(store.db.messages.at(-1)!.system!.event).toBe("dispute_withdrawn");
    expect(store.db.notifications.filter((n) => n.kind === "dispute_withdrawn").map((n) => n.userId).sort()).toEqual(["u-admin", "u-noor-skincare"].sort());
    expect(await codeOf(ds.deals.withdrawDispute("deal-ramadan-ali"))).toBe("invalid_state");
  });

  it("settling as completed or cancelled closes each payment not yet confirmed, and it leaves the totals (FR-24)", async () => {
    const { ds, as, store } = setup();
    await as("admin");
    expect((await ds.admin.getDeal("deal-winter-mariam")).can.settleDispute).toBe(true);
    const open = store.db.payments.filter((p) => p.dealId === "deal-winter-mariam" && p.state !== "confirmed");
    expect(open.length).toBeGreaterThan(0);
    const deal = await ds.admin.settleDispute("deal-winter-mariam", { outcome: "complete", note: "Closed as it stands." });
    expect(deal.deal.state).toBe("completed");
    expect(deal.can.settleDispute).toBe(false);
    for (const payment of deal.payments.filter((p) => open.some((o) => o.id === p.id))) {
      expect(payment.closedByAdminAt).not.toBeNull();
      expect(payment.state).not.toBe("overdue");
      expect(payment.can).toEqual({ markPaid: false, unmark: false, confirm: false, reportNotReceived: false });
    }
    expect(deal.totals).toMatchObject({ owed: 0, markedPaid: 0, outstanding: 0, overdue: 0 });
  });

  it("an admin closes an open campaign with a note the brand reads (FR-09)", async () => {
    const { ds, as, store } = setup();
    const open = store.db.campaigns.find((c) => c.state === "open")!;
    await as("sara");
    expect(await codeOf(ds.admin.closeCampaign(open.id, "Not allowed"))).toBe("not_allowed");
    await as("admin");
    expect(await codeOf(ds.admin.closeCampaign(open.id, "  "))).toBe("note_required");
    const closed = await ds.admin.closeCampaign(open.id, "The brief asks for ID numbers.");
    expect(closed).toMatchObject({ state: "closed", closingNote: "The brief asks for ID numbers." });
    const notice = store.db.notifications.find((n) => n.kind === "campaign_closed_by_admin")!;
    expect(notice).toMatchObject({ userId: store.db.users.find((u) => u.brandId === open.brandId)!.id, detail: "The brief asks for ID numbers.", campaignId: open.id });
    expect(await codeOf(ds.admin.closeCampaign(open.id, "Again"))).toBe("invalid_state");
  });

  it("the admin's deals are searched by text, and a deal's history is read oldest first (PRD AD2)", async () => {
    const { ds, as } = setup();
    await as("admin");
    const all = await ds.admin.listDeals();
    const name = all[0].creator.displayName;
    const found = await ds.admin.listDeals({ text: `  ${name.toUpperCase()} ` });
    expect(found.length).toBeGreaterThan(0);
    expect(found.every((row) => row.creator.displayName === name)).toBe(true);
    expect(await ds.admin.listDeals({ text: "no deal has this" })).toEqual([]);
    const history = await ds.admin.history("deal", all[0].deal.id);
    expect(history.length).toBeGreaterThan(0);
    expect(history.map((row) => row.at)).toEqual(history.map((row) => row.at).sort());
    expect(await ds.admin.history("campaign", "camp-ramadan")).toEqual([]);
  });
});

describe("accounts and settings", () => {
  it("sign-up makes an unverified account in review with a document to check", async () => {
    const { ds, as } = setup();
    const user = await ds.session.signUp({ email: "New@Example.com", password: "long-enough", role: "CREATOR", displayName: "New Creator" });
    expect(user).toMatchObject({ email: "new@example.com", emailVerified: false, reviewStatus: "pending", status: "active" });
    expect((await ds.session.currentUser())?.id).toBe(user.id);
    expect((await ds.profiles.myDocument())?.decision).toBe("pending");
    expect(await codeOf(ds.session.signUp({ email: "new@example.com", password: "long-enough", role: "BRAND", displayName: "Copy" }))).toBe("email_taken");
    await as("admin");
    expect((await ds.admin.listUsers({ status: "needs_review", pageSize: 50 })).items.some((row) => row.user.id === user.id)).toBe(true);
  });

  it("a new email waits as pending until it is confirmed; the old one stays until then (THE-38)", async () => {
    const { ds, as } = setup();
    await as("ali");
    const before = (await ds.session.currentUser())!.email;
    expect(await codeOf(ds.settings.changeEmail({ email: "ali.new@example.com", password: "" }))).toBe("wrong_credentials");
    expect(await codeOf(ds.settings.confirmEmailChange("demo"))).toBe("invalid_token");
    const asked = await ds.settings.changeEmail({ email: " Ali.New@example.com ", password: "demo-password" });
    expect(asked).toMatchObject({ email: before, pendingEmail: "ali.new@example.com" });
    const confirmed = await ds.settings.confirmEmailChange("demo");
    expect(confirmed).toMatchObject({ email: "ali.new@example.com", pendingEmail: null, emailVerified: true });
  });

  it("an account with a deal still open cannot be deleted; one without can", async () => {
    const { ds, as } = setup();
    await as("ali");
    expect((await ds.settings.deletePreview()).activeDeals).toBeGreaterThan(0);
    expect(await codeOf(ds.settings.deleteAccount("demo-password"))).toBe("active_deals");
    await ds.session.signInAs("u-dana-notes");
    expect(await codeOf(ds.settings.deleteAccount(""))).toBe("wrong_credentials");
    expect((await ds.settings.deletePreview()).activeDeals).toBe(0);
    await ds.settings.deleteAccount("demo-password");
    expect(await ds.session.currentUser()).toBeNull();
    expect(await codeOf(ds.session.signInWithEmail("dana@example.com"))).toBe("wrong_credentials");
  });

  it("notifications: unread count, mark one, mark all", async () => {
    const { ds, as } = setup();
    await as("sara");
    expect(await ds.notifications.unreadCount()).toBe(3);
    const { items } = await ds.notifications.list();
    await ds.notifications.markRead(items.find((n) => !n.readAt)!.id);
    expect(await ds.notifications.unreadCount()).toBe(2);
    await ds.notifications.markAllRead();
    expect(await ds.notifications.unreadCount()).toBe(0);
  });

  it("a creator profile keeps 1 to 3 niches and a rate card", async () => {
    const { ds, as } = setup();
    await as("ali");
    const view = await ds.profiles.getCreator();
    expect(view.verified).toBe(true);
    expect(view.completeness.percent).toBe(80);
    expect(view.accounts.find((a) => a.platform === "tiktok")).toMatchObject({ ageDays: 8, stale: true });
    const input = { ...view.profile, nicheIds: ["food", "restaurants", "street_food", "travel"] };
    expect(await codeOf(ds.profiles.updateCreator(input))).toBe("validation");
    const rate = await ds.profiles.addRateCard({ platform: "youtube", format: "video", price: 900_000 });
    expect((await ds.profiles.getCreator()).completeness.percent).toBe(100);
    await ds.profiles.removeRateCard(rate.id);
    const tiktok = view.accounts.find((a) => a.platform === "tiktok")!;
    // The demo has no platform sign-in to leave for: both answer with the account itself.
    expect(await ds.social.reconnect(tiktok.id)).toMatchObject({ stale: false });
    expect(await ds.social.connect("youtube", "AliEats")).toMatchObject({ status: "connected" });
    expect((await ds.social.platforms()).map((option) => option.platform)).toEqual(["instagram", "tiktok", "youtube"]);
    expect(await codeOf(ds.social.connect("youtube"))).toBe("invalid_state");
  });

  it("changes stay inside one store and reset brings the seed back", async () => {
    const { ds, as, store } = setup();
    await as("sara");
    await ds.creators.save("c-hassan-grills");
    expect(await ds.creators.listSaved()).toHaveLength(8);
    store.reset();
    expect(await ds.session.currentUser()).toBeNull();
    await as("sara");
    expect(await ds.creators.listSaved()).toHaveLength(7);
  });
});

describe("what the pages read", () => {
  it("a creator card carries the public handle, or null when the page is off", async () => {
    const { ds, as, store } = setup();
    await as("sara");
    const all = await ds.creators.search({ pageSize: 100 });
    const ali = all.items.find((card) => card.id === "c-ali-eats")!;
    expect(ali.publicHandle).toBe("alieats");
    store.db.creators.find((c) => c.id === "c-ali-eats")!.publicProfileEnabled = false;
    const again = await ds.creators.search({ pageSize: 100 });
    expect(again.items.find((card) => card.id === "c-ali-eats")!.publicHandle).toBeNull();
    const applicants = await ds.applications.listForCampaign("camp-ramadan");
    for (const row of applicants.items) expect(row.creator.publicHandle === null || typeof row.creator.publicHandle === "string").toBe(true);
  });

  it("deal rows name the two accounts, and an admin can read one user", async () => {
    const { ds, as } = setup();
    await as("admin");
    const deal = await ds.admin.getDeal("deal-ramadan-ali");
    expect(deal.brand.userId).toBe("u-noor-skincare");
    expect(deal.creator.userId).toBe("u-ali-eats");
    const row = await ds.admin.getUser("u-rawan-vlogs");
    expect(row.name).toBe("Rawan Vlogs");
    expect(row.user.reviewStatus).toBe("pending");
    expect(row.document?.kind).toBe("NATIONAL_ID");
    const listed = (await ds.admin.listUsers({ pageSize: 1000 })).items.find((item) => item.user.id === "u-rawan-vlogs");
    expect(row).toEqual(listed);
    expect(await codeOf(ds.admin.getUser("u-nobody"))).toBe("not_found");
    await as("sara");
    expect(await codeOf(ds.admin.getUser("u-rawan-vlogs"))).toBe("not_allowed");
  });

  it("attention items and notices carry the translated campaign title and brand name", async () => {
    const { ds, as } = setup();
    await as("sara");
    const brand = await ds.dashboards.brand();
    const review = brand.attention.find((item) => item.kind === "review_deliverable" && item.dealId === "deal-ramadan-ali")!;
    expect(review.campaign?.text).toBe("Ramadan skincare launch");
    expect(review.campaignTitle).toBe(review.campaign?.text);
    expect(review.campaign?.i18n?.ar?.text).toBeTruthy();
    expect(textOf(review.campaign!, "text", "ar")).not.toBe("Ramadan skincare launch");
    expect(textOf(review.campaign!, "text", "en")).toBe("Ramadan skincare launch");
    expect(review.actor?.text).toBe("Ali Eats");
    for (const item of brand.attention) {
      expect(item.actor?.text ?? null).toBe(item.actorName);
      expect(item.campaign?.text ?? null).toBe(item.campaignTitle);
    }
    const notices = await ds.notifications.list({ pageSize: 100 });
    const submitted = notices.items.find((n) => n.kind === "deliverable_submitted")!;
    expect(textOf(submitted.campaign!, "text", "ar")).toBe(textOf(review.campaign!, "text", "ar"));
    expect(submitted.actor).toEqual({ text: "Ali Eats" });

    await as("ali");
    const creator = await ds.dashboards.creator();
    const confirm = creator.attention.find((item) => item.kind === "confirm_payment")!;
    expect(confirm.actor?.text).toBe(confirm.actorName);
    expect(creator.stats.invitationFromBrand?.text ?? null).toBe(creator.stats.invitationFrom);
    expect(textOf(creator.stats.invitationFromBrand!, "text", "ar")).toBe("بيت الشاي البغدادي");
    const mine = await ds.notifications.list({ pageSize: 100 });
    const fromNoor = mine.items.find((n) => n.actorName === "Noor Skincare")!;
    expect(textOf(fromNoor.actor!, "text", "ckb")).toBe("نوور بۆ چاودێری پێست");
    // What is stored stays as written: the translations are added on the way out.
    expect(fromNoor.actorName).toBe("Noor Skincare");
  });

  it("a creator who was rejected on a campaign is not offered it again", async () => {
    const { ds, as } = setup();
    await as("sara");
    const rejected = await ds.profiles.getCreator("c-karwan-laughs");
    expect(rejected.viewer?.invitedCampaignIds).not.toContain("camp-ramadan");
    expect(rejected.viewer?.unavailableCampaignIds).toContain("camp-ramadan");
    expect(await codeOf(ds.applications.invite("camp-ramadan", "c-karwan-laughs"))).toBe("already_applied");
    // Every campaign the dialog would still offer really can be used.
    const open = (await ds.campaigns.listMine("open")).rows.map((row) => row.campaign.id);
    const free = open.filter((id) => !rejected.viewer!.unavailableCampaignIds.includes(id));
    expect(free.length).toBeGreaterThan(0);
    expect((await ds.applications.invite(free[0], "c-karwan-laughs")).state).toBe("invited");
    const after = await ds.profiles.getCreator("c-karwan-laughs");
    expect(after.viewer?.unavailableCampaignIds).toContain(free[0]);
    expect(after.viewer?.invitedCampaignIds).toContain(free[0]);
  });

  it("FR-14: after declining an invitation the creator may still apply while the campaign is open, in the same row", async () => {
    const { ds, as } = setup();
    await as("ali");
    const invitation = (await ds.applications.listMine()).invitations[0].application;
    expect((await ds.campaigns.get(invitation.campaignId)).applyAs?.blockedBy).toBe("already_applied");
    expect((await ds.applications.declineInvitation(invitation.id)).state).toBe("declined");
    expect((await ds.campaigns.get(invitation.campaignId)).applyAs?.blockedBy).toBeNull();
    const applied = await ds.applications.apply(invitation.campaignId, { pitch: "I changed my mind.", proposedPrice: 300_000 });
    expect(applied).toMatchObject({ id: invitation.id, state: "applied", origin: "invitation", proposedPrice: 300_000 });
  });

  it("a rate card keeps one rate per platform and format, when adding and when editing", async () => {
    const { ds, as } = setup();
    await as("ali");
    const rates = await ds.profiles.listRateCards();
    const [first, other] = [rates[0], rates.find((r) => r.platform !== rates[0].platform || r.format !== rates[0].format)!];
    expect(await codeOf(ds.profiles.addRateCard({ platform: first.platform, format: first.format, price: 100_000 }))).toBe("validation");
    expect(await codeOf(ds.profiles.updateRateCard(other.id, { platform: first.platform, format: first.format, price: other.price }))).toBe("validation");
    // Changing only the price of a rate is not a duplicate of itself.
    expect((await ds.profiles.updateRateCard(first.id, { platform: first.platform, format: first.format, price: first.price + 50_000 })).price).toBe(first.price + 50_000);
    expect(await ds.profiles.listRateCards()).toHaveLength(rates.length);
  });
});

describe("uploads", () => {
  it("a document chosen at sign-up replaces the sample one, with one notice for the admin", async () => {
    const { ds, as } = setup();
    await ds.session.signUp({ email: "new@brand.iq", password: "password1", role: "BRAND", displayName: "New Brand" });
    expect((await ds.profiles.myDocument())?.file.name).toBe("sample-trade-licence.pdf");
    const submitted = await ds.profiles.submitDocument(new Blob(["%PDF-1.4 licence"], { type: "application/pdf" }), "my-licence.pdf");
    expect(submitted.kind).toBe("TRADE_LICENCE");
    const me = (await ds.session.currentUser())!;
    await as("admin");
    const row = await ds.admin.getUser(me.id);
    expect(row.document?.file).toMatchObject({ name: "my-licence.pdf", contentType: "application/pdf", size: 16 });
    expect(row.document?.decision).toBe("pending");
    const notices = (await ds.notifications.list({ pageSize: 100 })).items.filter((n) => n.kind === "account_to_review" && n.actorName === "New Brand");
    expect(notices).toHaveLength(1);
  });

  it("a rejected account that sends a new document is announced to the admin again", async () => {
    const { ds, as } = setup();
    await as("admin");
    const before = (await ds.notifications.list({ pageSize: 100 })).items.filter((n) => n.kind === "account_to_review").length;
    const rawan = await ds.admin.getUser("u-rawan-vlogs");
    const rejected = await ds.admin.rejectDocument(rawan.user.id, "The photo is cut off.");
    expect(rejected.document).toMatchObject({ decision: "rejected", note: "The photo is cut off." });
    await as("rawan");
    expect((await ds.profiles.submitDocument(new Blob(["id"], { type: "image/png" }), "id.png")).kind).toBe("NATIONAL_ID");
    await as("admin");
    expect((await ds.notifications.list({ pageSize: 100 })).items.filter((n) => n.kind === "account_to_review")).toHaveLength(before + 1);
  });

  it("after a reload an upload is rebuilt from its kept bytes, or shows the placeholder", async () => {
    const db = buildSeed();
    const kept = { id: "file-kept", name: "licence.pdf", contentType: "application/pdf", size: 5, url: "blob:http://localhost/dead-1" };
    const lost = { id: "file-lost", name: "big.pdf", contentType: "application/pdf", size: 9_000_000, url: "blob:http://localhost/dead-2" };
    db.uploads.push(kept, lost);
    db.uploadData[kept.id] = `data:application/pdf;base64,${btoa("hello")}`;
    db.documents[0].file = { ...kept };
    db.documents[1].file = { ...lost };
    const seedUrl = db.documents[2].file.url;
    reviveUploads(db);
    expect(db.uploads[db.uploads.length - 2].url).toMatch(/^blob:/);
    expect(db.uploads[db.uploads.length - 2].url).not.toBe("blob:http://localhost/dead-1");
    // Every copy of the same file gets the same new address.
    expect(db.documents[0].file.url).toBe(db.uploads[db.uploads.length - 2].url);
    const bytes = await (await fetch(db.documents[0].file.url)).text();
    expect(bytes).toBe("hello");
    expect(db.documents[1].file.url).toBe("/demo/uploads/placeholder.svg");
    expect(db.documents[2].file.url).toBe(seedUrl);
    expect(db.uploadData[kept.id]).toContain("data:application/pdf");
  });
});
