import { Suspense } from "react";
import { CampaignReport } from "@/components/reports/CampaignReport";
import { PageLoading } from "@/components/shell/PageLoading";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function CampaignReportPage({ params }: PageProps<"/[lang]/reports/campaigns/[id]">) {
  // The id is only known at request time, so it is read inside Suspense (cacheComponents).
  return (
    <Suspense fallback={<PageLoading />}>
      {params.then(({ id }) => (
        <RoleSwitch brand={<CampaignReport campaignId={id} />} />
      ))}
    </Suspense>
  );
}
