import type { DataSource } from "../source";
import { brandProfileMethods } from "./profilesBrand";
import { creatorProfileMethods } from "./profilesCreator";
import { documentMethods } from "./profilesDocument";

export const profiles: Partial<DataSource["profiles"]> = { ...documentMethods, ...brandProfileMethods, ...creatorProfileMethods };
