import type { Notification, NotificationKind, NotificationTopic } from "../../types";
import { at } from "../clock";

type Extra = Partial<Pick<Notification, "actorName" | "campaignId" | "campaignTitle" | "dealId" | "amount" | "count" | "detail">>;

const rows: Notification[] = [];

function add(
  user: string,
  kind: NotificationKind,
  topic: Notification["topic"],
  when: string,
  target: Notification["target"],
  extra: Extra,
  read = true,
) {
  rows.push({
    id: `note-${String(rows.length + 1).padStart(3, "0")}`,
    userId: `u-${user}`,
    kind,
    topic,
    createdAt: when,
    // Read a few hours after it arrived.
    readAt: read ? when.replace(/T(\d\d)/, (_, h: string) => `T${String(Math.min(Number(h) + 2, 23)).padStart(2, "0")}`) : null,
    actorName: null,
    campaignId: null,
    campaignTitle: null,
    dealId: null,
    amount: null,
    count: null,
    detail: null,
    ...extra,
    target,
  });
}

const deal = (id: string, tab: "terms" | "work" | "messages"): Notification["target"] => ({ type: "deal", id, tab });
const ramadan = { campaignId: "camp-ramadan", campaignTitle: "Ramadan skincare launch" };
const summer = { campaignId: "camp-summer", campaignTitle: "Summer sunscreen" };
const eid = { campaignId: "camp-eid", campaignTitle: "Eid gift sets" };
const winter = { campaignId: "camp-winter", campaignTitle: "Winter hydration" };
const T: Record<string, NotificationTopic> = { a: "applications", t: "terms", d: "deliverables", p: "payments", m: "messages" };

// ---------------------------------------------------------------- Sara, Noor Skincare
const sara = "noor-skincare";
add(sara, "message_received", T.m, at("2027-03-12", "08:15"), deal("deal-summer-hawre", "messages"), { actorName: "Hawre Kitchen", ...summer, dealId: "deal-summer-hawre", detail: "Can we move the due date?" }, false);
add(sara, "payment_overdue", T.p, at("2027-03-12", "06:00"), { type: "payments" }, { actorName: "Zainab Style", ...eid, dealId: "deal-eid-zainab", amount: 500000, detail: "2027-03-09" }, false);
add(sara, "terms_changed", T.t, at("2027-03-11", "17:45"), deal("deal-summer-hawre", "terms"), { actorName: "Hawre Kitchen", ...summer, dealId: "deal-summer-hawre", detail: "2" }, false);
add(sara, "applications_received", T.a, at("2027-03-11", "21:00"), { type: "applicants", id: "camp-ramadan" }, { ...ramadan, count: 5 });
add(sara, "message_received", T.m, at("2027-03-11", "12:30"), deal("deal-eid-zainab", "messages"), { actorName: "Zainab Style", ...eid, dealId: "deal-eid-zainab", detail: "The second payment was due on the 9th and I haven't seen it yet." });
add(sara, "deliverable_submitted", T.d, at("2027-03-09", "20:38"), deal("deal-ramadan-ali", "work"), { actorName: "Ali Eats", ...ramadan, dealId: "deal-ramadan-ali", detail: "1 reel, 30 to 45 seconds" });
add(sara, "dispute_raised", T.t, at("2027-03-08", "10:45"), deal("deal-winter-mariam", "terms"), { actorName: "Mariam Routine", ...winter, dealId: "deal-winter-mariam" });
add(sara, "payment_confirmed", T.p, at("2027-03-08", "09:40"), deal("deal-ramadan-ali", "work"), { actorName: "Ali Eats", ...ramadan, dealId: "deal-ramadan-ali", amount: 750000 });
add(sara, "terms_changed", T.t, at("2027-03-06", "14:20"), deal("deal-ramadan-ali", "terms"), { actorName: "Ali Eats", ...ramadan, dealId: "deal-ramadan-ali", detail: "3" });
add(sara, "invitation_accepted", T.a, at("2027-03-02", "09:15"), deal("deal-eid-lana", "terms"), { actorName: "Lana Beauty", ...eid, dealId: "deal-eid-lana" });

