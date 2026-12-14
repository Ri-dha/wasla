import { Suspense } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { VerifyEmail } from "./VerifyEmail";

export default function VerifyEmailPage() {
  return (
    <PageContainer narrow>
      <Suspense>
        <VerifyEmail />
      </Suspense>
    </PageContainer>
  );
}
