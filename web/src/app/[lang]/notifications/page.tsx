import { NotificationsPage } from "@/components/shell/NotificationsPage";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function NotificationsRoute() {
  return <RoleSwitch any={<NotificationsPage />} />;
}
