import { Suspense } from "react";
import { DealTerms } from "@/components/deals/DealTerms";
import { PageLoading } from "@/components/shell/PageLoading";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

// Any signed-in user; the data layer decides who may read the deal.
export default function DealPage({ params }: PageProps<"/[lang]/deals/[id]">) {
  // The id is only known at request time, so it is read inside Suspense (cacheComponents).
  return (
    <Suspense fallback={<PageLoading />}>
      {params.then(({ id }) => (
        <RoleSwitch any={<DealTerms dealId={id} />} />
      ))}
    </Suspense>
  );
}
