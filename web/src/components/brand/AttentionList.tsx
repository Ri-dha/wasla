"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { CashIcon } from "@/components/shared/icons";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { textOf, type AttentionItem, type TermsChange } from "@/lib/data";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { UserIcon } from "./icons";
import { Avatar, useFormat } from "./shared";

const changeKey: Record<TermsChange["field"], I18nKey> = {
  price: "brandDashboard.change_price",
  revisions: "brandDashboard.change_revisions",
  usageRights: "brandDashboard.change_usageRights",
  deliverables: "brandDashboard.change_deliverables",
  deliverableDueDate: "brandDashboard.change_deliverableDueDate",
  payments: "brandDashboard.change_payments",
};

interface Line {
  icon: ReactNode;
  title: string;
  detail: ReactNode;
  action: string;
  href: string;
  primary?: boolean;
}

/** "Needs your attention": one sentence, its context and where to go, per item. */
export function AttentionList({ items }: { items: AttentionItem[] }) {
  const { t, locale } = useI18n();
  const format = useFormat();

  const lineOf = (item: AttentionItem): Line | null => {
    const actor = item.actor ? textOf(item.actor, "text", locale) : "";
    const campaign = item.campaign ? textOf(item.campaign, "text", locale) : "";
    const avatar = <Avatar name={actor} image={item.actorImage} />;
    const round = (tone: string, icon: ReactNode) => (
      <span aria-hidden="true" className={cn("flex size-11 flex-none items-center justify-center rounded-full", tone)}>
        {icon}
      </span>
    );
    switch (item.kind) {
      case "review_deliverable":
        if (!item.dealId) return null;
        return {
          icon: avatar,
          title: t("brandDashboard.attnReview", { actor, deliverable: item.deliverableTitle ?? "" }),
          detail: `${campaign} · ${t("brandDashboard.attnRevisionsLeft", { count: format.number(item.revisionsLeft ?? 0) })}`,
          action: t("brandDashboard.actionReview"),
          href: routes.dealWork(locale, item.dealId),
          primary: true,
        };
      case "payment_overdue":
        return {
          icon: round("bg-error/10 text-error", <CashIcon />),
          title:
            item.days === 1
              ? t("brandDashboard.attnOverdueOne", { actor })
              : t("brandDashboard.attnOverdue", { actor, days: format.number(item.days ?? 0) }),
          detail: (
            <>
              {campaign} · {t("brandDashboard.attnWasDue", { amount: format.money(item.amount ?? 0), date: item.dueDate ? format.day(item.dueDate) : "" })}
            </>
          ),
          action: t("brandDashboard.actionMarkPaid"),
          href: routes.payments(locale),
        };
      case "terms_changed": {
        if (!item.dealId) return null;
        const fields = [...new Set(item.changes.map((change) => t(changeKey[change.field])))];
        return {
          icon: avatar,
          title: t("brandDashboard.attnTerms", { actor }),
          detail: fields.length ? `${campaign} · ${t("brandDashboard.attnTermsChanged", { fields: format.and(fields) })}` : campaign,
          action: t("brandDashboard.actionOpenTerms"),
          href: routes.deal(locale, item.dealId),
        };
      }
      case "new_applicants": {
        if (!item.campaignId) return null;
        const parts = [t("brandDashboard.attnVerified", { count: format.number(item.verifiedCount ?? 0) })];
        if (item.dueDate) parts.push(t("brandDashboard.attnCloses", { date: format.day(item.dueDate) }));
        return {
          icon: round("bg-primary/10 text-primary", <UserIcon />),
          title:
            item.count === 1
              ? t("brandDashboard.attnApplicantsOne", { campaign })
              : t("brandDashboard.attnApplicants", { count: format.number(item.count ?? 0), campaign }),
          detail: parts.join(" · "),
          action: t("brandDashboard.actionSeeApplicants"),
          href: routes.campaign(locale, item.campaignId),
        };
      }
      default:
        return null;
    }
  };

  return (
    <ul className="list rounded-box border border-base-300 bg-base-100">
      {items.map((item) => {
        const line = lineOf(item);
        if (!line) return null;
        return (
          <li key={item.id} className="list-row items-center max-sm:flex max-sm:flex-wrap">
            {line.icon}
            <div className="min-w-0 max-sm:basis-[calc(100%-3.75rem)]">
              <p className="font-semibold">{line.title}</p>
              <p className="text-sm text-base-content/70">{line.detail}</p>
            </div>
            <Link href={line.href} className={cn("btn btn-sm min-h-9 max-sm:ms-14", line.primary ? "btn-primary" : "btn-outline")}>
              {line.action}
            </Link>
          </li>
        );
      })}
    </ul>
  );
}
