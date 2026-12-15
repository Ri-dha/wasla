import { CreatorSearch } from "@/components/brand/CreatorSearch";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function CreatorsPage() {
  return <RoleSwitch brand={<CreatorSearch />} admin={<CreatorSearch />} />;
}
