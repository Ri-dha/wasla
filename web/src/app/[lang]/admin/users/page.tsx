import { AdminUsers } from "@/components/admin/AdminUsers";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function AdminUsersPage() {
  return <RoleSwitch admin={<AdminUsers />} />;
}
