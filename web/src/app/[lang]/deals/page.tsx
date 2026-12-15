import { DealsList } from "@/components/deals/DealsList";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function DealsPage() {
  return <RoleSwitch brand={<DealsList />} creator={<DealsList />} />;
}
