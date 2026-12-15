import { Suspense } from "react";
import { CampaignEditor } from "@/components/brand/CampaignEditor";
import { PageLoading } from "@/components/shell/PageLoading";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function CampaignEditPage({ params }: PageProps<"/[lang]/campaigns/[id]/edit">) {
  // The id is only known at request time, so it is read inside Suspense (cacheComponents).
  return (
    <Suspense fallback={<PageLoading />}>
      {params.then(({ id }) => (
        <RoleSwitch brand={<CampaignEditor campaignId={id} />} />
      ))}
    </Suspense>
  );
}
