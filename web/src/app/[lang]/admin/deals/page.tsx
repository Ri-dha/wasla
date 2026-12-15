import { AdminDeals } from "@/components/admin/AdminDeals";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function AdminDealsPage() {
  return <RoleSwitch admin={<AdminDeals />} />;
}
