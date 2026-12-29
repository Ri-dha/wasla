import { admin } from "./api/admin";
import { applications } from "./api/applications";
import { campaigns } from "./api/campaigns";
import { creators } from "./api/creators";
import { deals } from "./api/deals";
import { deliverables } from "./api/deliverables";
import { files } from "./api/files";
import { messages } from "./api/messages";
import { dashboards } from "./api/dashboards";
import { notifications } from "./api/notifications";
import { payments } from "./api/payments";
import { profiles } from "./api/profiles";
import { reference } from "./api/reference";
import { reports } from "./api/reports";
import { session } from "./api/session";
import { settings } from "./api/settings";
import { social } from "./api/social";
import { DataError, type DataSource } from "./source";

/**
 * The groups wired to the API so far, one file each under `api/`. A method that is not listed
 * here answers `not_implemented`. Sign-up, login, logout and refresh stay with `AuthProvider`.
 */
const implemented: { [Group in keyof DataSource]?: Partial<DataSource[Group]> } = {
  session,
  reference,
  files,
  profiles,
  social,
  campaigns,
  applications,
  creators,
  deals,
  deliverables,
  payments,
  messages,
  notifications,
  settings,
  dashboards,
  admin,
  reports,
};

const notImplemented = () => Promise.reject(new DataError("not_implemented"));

export const apiSource = new Proxy(
  {},
  {
    get: (_, group: string) =>
      new Proxy((implemented as Record<string, Record<string, unknown>>)[group] ?? {}, {
        get: (methods, name: string) => methods[name] ?? notImplemented,
      }),
  },
) as DataSource;
