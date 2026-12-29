import type { ReactNode } from "react";
import { CashIcon, CheckIcon, ClockIcon, FileIcon, ShieldIcon, WarningIcon } from "@/components/shared/icons";
import type { Locale } from "@/i18n/config";
import type { I18nKey } from "@/i18n/I18nProvider";
import { textOf, type Notification, type NotificationKind, type Role } from "@/lib/data";
import { formatIqd } from "@/lib/money";
import { routes } from "@/lib/routes";
import { ChartIcon, ChatIcon, CrossIcon, UserIcon } from "./shellIcons";
import { formatCount, formatDay, isolate } from "./time";

type T = (key: I18nKey, values?: Record<string, string | number>) => string;

const titleKeys: Record<NotificationKind, I18nKey> = {
  application_received: "shellNotifications.title_application_received",
  applications_received: "shellNotifications.title_applications_received",
  application_shortlisted: "shellNotifications.title_application_shortlisted",
  application_accepted: "shellNotifications.title_application_accepted",
  application_rejected: "shellNotifications.title_application_rejected",
  invitation_received: "shellNotifications.title_invitation_received",
  invitation_accepted: "shellNotifications.title_invitation_accepted",
  invitation_declined: "shellNotifications.title_invitation_declined",
  terms_changed: "shellNotifications.title_terms_changed",
  terms_accepted: "shellNotifications.title_terms_accepted",
  terms_locked: "shellNotifications.title_terms_locked",
  deliverable_submitted: "shellNotifications.title_deliverable_submitted",
  deliverable_approved: "shellNotifications.title_deliverable_approved",
  changes_requested: "shellNotifications.title_changes_requested",
  payment_marked_paid: "shellNotifications.title_payment_marked_paid",
  payment_unmarked: "shellNotifications.title_payment_unmarked",
  payment_not_received: "shellNotifications.title_payment_not_received",
  payment_confirmed: "shellNotifications.title_payment_confirmed",
  payment_auto_confirmed: "shellNotifications.title_payment_auto_confirmed",
  payment_overdue: "shellNotifications.title_payment_overdue",
  payment_due_soon: "shellNotifications.title_payment_due_soon",
  payment_confirm_soon: "shellNotifications.title_payment_confirm_soon",
  message_received: "shellNotifications.title_message_received",
  deal_completed: "shellNotifications.title_deal_completed",
  deal_cancelled: "shellNotifications.title_deal_cancelled",
  dispute_raised: "shellNotifications.title_dispute_raised",
  dispute_withdrawn: "shellNotifications.title_dispute_withdrawn",
  dispute_settled: "shellNotifications.title_dispute_settled",
  campaign_closed_by_admin: "shellNotifications.title_campaign_closed_by_admin",
  account_approved: "shellNotifications.title_account_approved",
  account_rejected: "shellNotifications.title_account_rejected",
  account_to_review: "shellNotifications.title_account_to_review",
  platform_disconnected: "shellNotifications.title_platform_disconnected",
  stats_stale: "shellNotifications.title_stats_stale",
};

const platformKeys: Record<string, I18nKey> = {
  instagram: "shellNotifications.platform_instagram",
  tiktok: "shellNotifications.platform_tiktok",
  youtube: "shellNotifications.platform_youtube",
};

const outcomeKeys: Record<string, I18nKey> = {
  return_to_active: "shellNotifications.outcome_return_to_active",
  complete: "shellNotifications.outcome_complete",
  cancel: "shellNotifications.outcome_cancel",
};

const versionKinds: NotificationKind[] = ["terms_changed", "terms_accepted", "terms_locked"];
const paymentKinds: NotificationKind[] = ["payment_marked_paid", "payment_unmarked", "payment_not_received", "payment_confirmed", "payment_auto_confirmed", "payment_confirm_soon"];
/** Their detail is the day the payment confirms itself. */
const confirmingKinds: NotificationKind[] = ["payment_marked_paid", "payment_confirm_soon"];
const workKinds: NotificationKind[] = ["deliverable_submitted", "deliverable_approved", "changes_requested"];

