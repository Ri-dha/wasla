import { RoleSwitch } from "@/components/shell/RoleSwitch";
import { SettingsPage } from "@/components/shell/SettingsPage";

export default function SettingsRoute() {
  return <RoleSwitch any={<SettingsPage />} />;
}
