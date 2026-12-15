import { MyApplications } from "@/components/creator/MyApplications";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function ApplicationsPage() {
  return <RoleSwitch creator={<MyApplications />} />;
}