// ---------------------------------------------------------------- Ali Eats
const ali = "ali-eats";
const sufra = { campaignId: "camp-sufra-launch", campaignTitle: "Launch week reviews" };
add(ali, "payment_marked_paid", T.p, at("2027-03-11", "16:40"), deal("deal-sufra-ali", "work"), { actorName: "Sufra", ...sufra, dealId: "deal-sufra-ali", amount: 400000 }, false);
add(ali, "message_received", T.m, at("2027-03-11", "16:42"), deal("deal-sufra-ali", "messages"), { actorName: "Sufra", ...sufra, dealId: "deal-sufra-ali", detail: "Final payment sent, reference SF-2291." }, false);
add(ali, "application_shortlisted", T.a, at("2027-03-10", "09:00"), { type: "applications" }, { actorName: "Dijla Mills", campaignId: "camp-date-syrup", campaignTitle: "Date syrup recipes" });
add(ali, "stats_stale", "account", at("2027-03-11", "06:00"), { type: "profile" }, { detail: "tiktok" }, false);
add(ali, "payment_marked_paid", T.p, at("2027-03-07", "12:15"), deal("deal-ramadan-ali", "work"), { actorName: "Noor Skincare", ...ramadan, dealId: "deal-ramadan-ali", amount: 750000 });
add(ali, "terms_locked", T.t, at("2027-03-06", "15:06"), deal("deal-ramadan-ali", "terms"), { actorName: "Noor Skincare", ...ramadan, dealId: "deal-ramadan-ali", detail: "3" });
add(ali, "invitation_received", T.a, at("2027-03-06", "10:20"), { type: "applications" }, { actorName: "Baghdad Tea House", campaignId: "camp-iftar", campaignTitle: "Iftar specials" });
add(ali, "terms_changed", T.t, at("2027-03-05", "11:10"), deal("deal-ramadan-ali", "terms"), { actorName: "Noor Skincare", ...ramadan, dealId: "deal-ramadan-ali", detail: "2" });
add(ali, "application_accepted", T.a, at("2027-03-04", "16:30"), deal("deal-ramadan-ali", "terms"), { actorName: "Noor Skincare", ...ramadan, dealId: "deal-ramadan-ali" });
add(ali, "application_rejected", T.a, at("2027-03-01", "10:00"), { type: "applications" }, { actorName: "Iron House", campaignId: "camp-gym", campaignTitle: "Gym membership drive" });
add(ali, "deliverable_approved", T.d, at("2027-02-27", "09:00"), deal("deal-sufra-ali", "work"), { actorName: "Sufra", ...sufra, dealId: "deal-sufra-ali", detail: "Stories from the second order" });

// ---------------------------------------------------------------- Wasla admin
add("admin", "account_to_review", "account", at("2027-03-12", "07:40"), { type: "admin_users" }, { actorName: "Karbala Sweets" }, false);
add("admin", "dispute_raised", T.t, at("2027-03-11", "11:30"), { type: "admin_deal", id: "deal-gym-hawre" }, { actorName: "Iron House", campaignId: "camp-gym", campaignTitle: "Gym membership drive", dealId: "deal-gym-hawre" }, false);
add("admin", "account_to_review", "account", at("2027-03-11", "10:16"), { type: "admin_users" }, { actorName: "Rawan Vlogs" }, false);
add("admin", "account_to_review", "account", at("2027-03-11", "10:15"), { type: "admin_users" }, { actorName: "Babil Books" });
add("admin", "dispute_raised", T.t, at("2027-03-08", "10:45"), { type: "admin_deal", id: "deal-winter-mariam" }, { actorName: "Mariam Routine", ...winter, dealId: "deal-winter-mariam" });

// ---------------------------------------------------------------- other creators and brands
add("hawre-kitchen", "application_accepted", T.a, at("2027-03-10", "10:20"), deal("deal-summer-hawre", "terms"), { actorName: "Noor Skincare", ...summer, dealId: "deal-summer-hawre" });
add("hawre-kitchen", "dispute_raised", T.t, at("2027-03-11", "11:30"), deal("deal-gym-hawre", "terms"), { actorName: "Iron House", campaignId: "camp-gym", campaignTitle: "Gym membership drive", dealId: "deal-gym-hawre" }, false);
add("zainab-style", "payment_overdue", T.p, at("2027-03-10", "06:00"), { type: "payments" }, { actorName: "Noor Skincare", ...eid, dealId: "deal-eid-zainab", amount: 500000, detail: "2027-03-09" }, false);
add("zainab-style", "deliverable_approved", T.d, at("2027-03-09", "11:40"), deal("deal-eid-zainab", "work"), { actorName: "Noor Skincare", ...eid, dealId: "deal-eid-zainab", detail: "Post" });
add("zainab-style", "application_shortlisted", T.a, at("2027-03-03", "12:00"), { type: "applications" }, { actorName: "Noor Skincare", ...ramadan });
add("lana-beauty", "payment_marked_paid", T.p, at("2027-03-11", "15:30"), deal("deal-eid-lana", "work"), { actorName: "Noor Skincare", ...eid, dealId: "deal-eid-lana", amount: 400000 }, false);
add("lana-beauty", "invitation_received", T.a, at("2027-03-08", "10:00"), { type: "applications" }, { actorName: "Noor Skincare", ...ramadan }, false);
add("mariam-routine", "changes_requested", T.d, at("2027-02-10", "10:00"), deal("deal-winter-mariam", "work"), { actorName: "Noor Skincare", ...winter, dealId: "deal-winter-mariam", detail: "Stories, set of 3" });
add("iron-house", "deliverable_submitted", T.d, at("2027-03-10", "20:00"), deal("deal-gym-hawre", "work"), { actorName: "Hawre Kitchen", campaignId: "camp-gym", campaignTitle: "Gym membership drive", dealId: "deal-gym-hawre", detail: "1 TikTok video, a full session" });
add("sufra", "applications_received", T.a, at("2027-03-11", "20:00"), { type: "applicants", id: "camp-delivery" }, { campaignId: "camp-delivery", campaignTitle: "New delivery app", count: 3 }, false);
add("shanasheel-fashion", "deal_cancelled", T.t, at("2027-03-07", "15:00"), deal("deal-abaya-huda", "terms"), { actorName: "Huda Styles", campaignId: "camp-abaya", campaignTitle: "Spring abaya collection", dealId: "deal-abaya-huda" });

export function seedNotifications(): Notification[] {
  return rows.map((row) => ({ ...row }));
}
