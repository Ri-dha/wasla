import { SamplePlatformSignIn } from "@/components/creator/SamplePlatformSignIn";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

/** The sample platform's sign-in (THE-24): shown only while the API serves a platform with its development-only adapter. */
export default function SamplePlatformSignInPage() {
  return <RoleSwitch creator={<SamplePlatformSignIn />} />;
}
