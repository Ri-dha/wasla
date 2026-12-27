import type { components } from "@/lib/api/schema";
import type { ContractTerms, Deal, DealDetail, DealDispute, DealList, DealDeliverable, DealPayment, DealSummary, Message, MessagePage, PaymentList, PaymentState, PaymentTotals, SystemEvent, TermsChange, TermsInput } from "../types";
import { toFileRef } from "./mappers";
import { toBrandRef } from "./mappersBrand";
import { toCreatorRef } from "./mappersCampaigns";

type Schemas = components["schemas"];

/** The API sends both values of a change as text; these fields are numbers on the page. */
const NUMERIC_CHANGES = new Set<TermsChange["field"]>(["price", "revisions", "deliverables", "payments"]);

function toDeal(view: Schemas["DealView"]): Deal {
  return {
    id: view.id ?? "",
    campaignId: view.campaignId ?? "",
    brandId: view.brandId ?? "",
    creatorId: view.creatorId ?? "",
    applicationId: view.applicationId ?? "",
    state: view.state ?? "negotiating",
    currentVersion: view.currentVersion ?? 1,
    lockedVersion: view.lockedVersion ?? null,
    totalPrice: view.totalPrice ?? 0,
    revisionsUsed: view.revisionsUsed ?? 0,
    createdAt: view.createdAt ?? "",
    startedAt: view.startedAt ?? null,
    completedAt: view.completedAt ?? null,
    cancelledAt: view.cancelledAt ?? null,
    dispute: view.dispute ? toDispute(view.dispute) : null,
  };
}

function toDispute(view: Schemas["DisputeView"]): DealDispute {
  return {
    raisedBy: view.raisedBy ?? "brand",
    raisedByUserId: view.raisedByUserId ?? "",
    reason: view.reason ?? "",
    raisedAt: view.raisedAt ?? "",
    previousState: view.previousState ?? "active",
    settledAt: view.settledAt ?? null,
    outcome: view.outcome ?? null,
    adminNote: view.adminNote ?? null,
  };
}

export function toChange(view: Schemas["TermsChangeView"]): TermsChange {
  const field = (view.field ?? "price") as TermsChange["field"];
  const value = (text: string | undefined) => (text == null ? null : NUMERIC_CHANGES.has(field) ? Number(text) : text);
  return { field, from: value(view.from), to: value(view.to), ...(view.subject ? { subject: view.subject } : {}) };
}

export function toTerms(view: Schemas["TermsView"]): ContractTerms {
  return {
    id: view.id ?? "",
    dealId: view.dealId ?? "",
    version: view.version ?? 1,
    deliverables: (view.deliverables ?? []).map((d) => ({ title: d.title ?? "", type: d.type ?? "post", platform: d.platform ?? "instagram", dueDate: d.dueDate ?? "" })),
    price: view.price ?? 0,
    revisions: view.revisions ?? 0,
    usageRights: view.usageRights ?? "organic_repost_3m",
    payments: (view.payments ?? []).map((p) => ({ trigger: p.trigger ?? "on_date", amount: p.amount ?? 0, dueDate: p.dueDate ?? "" })),
    editedBy: view.editedBy ?? "system",
    editedByUserId: view.editedByUserId ?? null,
    createdAt: view.createdAt ?? "",
    acceptedByBrandAt: view.acceptedByBrandAt ?? null,
    acceptedByCreatorAt: view.acceptedByCreatorAt ?? null,
    lockedAt: view.lockedAt ?? null,
    changes: (view.changes ?? []).map(toChange),
  };
}

export function toTermsRequest(input: TermsInput): Schemas["TermsRequest"] {
  return {
    deliverables: input.deliverables.map((d) => ({ title: d.title, type: d.type, platform: d.platform, dueDate: d.dueDate })),
    price: input.price,
    revisions: input.revisions,
    usageRights: input.usageRights,
    payments: input.payments.map((p) => ({ trigger: p.trigger, amount: p.amount, dueDate: p.dueDate })),
  };
}

export function toDeliverable(view: Schemas["DeliverableView"]): DealDeliverable {
  const can = view.can ?? {};
  return {
    id: view.id ?? "",
    dealId: view.dealId ?? "",
    title: view.title ?? "",
    type: view.type ?? "post",
    platform: view.platform ?? "instagram",
    dueDate: view.dueDate ?? "",
    state: view.state ?? "todo",
    postUrl: view.postUrl ?? null,
    screenshot: view.screenshot ? toFileRef(view.screenshot) : null,
    submittedAt: view.submittedAt ?? null,
    approvedAt: view.approvedAt ?? null,
    changeNote: view.changeNote ?? null,
    // Post numbers are read from the platforms, which are not connected yet (THE-24).
    metrics: null,
    daysLate: view.daysLate ?? 0,
    can: { submit: can.submit ?? false, approve: can.approve ?? false, requestChanges: can.requestChanges ?? false },
  };
}

