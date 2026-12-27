import { Suspense } from "react";
import { AdminCampaign } from "@/components/admin/AdminCampaign";
import { CampaignApplicants } from "@/components/brand/CampaignApplicants";
import { CampaignDetail } from "@/components/creator/CampaignDetail";
import { PageLoading } from "@/components/shell/PageLoading";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function CampaignPage({ params }: PageProps<"/[lang]/campaigns/[id]">) {
  // The id is only known at request time, so it is read inside Suspense (cacheComponents).
  return (
    <Suspense fallback={<PageLoading />}>
      {params.then(({ id }) => (
        <RoleSwitch brand={<CampaignApplicants campaignId={id} />} creator={<CampaignDetail campaignId={id} />} admin={<AdminCampaign campaignId={id} />} />
      ))}
    </Suspense>
  );
}
