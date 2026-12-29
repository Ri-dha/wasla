import { Suspense } from "react";
import { SocialCallback } from "@/components/creator/SocialCallback";
import { PageLoading } from "@/components/shell/PageLoading";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function SocialCallbackPage({ params }: PageProps<"/[lang]/social/callback/[platform]">) {
  // The platform is only known at request time, so it is read inside Suspense (cacheComponents).
  return (
    <Suspense fallback={<PageLoading />}>
      {params.then(({ platform }) => (
        <RoleSwitch creator={<SocialCallback platform={platform} />} />
      ))}
    </Suspense>
  );
}
