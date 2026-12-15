import { BrandDashboard } from "@/components/brand/BrandDashboard";
import { CreatorDashboard } from "@/components/creator/CreatorDashboard";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

// An admin has no page here, so RoleSwitch sends them to /admin.
export default function DashboardPage() {
  return <RoleSwitch brand={<BrandDashboard />} creator={<CreatorDashboard />} />;
}