function actorOf(n: Notification, locale: Locale): string | null {
  return n.actor ? textOf(n.actor, "text", locale) : n.actorName;
}

/** The sentence for a notice, e.g. "Ali Eats submitted a deliverable". */
export function notificationTitle(n: Notification, t: T, locale: Locale): string {
  const actor = actorOf(n, locale);
  const name = actor ? isolate(actor) : t("shellNotifications.someone");
  const platform = n.detail && platformKeys[n.detail] ? t(platformKeys[n.detail]) : (n.detail ?? "");
  return t(titleKeys[n.kind] ?? "shellNotifications.title_unknown", {
    name,
    count: formatCount(n.count ?? 0, locale),
    platform: isolate(platform),
  });
}

/** The muted second line: the campaign, then what the kind adds (an amount, a version, a preview). */
export function notificationDetail(n: Notification, t: T, locale: Locale, role: Role | undefined): string {
  const parts: string[] = [];
  const campaign = n.campaign ? textOf(n.campaign, "text", locale) : n.campaignTitle;
  if (campaign) parts.push(isolate(campaign));

  if (versionKinds.includes(n.kind) && n.detail) {
    const version = Number(n.detail);
    parts.push(t("shellNotifications.detailVersion", { version: Number.isFinite(version) ? formatCount(version, locale) : n.detail }));
  } else if (paymentKinds.includes(n.kind) && n.amount != null) {
    parts.push(isolate(formatIqd(n.amount, locale)));
    if (confirmingKinds.includes(n.kind) && n.detail) {
      parts.push(t("shellNotifications.detailConfirmsOn", { date: isolate(formatDay(n.detail, locale)) }));
    }
  } else if (n.kind === "payment_due_soon" && n.amount != null) {
    const amount = isolate(formatIqd(n.amount, locale));
    const name = actorOf(n, locale);
    parts.push(name && n.detail ? t("shellNotifications.detailDueTo", { amount, name: isolate(name), date: isolate(formatDay(n.detail, locale)) }) : amount);
  } else if (n.kind === "payment_overdue" && n.amount != null) {
    const values = {
      amount: isolate(formatIqd(n.amount, locale)),
      name: isolate(actorOf(n, locale) ?? ""),
      date: isolate(n.detail ? formatDay(n.detail, locale) : ""),
    };
    const key: I18nKey = !n.actorName || !n.detail
      ? "shellNotifications.detailOverduePlain"
      : role === "CREATOR"
        ? "shellNotifications.detailOverdueFrom"
        : "shellNotifications.detailOverdueTo";
    parts.push(t(key, values));
  } else if (n.kind === "message_received" && n.detail) {
    parts.push(t("shellNotifications.detailQuote", { text: isolate(n.detail) }));
  } else if (workKinds.includes(n.kind) && n.detail) {
    parts.push(isolate(n.detail));
  } else if (n.kind === "dispute_settled" && n.detail) {
    parts.push(outcomeKeys[n.detail] ? t(outcomeKeys[n.detail]) : isolate(n.detail));
  } else if (n.kind === "campaign_closed_by_admin" && n.detail) {
    parts.push(t("shellNotifications.detailReason", { text: isolate(n.detail) }));
  } else if (n.kind === "account_rejected") {
    parts.push(n.detail ? t("shellNotifications.detailReason", { text: isolate(n.detail) }) : t("shellNotifications.detailRejected"));
  } else if (n.kind === "account_approved") {
    parts.push(t("shellNotifications.detailApproved"));
  } else if (n.kind === "account_to_review") {
    parts.push(t("shellNotifications.detailToReview"));
  } else if (n.kind === "platform_disconnected") {
    parts.push(t("shellNotifications.detailDisconnected"));
  } else if (n.kind === "stats_stale") {
    parts.push(t("shellNotifications.detailStale"));
  }
  return parts.join(" · ");
}

