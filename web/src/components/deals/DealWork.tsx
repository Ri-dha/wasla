"use client";

import Link from "next/link";
import { EmptyState } from "@/components/layout/EmptyState";
import { SplitLayout } from "@/components/layout/SplitLayout";
import { FileIcon } from "@/components/shared/icons";
import { Money } from "@/components/shared/Money";
import { buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import type { DealDetail } from "@/lib/data";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { DealShell, type DealContext } from "./DealShell";
import { DeliverableCard } from "./DeliverableCard";
import { PaymentCard } from "./PaymentCard";

/** A deal's deliverables and payments tab (/deals/[id]/work). */
export function DealWork({ dealId }: { dealId: string }) {
  return (
    <DealShell dealId={dealId} active="work">
      {(context) => <WorkBody {...context} />}
    </DealShell>
  );
}

function WorkBody({ deal, reload, notify }: DealContext) {
  const { t, locale } = useI18n();
  if (deal.deal.lockedVersion === null) {
    return (
      <EmptyState
        icon={<FileIcon />}
        title={deal.deal.state === "cancelled" ? t("dealsWork.neverStartedTitle") : t("dealsWork.notStartedTitle")}
        description={deal.deal.state === "cancelled" ? t("dealsWork.neverStartedText") : t("dealsWork.notStartedText")}
        action={
          <Link href={routes.deal(locale, deal.deal.id)} className={buttonVariants({ variant: "outline" })}>
            {t("dealsWork.goToTerms")}
          </Link>
        }
      />
    );
  }
  // Work and payments only move while the deal is running; a dispute pauses them.
  const live = deal.deal.state === "active" || deal.deal.state === "in_review";
  const anchor = deal.deliverables.find((d) => d.can.submit && d.state !== "submitted")?.id;
  const paymentAnchor = (deal.payments.find((p) => p.can.confirm || (p.can.markPaid && p.state === "overdue")) ?? deal.payments.find((p) => p.can.markPaid))?.id;
  return (
    <>
      <ProgressSteps deal={deal} />
      <SplitLayout
        wideSide
        side={
          <>
            <h2 className="text-xl font-semibold">{t("dealsWork.payments")}</h2>
            {deal.payments.map((payment) => (
              <PaymentCard
                key={payment.id}
                deal={deal}
                payment={payment}
                live={live}
                anchor={payment.id === paymentAnchor}
                reload={reload}
                notify={notify}
              />
            ))}
            <TotalsCard deal={deal} />
            <p className="text-sm text-base-content/70">{t("dealsWork.moneyNote")}</p>
          </>
        }
      >
        <h2 className="text-xl font-semibold">{t("dealsWork.deliverables")}</h2>
        {deal.deliverables.map((deliverable) => (
          <DeliverableCard
            key={deliverable.id}
            deal={deal}
            deliverable={deliverable}
            live={live}
            anchor={deliverable.id === anchor}
            reload={reload}
            notify={notify}
          />
        ))}
      </SplitLayout>
    </>
  );
}

function ProgressSteps({ deal }: { deal: DealDetail }) {
  const { t } = useI18n();
  const { deliverables, payments } = deal;
  const anySubmitted = deliverables.some((d) => d.state === "submitted" || d.state === "approved" || d.submittedAt !== null);
  const anyApproved = deliverables.some((d) => d.state === "approved");
  const allApproved = deliverables.length > 0 && deliverables.every((d) => d.state === "approved");
  const allPaid = payments.length > 0 && payments.every((p) => p.state === "confirmed");
  const steps = [
    { label: t("dealsWork.stepTerms"), done: true },
    { label: t("dealsWork.stepSubmitted"), done: anySubmitted },
    { label: t("dealsWork.stepReview"), done: anySubmitted && (deal.deal.state === "in_review" || anyApproved) },
    { label: t("dealsWork.stepApproved"), done: allApproved },
    { label: t("dealsWork.stepPaid"), done: allApproved && allPaid },
  ];
  return (
    <Card>
      <ol aria-label={t("dealsWork.progress")} className="steps steps-vertical w-full md:steps-horizontal">
        {steps.map((step, index) => (
          <li key={index} className={cn("step", step.done && "step-primary")}>
            <span>
              {step.label}
              <span className="sr-only"> {step.done ? t("dealsWork.stepDone") : t("dealsWork.stepNotDone")}</span>
            </span>
          </li>
        ))}
      </ol>
    </Card>
  );
}

function TotalsCard({ deal }: { deal: DealDetail }) {
  const { t } = useI18n();
  const { totals } = deal;
  const rows = [
    { label: t("dealsWork.totalAgreed"), amount: totals.agreed },
    { label: t("dealsWork.totalConfirmed"), amount: totals.confirmed },
    { label: t("dealsWork.totalMarkedPaid"), amount: totals.markedPaid },
    { label: t("dealsWork.totalOwed"), amount: totals.owed },
    { label: t("dealsWork.totalOverdue"), amount: totals.overdue, alert: totals.overdue > 0 },
  ];
  return (
    <Card className="gap-3">
      <h3 className="text-lg font-semibold">{t("dealsWork.totalsTitle")}</h3>
      <dl className="flex flex-col gap-2">
        {rows.map((row) => (
          <div key={row.label} className="flex flex-wrap items-baseline justify-between gap-2">
            <dt className="text-base-content/70">{row.label}</dt>
            <dd className={cn("font-medium", row.alert && "text-error")}>
              <Money amount={row.amount} />
            </dd>
          </div>
        ))}
      </dl>
    </Card>
  );
}
