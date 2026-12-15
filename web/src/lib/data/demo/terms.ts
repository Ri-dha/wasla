import type { ContractTerms, TermsChange, TermsInput } from "../types";

/** What differs between two terms versions, for the version history and "terms changed" notices. */
export function diffTerms(before: TermsInput, after: TermsInput): TermsChange[] {
  const changes: TermsChange[] = [];
  if (before.price !== after.price) changes.push({ field: "price", from: before.price, to: after.price });
  if (before.revisions !== after.revisions) changes.push({ field: "revisions", from: before.revisions, to: after.revisions });
  if (before.usageRights !== after.usageRights) changes.push({ field: "usageRights", from: before.usageRights, to: after.usageRights });
  const sameList =
    before.deliverables.length === after.deliverables.length &&
    before.deliverables.every((d, i) => {
      const other = after.deliverables[i];
      return d.title === other.title && d.type === other.type && d.platform === other.platform;
    });
  if (!sameList) {
    changes.push({ field: "deliverables", from: before.deliverables.length, to: after.deliverables.length });
  } else {
    before.deliverables.forEach((d, i) => {
      const other = after.deliverables[i];
      if (d.dueDate !== other.dueDate) changes.push({ field: "deliverableDueDate", from: d.dueDate, to: other.dueDate, subject: d.title });
    });
  }
  const schedule = (terms: TermsInput) => terms.payments.map((p) => `${p.amount}@${p.dueDate}`).join(", ");
  // A schedule that only changed because the price did is already covered by the price line.
  const dates = (terms: TermsInput) => terms.payments.map((p) => p.dueDate).join(",");
  if (schedule(before) !== schedule(after) && (before.price === after.price || dates(before) !== dates(after))) {
    changes.push({ field: "payments", from: before.payments.length, to: after.payments.length });
  }
  return changes;
}

export function termsInputOf(terms: ContractTerms): TermsInput {
  return {
    deliverables: terms.deliverables.map((d) => ({ ...d })),
    price: terms.price,
    revisions: terms.revisions,
    usageRights: terms.usageRights,
    payments: terms.payments.map((p) => ({ ...p })),
  };
}

/** Share of a post's first-week views that land on each of days 1 to 7. */
export const VIEW_CURVE = [41, 33, 22, 14, 9, 7, 5];

export function viewsByDay(views: number): number[] {
  const total = VIEW_CURVE.reduce((a, b) => a + b, 0);
  return VIEW_CURVE.map((weight) => Math.round((views * weight) / total));
}
