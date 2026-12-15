import { Suspense } from "react";
import { DealMessages } from "@/components/deals/DealMessages";
import { PageLoading } from "@/components/shell/PageLoading";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

// Any signed-in user; the data layer decides who may read the deal.
export default function DealMessagesPage({ params }: PageProps<"/[lang]/deals/[id]/messages">) {
  // The id is only known at request time, so it is read inside Suspense (cacheComponents).
  return (
    <Suspense fallback={<PageLoading />}>
      {params.then(({ id }) => (
        <RoleSwitch any={<DealMessages dealId={id} />} />
      ))}
    </Suspense>
  );
}
