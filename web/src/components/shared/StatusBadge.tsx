"use client";

import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { cn } from "@/lib/utils";

/** Every state the product shows as a badge, grouped by the thing that has the state. */
export interface StatusStates {
  campaign: "draft" | "open" | "closed" | "completed";
  application: "invited" | "applied" | "shortlisted" | "accepted" | "rejected" | "declined" | "withdrawn";
  deal: "negotiating" | "active" | "in_review" | "completed" | "cancelled" | "disputed";
  deliverable: "todo" | "submitted" | "changes_requested" | "approved";
  payment: "pending" | "marked_paid" | "confirmed" | "overdue";
  /** Admin review of a new account's document. */
  review: "pending" | "approved" | "rejected";
  /** Whether a creator has a connected, checked platform account. */
  verification: "verified" | "unverified";
  /** Whether an account may sign in. */
  user: "active" | "suspended";
}

export type StatusKind = keyof StatusStates;
type StatusId = { [K in StatusKind]: `${K}_${StatusStates[K]}` }[StatusKind];

const tones = {
  success: "badge-success badge-soft",
  info: "badge-info badge-soft",
  warning: "badge-warning badge-soft",
  error: "badge-error badge-soft",
  primary: "badge-primary badge-soft",
  neutral: "badge-neutral",
  ghost: "badge-ghost",
} as const;

/** The one place that says how a state looks and what it is called. */
export const STATUS: Record<StatusId, { tone: keyof typeof tones; label: I18nKey }> = {
  campaign_draft: { tone: "warning", label: "status.campaign_draft" },
  campaign_open: { tone: "success", label: "status.campaign_open" },
  campaign_closed: { tone: "ghost", label: "status.campaign_closed" },
  campaign_completed: { tone: "ghost", label: "status.campaign_completed" },

  application_invited: { tone: "primary", label: "status.application_invited" },
  application_applied: { tone: "success", label: "status.application_applied" },
  application_shortlisted: { tone: "neutral", label: "status.application_shortlisted" },
  application_accepted: { tone: "success", label: "status.application_accepted" },
  application_rejected: { tone: "error", label: "status.application_rejected" },
  application_declined: { tone: "ghost", label: "status.application_declined" },
  application_withdrawn: { tone: "ghost", label: "status.application_withdrawn" },

  deal_negotiating: { tone: "warning", label: "status.deal_negotiating" },
  deal_active: { tone: "success", label: "status.deal_active" },
  deal_in_review: { tone: "info", label: "status.deal_in_review" },
  deal_completed: { tone: "info", label: "status.deal_completed" },
  deal_cancelled: { tone: "ghost", label: "status.deal_cancelled" },
  deal_disputed: { tone: "error", label: "status.deal_disputed" },

  deliverable_todo: { tone: "ghost", label: "status.deliverable_todo" },
  deliverable_submitted: { tone: "info", label: "status.deliverable_submitted" },
  deliverable_changes_requested: { tone: "warning", label: "status.deliverable_changes_requested" },
  deliverable_approved: { tone: "success", label: "status.deliverable_approved" },

  payment_pending: { tone: "ghost", label: "status.payment_pending" },
  payment_marked_paid: { tone: "info", label: "status.payment_marked_paid" },
  payment_confirmed: { tone: "success", label: "status.payment_confirmed" },
  payment_overdue: { tone: "error", label: "status.payment_overdue" },

  review_pending: { tone: "info", label: "status.review_pending" },
  review_approved: { tone: "success", label: "status.review_approved" },
  review_rejected: { tone: "error", label: "status.review_rejected" },

  verification_verified: { tone: "success", label: "status.verification_verified" },
  verification_unverified: { tone: "ghost", label: "status.verification_unverified" },

  user_active: { tone: "success", label: "status.user_active" },
  user_suspended: { tone: "error", label: "status.user_suspended" },
};

type Props = {
  [K in StatusKind]: {
    kind: K;
    /** Lower case as listed above, or the API's upper-case enum value. */
    state: StatusStates[K] | Uppercase<StatusStates[K]>;
    size?: "sm" | "md";
    className?: string;
  };
}[StatusKind];

export function StatusBadge({ kind, state, size = "md", className }: Props) {
  const { t } = useI18n();
  const status = STATUS[`${kind}_${state.toLowerCase()}` as StatusId];
  if (!status) return null;
  return (
    <span className={cn("badge whitespace-nowrap", tones[status.tone], size === "sm" && "badge-sm", className)}>
      {t(status.label)}
    </span>
  );
}
