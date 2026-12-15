import { BrandCampaigns } from "@/components/brand/BrandCampaigns";
import { CampaignBrowse } from "@/components/creator/CampaignBrowse";
import { RoleSwitch } from "@/components/shell/RoleSwitch";

export default function CampaignsPage() {
  return <RoleSwitch brand={<BrandCampaigns />} creator={<CampaignBrowse />} />;
}
