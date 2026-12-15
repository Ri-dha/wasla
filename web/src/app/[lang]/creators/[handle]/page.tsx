import { Suspense } from "react";
import { CreatorPublicProfile } from "@/components/creator/CreatorPublicProfile";
import { PageLoading } from "@/components/shell/PageLoading";

// Public: no sign-in needed, so no RoleSwitch.
export default function CreatorPage({ params }: PageProps<"/[lang]/creators/[handle]">) {
  // The handle is only known at request time, so it is read inside Suspense (cacheComponents).
  return (
    <Suspense fallback={<PageLoading />}>
      {params.then(({ handle }) => (
        <CreatorPublicProfile handle={handle} />
      ))}
    </Suspense>
  );
}