/** Where a notice leads. */
export function notificationHref(n: Notification, locale: Locale): string {
  const target = n.target;
  switch (target.type) {
    case "deal":
      return target.tab === "work"
        ? routes.dealWork(locale, target.id)
        : target.tab === "messages"
          ? routes.dealMessages(locale, target.id)
          : routes.deal(locale, target.id);
    case "campaign":
    case "applicants":
      return routes.campaign(locale, target.id);
    case "applications":
      return routes.applications(locale);
    case "payments":
      return routes.payments(locale);
    case "profile":
      return routes.profile(locale);
    case "admin_users":
      return routes.adminUsers(locale);
    case "admin_deal":
      return routes.adminDeal(locale, target.id);
    default:
      return routes.notifications(locale);
  }
}

/** The word on a notice's button: what the reader will do there. */
export function notificationAction(n: Notification): I18nKey {
  if (n.kind === "deliverable_submitted" || n.kind === "account_to_review") return "shellNotifications.actionReview";
  if (n.kind === "message_received") return "shellNotifications.actionReply";
  return "shellNotifications.actionOpen";
}

type Tone = "default" | "error" | "success";

const looks: Record<NotificationKind, { icon: ReactNode; tone?: Tone }> = {
  application_received: { icon: <UserIcon /> },
  applications_received: { icon: <UserIcon /> },
  application_shortlisted: { icon: <UserIcon /> },
  application_accepted: { icon: <CheckIcon />, tone: "success" },
  application_rejected: { icon: <CrossIcon /> },
  invitation_received: { icon: <UserIcon /> },
  invitation_accepted: { icon: <CheckIcon />, tone: "success" },
  invitation_declined: { icon: <CrossIcon /> },
  terms_changed: { icon: <FileIcon /> },
  terms_accepted: { icon: <FileIcon /> },
  terms_locked: { icon: <CheckIcon />, tone: "success" },
  deliverable_submitted: { icon: <FileIcon /> },
  deliverable_approved: { icon: <CheckIcon />, tone: "success" },
  changes_requested: { icon: <FileIcon /> },
  payment_marked_paid: { icon: <CashIcon /> },
  payment_unmarked: { icon: <CashIcon /> },
  payment_not_received: { icon: <CashIcon />, tone: "error" },
  payment_confirmed: { icon: <CashIcon />, tone: "success" },
  payment_auto_confirmed: { icon: <CashIcon />, tone: "success" },
  payment_overdue: { icon: <CashIcon />, tone: "error" },
  payment_due_soon: { icon: <CashIcon /> },
  payment_confirm_soon: { icon: <CashIcon /> },
  message_received: { icon: <ChatIcon /> },
  deal_completed: { icon: <CheckIcon />, tone: "success" },
  deal_cancelled: { icon: <CrossIcon /> },
  dispute_raised: { icon: <WarningIcon />, tone: "error" },
  dispute_withdrawn: { icon: <ShieldIcon /> },
  dispute_settled: { icon: <ShieldIcon /> },
  campaign_closed_by_admin: { icon: <ShieldIcon />, tone: "error" },
  account_approved: { icon: <ShieldIcon />, tone: "success" },
  account_rejected: { icon: <ShieldIcon />, tone: "error" },
  account_to_review: { icon: <ShieldIcon /> },
  platform_disconnected: { icon: <ChartIcon />, tone: "error" },
  stats_stale: { icon: <ChartIcon /> },
};

const toneClass: Record<Tone, string> = {
  default: "bg-primary/10 text-primary",
  error: "bg-error/10 text-error",
  success: "bg-success/10 text-success",
};

/** The round icon at the start of a row; grey once the notice is read. */
export function NotificationIcon({ notification }: { notification: Notification }) {
  const look = looks[notification.kind] ?? { icon: <ClockIcon /> };
  return (
    <span
      aria-hidden="true"
      className={`flex size-11 flex-none items-center justify-center rounded-full ${
        notification.readAt ? "bg-base-200 text-base-content/70" : toneClass[look.tone ?? "default"]
      }`}
    >
      {look.icon}
    </span>
  );
}