export function toPayment(view: Schemas["PaymentView"]): DealPayment {
  const can = view.can ?? {};
  return {
    id: view.id ?? "",
    dealId: view.dealId ?? "",
    sequence: view.sequence ?? 1,
    amount: view.amount ?? 0,
    currency: "IQD",
    dueDate: view.dueDate ?? "",
    state: (view.state ?? "pending") as PaymentState,
    trigger: view.trigger ?? "on_date",
    reference: view.reference ?? null,
    receipt: view.receipt ? toFileRef(view.receipt) : null,
    markedPaidAt: view.markedPaidAt ?? null,
    confirmedAt: view.confirmedAt ?? null,
    notReceivedNote: view.notReceivedNote ?? null,
    autoConfirmsOn: view.autoConfirmsOn ?? null,
    closedByAdminAt: view.closedByAdminAt ?? null,
    can: {
      markPaid: can.markPaid ?? false,
      unmark: can.unmark ?? false,
      confirm: can.confirm ?? false,
      reportNotReceived: can.reportNotReceived ?? false,
    },
  };
}

function toTotals(view: Schemas["PaymentTotalsView"] = {}): PaymentTotals {
  return {
    agreed: view.agreed ?? 0,
    owed: view.owed ?? 0,
    owedCount: view.owedCount ?? 0,
    markedPaid: view.markedPaid ?? 0,
    markedPaidCount: view.markedPaidCount ?? 0,
    confirmed: view.confirmed ?? 0,
    confirmedCount: view.confirmedCount ?? 0,
    overdue: view.overdue ?? 0,
    overdueCount: view.overdueCount ?? 0,
    overdueMaxDays: view.overdueMaxDays ?? 0,
    outstanding: view.outstanding ?? 0,
    outstandingCount: view.outstandingCount ?? 0,
  };
}

export function toDealSummary(view: Schemas["DealSummaryView"] | Schemas["DealDetailView"] | Schemas["AdminDealRowView"]): DealSummary {
  return {
    deal: toDeal(view.deal ?? {}),
    campaign: { id: view.campaign?.id ?? "", title: view.campaign?.title ?? "" },
    brand: toBrandRef(view.brand ?? {}),
    creator: toCreatorRef(view.creator ?? {}),
    deliverablesApproved: view.deliverablesApproved ?? 0,
    deliverablesTotal: view.deliverablesTotal ?? 0,
    nextStep: view.nextStep ?? "waiting_for_other_side",
    unreadMessages: view.unreadMessages ?? 0,
  };
}

export function toPaymentList(view: Schemas["PaymentListView"]): PaymentList {
  return {
    rows: (view.rows ?? []).map((row) => ({
      payment: toPayment(row.payment ?? {}),
      of: row.of ?? 1,
      deal: { id: row.deal?.id ?? "", state: row.deal?.state ?? "active" },
      campaign: { id: row.campaign?.id ?? "", title: row.campaign?.title ?? "" },
      brand: toBrandRef(row.brand ?? {}),
      creator: toCreatorRef(row.creator ?? {}),
      daysOverdue: row.daysOverdue ?? 0,
    })),
    totals: toTotals(view.totals),
  };
}

export function toDealList(view: Schemas["DealListView"]): DealList {
  const counts = view.counts ?? {};
  return {
    rows: (view.rows ?? []).map(toDealSummary),
    counts: {
      all: counts.all ?? 0,
      negotiating: counts.negotiating ?? 0,
      active: counts.active ?? 0,
      in_review: counts.inReview ?? 0,
      completed: counts.completed ?? 0,
      cancelled_or_disputed: counts.cancelledOrDisputed ?? 0,
    },
  };
}

export function toDealDetail(view: Schemas["DealDetailView"], versions: Schemas["TermsView"][]): DealDetail {
  const can = view.can ?? {};
  return {
    ...toDealSummary(view),
    viewerParty: view.viewerParty ?? null,
    terms: toTerms(view.terms ?? {}),
    versions: versions.map(toTerms),
    deliverables: (view.deliverables ?? []).map(toDeliverable),
    payments: (view.payments ?? []).map(toPayment),
    totals: toTotals(view.totals),
    revisionsLeft: view.revisionsLeft ?? 0,
    can: {
      editTerms: can.editTerms ?? false,
      acceptTerms: can.acceptTerms ?? false,
      cancel: can.cancel ?? false,
      raiseDispute: can.raiseDispute ?? false,
      withdrawDispute: can.withdrawDispute ?? false,
      settleDispute: can.settleDispute ?? false,
      sendMessage: can.sendMessage ?? false,
    },
    // An admin reads the audit trail through `admin.history`; the two sides get none.
    history: [],
  };
}

export function toMessage(view: Schemas["MessageView"]): Message {
  const params: Record<string, string | number> = {};
  for (const [name, value] of Object.entries(view.system?.params ?? {})) {
    if (typeof value === "string" || typeof value === "number") params[name] = value;
  }
  return {
    id: view.id ?? "",
    dealId: view.dealId ?? "",
    kind: view.kind ?? "user",
    authorUserId: view.authorUserId ?? null,
    authorParty: view.authorParty ?? null,
    authorName: view.authorName ?? "",
    body: view.body ?? "",
    attachments: (view.attachments ?? []).map(toFileRef),
    createdAt: view.createdAt ?? "",
    system: view.system ? { event: (view.system.event ?? "deal_created") as SystemEvent, params } : null,
  };
}

export function toMessagePage(view: Schemas["MessagePageView"]): MessagePage {
  return { messages: (view.messages ?? []).map(toMessage), hasMore: view.hasMore ?? false };
}
