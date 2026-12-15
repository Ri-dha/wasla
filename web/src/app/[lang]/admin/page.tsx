import { AdminOverview } from "@/components/admin/AdminOverview";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function AdminPage() {
  return <RoleSwitch admin={<AdminOverview />} />;
}
