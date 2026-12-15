"use client";

import { useState } from "react";
import { SplitLayout } from "@/components/layout/SplitLayout";
import { WarningIcon } from "@/components/shared/icons";
import { useI18n } from "@/i18n/I18nProvider";
import { DealShell, type DealContext } from "./DealShell";
import { TermsEditor } from "./TermsEditor";
import { TermsReadOnly } from "./TermsReadOnly";
import { AcceptancePanel, VersionHistory } from "./TermsSide";

/** A deal's terms tab (/deals/[id]). */
export function DealTerms({ dealId }: { dealId: string }) {
  return (
    <DealShell dealId={dealId} active="terms">
      {(context) => <TermsBody {...context} />}
    </DealShell>
  );
}

function TermsBody({ deal, reload, notify }: DealContext) {
  const { t } = useI18n();
  // Set when a save or an accept found a newer version than the one on screen.
  const [stale, setStale] = useState(false);
  return (
    <>
      {stale && (
        <div role="alert" className="alert alert-warning alert-soft text-base-content">
          <WarningIcon className="flex-none" />
          <span>{t("dealsTerms.staleReloaded")}</span>
        </div>
      )}
      <SplitLayout
        side={
          <>
            <AcceptancePanel deal={deal} />
            <VersionHistory deal={deal} />
          </>
        }
      >
        {deal.can.editTerms ? (
          <TermsEditor
            key={deal.terms.id}
            deal={deal}
            reload={reload}
            notify={notify}
            onStale={async () => {
              await reload();
              setStale(true);
            }}
            onFresh={() => setStale(false)}
          />
        ) : (
          <TermsReadOnly deal={deal} />
        )}
      </SplitLayout>
    </>
  );
}
