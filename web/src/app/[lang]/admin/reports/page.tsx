import { AdminReports } from "@/components/reports/AdminReports";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function AdminReportsPage() {
  return <RoleSwitch admin={<AdminReports />} />;
}
