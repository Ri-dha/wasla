import { Suspense } from "react";
import { DealWork } from "@/components/deals/DealWork";
import { PageLoading } from "@/components/shell/PageLoading";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

// Any signed-in user; the data layer decides who may read the deal.
export default function DealWorkPage({ params }: PageProps<"/[lang]/deals/[id]/work">) {
  // The id is only known at request time, so it is read inside Suspense (cacheComponents).
  return (
    <Suspense fallback={<PageLoading />}>
      {params.then(({ id }) => (
        <RoleSwitch any={<DealWork dealId={id} />} />
      ))}
    </Suspense>
  );
}
