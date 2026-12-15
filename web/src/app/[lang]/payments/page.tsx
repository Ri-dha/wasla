import { PaymentsPage } from "@/components/deals/PaymentsPage";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function PaymentsRoute() {
  return <RoleSwitch brand={<PaymentsPage />} creator={<PaymentsPage />} />;
}
