import { Suspense } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { SignupForm } from "./SignupForm";

export default function SignupPage() {
  return (
    <PageContainer narrow>
      <Suspense>
        <SignupForm />
      </Suspense>
    </PageContainer>
  );
}
