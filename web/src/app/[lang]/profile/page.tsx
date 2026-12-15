import { BrandProfileForm } from "@/components/brand/BrandProfileForm";
import { CreatorProfileEditor } from "@/components/creator/CreatorProfileEditor";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function ProfilePage() {
  return <RoleSwitch brand={<BrandProfileForm />} creator={<CreatorProfileEditor />} />;
}
