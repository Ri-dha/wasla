import { CampaignEditor } from "@/components/brand/CampaignEditor";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function CampaignNewPage() {
  return <RoleSwitch brand={<CampaignEditor />} />;
}
