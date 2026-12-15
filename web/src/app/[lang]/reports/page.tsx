import { BrandReports } from "@/components/reports/BrandReports";
import { CreatorReports } from "@/components/reports/CreatorReports";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function ReportsPage() {
  return <RoleSwitch brand={<BrandReports />} creator={<CreatorReports />} />;
}
