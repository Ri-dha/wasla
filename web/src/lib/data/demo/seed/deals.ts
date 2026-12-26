import type {
  Application,
  AuditEntry,
  BrandProfile,
  ContractTerms,
  CreatorProfile,
  Deal,
  DealState,
  Deliverable,
  DeliverableState,
  DeliverableType,
  FileRef,
  Message,
  Party,
  Payment,
  PaymentTrigger,
  Platform,
  SystemEvent,
  TermsInput,
  UsageRights,
} from "../../types";
import { DEMO_NOW, at } from "../clock";
import { diffTerms, viewsByDay } from "../terms";
import { brandId } from "./brands";
import { creatorId } from "./creators";
import { receiptOf, screenshotOf } from "./files";

type D = [title: string, type: DeliverableType, platform: Platform, due: string];
type P = [trigger: PaymentTrigger, thousands: number, due: string];

interface VersionSeed {
  at: string;
  by: Party | "system";
  deliverables: D[];
  price: number;
  revisions: number;
  usage: UsageRights;
  payments: P[];
  brandAccepted?: string;
  creatorAccepted?: string;
}

interface DeliverableSeed {
  state: DeliverableState;
  url?: string;
  shot?: FileRef;
  submitted?: string;
  approved?: string;
  note?: string;
  /** views, likes, comments */
  metrics?: [number, number | null, number | null];
}

interface PaymentSeed {
  state: "pending" | "marked_paid" | "confirmed";
  ref?: string;
  receipt?: boolean;
  marked?: string;
  confirmed?: string;
}

interface Chat {
  at: string;
  by: Party;
  body: string;
  attachments?: FileRef[];
  i18n?: Message["i18n"];
}

interface DealSeed {
  id: string;
  campaign: string;
  brand: string;
  creator: string;
  state: DealState;
  created: string;
  completed?: string;
  cancelled?: string;
  revisionsUsed?: number;
  versions: VersionSeed[];
  /** One per deliverable of the last version; left out while negotiating. */
  deliverables?: DeliverableSeed[];
  payments?: PaymentSeed[];
  dispute?: { by: Party; at: string; reason: string; previous: DealState };
  chat?: Chat[];
}

const IG: Platform = "instagram";
const TT: Platform = "tiktok";
const YT: Platform = "youtube";
const t = (day: string, time: string) => at(day, time);

// Arabic and Kurdish text here was written by Claude and has not had a native review.
const seeds: DealSeed[] = [
  // ---------------------------------------------------------------- Noor Skincare with Ali Eats
  {
    id: "deal-ramadan-ali",
    campaign: "camp-ramadan",
    brand: "noor-skincare",
    creator: "ali-eats",
    state: "in_review",
    created: t("2027-03-04", "16:30"),
    versions: [
      {
        at: t("2027-03-04", "16:30"),
        by: "system",
        deliverables: [
          ["1 reel, 30 to 45 seconds", "reel", IG, "2027-03-10"],
          ["3 stories with link", "story", IG, "2027-03-12"],
        ],
        price: 900,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 450, "2027-03-08"],
          ["after_approval", 450, "2027-03-21"],
        ],
      },
      {
        at: t("2027-03-05", "11:10"),
        by: "brand",
        deliverables: [
          ["1 reel, 30 to 45 seconds", "reel", IG, "2027-03-10"],
          ["3 stories with link", "story", IG, "2027-03-12"],
        ],
        price: 1300,
        revisions: 2,
        usage: "paid_ads_3m",
        payments: [
          ["on_start", 650, "2027-03-08"],
          ["after_approval", 650, "2027-03-21"],
        ],
        brandAccepted: t("2027-03-05", "11:10"),
      },
      {
        at: t("2027-03-06", "14:20"),
        by: "creator",
        deliverables: [
          ["1 reel, 30 to 45 seconds", "reel", IG, "2027-03-10"],
          ["3 stories with link", "story", IG, "2027-03-14"],
        ],
        price: 1500,
        revisions: 2,
        usage: "paid_ads_3m",
        payments: [
          ["on_start", 750, "2027-03-08"],
          ["after_approval", 750, "2027-03-21"],
        ],
        creatorAccepted: t("2027-03-06", "14:20"),
        brandAccepted: t("2027-03-06", "15:06"),
      },
    ],
    deliverables: [
      {
        state: "submitted",
        url: "https://instagram.com/reel/C4xRamadanRoutine",
        shot: screenshotOf("ali-ramadan-reel", "reel-insights.svg"),
        submitted: t("2027-03-09", "20:38"),
        metrics: [34000, 2290, 226],
      },
      { state: "todo" },
    ],
    payments: [
      { state: "confirmed", ref: "ZC-48213", receipt: true, marked: t("2027-03-07", "12:15"), confirmed: t("2027-03-08", "09:40") },
      { state: "pending" },
    ],
    chat: [
      {
        at: t("2027-03-06", "14:22"),
        by: "creator",
        body: "Salam Sara, I updated the terms. The reel takes two evenings to film, so I moved the stories to the 14th.",
      },
      { at: t("2027-03-06", "15:05"), by: "brand", body: "That works. Accepted. I'll send the product today, where should it go?" },
      { at: t("2027-03-06", "15:11"), by: "creator", body: "Karrada, near the Babylon hotel. I'll send the exact pin." },
      {
        at: t("2027-03-09", "20:40"),
        by: "creator",
        body: "The reel is up and submitted for review. Insights screenshot attached.",
        attachments: [screenshotOf("ali-ramadan-reel", "reel-insights.svg")],
      },
    ],
  },
  {
    id: "deal-winter-ali",
    campaign: "camp-winter",
    brand: "noor-skincare",
    creator: "ali-eats",
    state: "completed",
    created: t("2026-10-19", "14:00"),
    completed: t("2026-11-24", "18:20"),
    versions: [
      {
        at: t("2026-10-19", "14:00"),
        by: "system",
        deliverables: [
          ["1 reel in the kitchen", "reel", IG, "2026-11-03"],
          ["3 stories", "story", IG, "2026-11-10"],
          ["1 feed post", "post", IG, "2026-11-17"],
        ],
        price: 850,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 450, "2026-10-25"],
          ["after_approval", 400, "2026-11-25"],
        ],
        creatorAccepted: t("2026-10-19", "19:30"),
        brandAccepted: t("2026-10-20", "10:05"),
      },
    ],
    deliverables: [
      { state: "approved", url: "https://instagram.com/reel/C1xWinterHands", submitted: t("2026-11-02", "19:00"), approved: t("2026-11-03", "10:00"), metrics: [61000, 3910, 420] },
      { state: "approved", url: "https://instagram.com/stories/alieats.iq/31001", submitted: t("2026-11-09", "21:00"), approved: t("2026-11-10", "09:30"), metrics: [16000, null, null] },
      { state: "approved", url: "https://instagram.com/p/C1yWinterCream", submitted: t("2026-11-16", "18:10"), approved: t("2026-11-17", "11:00"), metrics: [21000, 1540, 122] },
    ],
    payments: [
      { state: "confirmed", ref: "ZC-30418", marked: t("2026-10-24", "11:00"), confirmed: t("2026-10-24", "17:45") },
      { state: "confirmed", ref: "ZC-33907", marked: t("2026-11-24", "10:10"), confirmed: t("2026-11-24", "18:20") },
    ],
    chat: [
      { at: t("2026-10-20", "10:08"), by: "brand", body: "Welcome, Ali. The cream goes out with the courier tomorrow. Two weeks of use before you film, please." },
      { at: t("2026-11-02", "19:02"), by: "creator", body: "Reel is live. My hands have honestly never been better, I said so on camera." },
      { at: t("2026-11-24", "18:21"), by: "creator", body: "Second payment received, thank you. Happy to work together again." },
    ],
  },
  // ---------------------------------------------------------------- Noor Skincare, other creators
  {
    id: "deal-summer-hawre",
    campaign: "camp-summer",
    brand: "noor-skincare",
    creator: "hawre-kitchen",
    state: "negotiating",
    created: t("2027-03-10", "10:20"),
    versions: [
      {
        at: t("2027-03-10", "10:20"),
        by: "system",
        deliverables: [["1 outdoor video, 60 seconds", "video", TT, "2027-04-20"]],
        price: 800,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 400, "2027-03-18"],
          ["after_approval", 400, "2027-04-27"],
        ],
        brandAccepted: t("2027-03-10", "10:20"),
      },
      {
        at: t("2027-03-11", "17:45"),
        by: "creator",
        deliverables: [["1 outdoor video, 60 seconds", "video", TT, "2027-04-25"]],
        price: 850,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 425, "2027-03-18"],
          ["after_approval", 425, "2027-05-02"],
        ],
        creatorAccepted: t("2027-03-11", "17:45"),
      },
    ],
    chat: [
      { at: t("2027-03-10", "10:25"), by: "brand", body: "Hi Hawre, glad to have you on this one. Have a look at the draft terms and change what doesn't fit." },
      {
        at: t("2027-03-11", "17:48"),
        by: "creator",
        body: "Thank you Sara. I changed the price a little and the date: the picnic season in Shaqlawa starts late April.",
        i18n: { ckb: { body: "سوپاس سارا. کەمێک نرخ و بەروارەکەم گۆڕی: وەرزی سەیران لە شەقڵاوە لە کۆتایی نیسان دەست پێدەکات." } },
      },
      { at: t("2027-03-12", "08:15"), by: "creator", body: "Can we move the due date? I'm travelling the week before and want good weather for the video." },
    ],
  },
  {
    id: "deal-eid-zainab",
    campaign: "camp-eid",
    brand: "noor-skincare",
    creator: "zainab-style",
    state: "active",
    created: t("2027-02-20", "10:00"),
    revisionsUsed: 1,
    versions: [
      {
        at: t("2027-02-20", "10:00"),
        by: "system",
        deliverables: [
          ["Reel", "reel", IG, "2027-03-04"],
          ["Stories, set of 3", "story", IG, "2027-03-06"],
          ["Post", "post", IG, "2027-03-09"],
        ],
        price: 1400,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 400, "2027-02-25"],
          ["on_date", 500, "2027-03-09"],
          ["after_approval", 500, "2027-03-25"],
        ],
      },
      {
        at: t("2027-02-21", "13:30"),
        by: "creator",
        deliverables: [
          ["Reel", "reel", IG, "2027-03-04"],
          ["Stories, set of 3", "story", IG, "2027-03-06"],
          ["Post", "post", IG, "2027-03-09"],
        ],
        price: 1400,
        revisions: 2,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 400, "2027-02-25"],
          ["on_date", 500, "2027-03-09"],
          ["after_approval", 500, "2027-03-25"],
        ],
        creatorAccepted: t("2027-02-21", "13:30"),
        brandAccepted: t("2027-02-22", "09:20"),
      },
    ],
    deliverables: [
      { state: "approved", url: "https://instagram.com/reel/C4aEidUnboxing", shot: screenshotOf("zainab-eid-reel"), submitted: t("2027-03-03", "18:30"), approved: t("2027-03-04", "10:15"), metrics: [58000, 2410, 186] },
      { state: "approved", url: "https://instagram.com/stories/zainab.style/44120", submitted: t("2027-03-05", "20:00"), approved: t("2027-03-06", "09:00"), metrics: [19000, null, null] },
      { state: "approved", url: "https://instagram.com/p/C4bEidFlatlay", submitted: t("2027-03-08", "17:00"), approved: t("2027-03-09", "11:40"), metrics: [14000, 1120, 74] },
    ],
    payments: [
      { state: "confirmed", ref: "ZC-45530", receipt: true, marked: t("2027-02-24", "14:00"), confirmed: t("2027-02-24", "19:10") },
      { state: "pending" },
      { state: "pending" },
    ],
    chat: [
      { at: t("2027-03-04", "10:16"), by: "brand", body: "The reel is lovely, approved. Could the post show the price tag more clearly than the first draft did?" },
      { at: t("2027-03-08", "17:02"), by: "creator", body: "Done, the post is up with the price in the first frame." },
      {
        at: t("2027-03-11", "12:30"),
        by: "creator",
        body: "Hello Sara, the second payment was due on the 9th and I haven't seen it yet. Could you check?",
        i18n: { ar: { body: "مرحباً سارة، الدفعة الثانية كانت مستحقة يوم ٩ ولم تصلني بعد. ممكن تتأكدين؟" } },
      },
    ],
  },
  {
    id: "deal-eid-lana",
    campaign: "camp-eid",
    brand: "noor-skincare",
    creator: "lana-beauty",
    state: "active",
    created: t("2027-03-02", "09:15"),
    versions: [
      {
        at: t("2027-03-02", "09:15"),
        by: "system",
        deliverables: [
          ["Reel", "reel", IG, "2027-03-07"],
          ["Stories, set of 3", "story", IG, "2027-03-10"],
        ],
        price: 800,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 400, "2027-03-04"],
          ["after_approval", 400, "2027-03-11"],
        ],
        creatorAccepted: t("2027-03-02", "09:15"),
        brandAccepted: t("2027-03-02", "11:00"),
      },
    ],
    deliverables: [
      { state: "approved", url: "https://instagram.com/reel/C4cEidGiftLana", shot: screenshotOf("lana-eid-reel"), submitted: t("2027-03-06", "19:20"), approved: t("2027-03-07", "09:30"), metrics: [31000, 3480, 402] },
      { state: "approved", url: "https://instagram.com/stories/lana.beauty/51877", submitted: t("2027-03-09", "21:10"), approved: t("2027-03-10", "10:00"), metrics: [9000, null, null] },
    ],
    payments: [
      { state: "confirmed", ref: "ZC-46810", marked: t("2027-03-04", "10:00"), confirmed: t("2027-03-04", "16:00") },
      { state: "marked_paid", ref: "ZC-48877", receipt: true, marked: t("2027-03-11", "15:30") },
    ],
    chat: [
      { at: t("2027-03-02", "11:02"), by: "brand", body: "Thank you for accepting the invitation, Lana. The three sets are on their way to Erbil." },
      { at: t("2027-03-11", "15:32"), by: "brand", body: "Second payment sent just now, reference ZC-48877. Please confirm when it arrives." },
    ],
  },
  {
    id: "deal-winter-saraglow",
    campaign: "camp-winter",
    brand: "noor-skincare",
    creator: "sara-glow",
    state: "completed",
    created: t("2026-12-27", "11:00"),
    completed: t("2027-01-20", "13:00"),
    versions: [
      {
        at: t("2026-12-27", "11:00"),
        by: "system",
        deliverables: [
          ["Reel after two weeks", "reel", IG, "2027-01-09"],
          ["Stories, set of 3", "story", IG, "2027-01-15"],
        ],
        price: 600,
        revisions: 1,
        usage: "creator_only",
        payments: [["after_approval", 600, "2027-01-20"]],
        creatorAccepted: t("2026-12-27", "20:00"),
        brandAccepted: t("2026-12-28", "09:45"),
      },
    ],
    deliverables: [
      { state: "approved", url: "https://instagram.com/reel/C2dWinterGlow", shot: screenshotOf("saraglow-winter-reel"), submitted: t("2027-01-08", "18:00"), approved: t("2027-01-09", "10:00"), metrics: [36000, 1620, 180] },
      { state: "approved", url: "https://instagram.com/stories/sara.glow/40233", submitted: t("2027-01-14", "20:30"), approved: t("2027-01-15", "09:10"), metrics: [12000, null, null] },
    ],
    payments: [{ state: "confirmed", ref: "ZC-41077", receipt: true, marked: t("2027-01-19", "12:00"), confirmed: t("2027-01-20", "13:00") }],
  },
  {
    id: "deal-winter-mariam",
    campaign: "camp-winter",
    brand: "noor-skincare",
    creator: "mariam-routine",
    state: "disputed",
    created: t("2026-12-30", "12:00"),
    revisionsUsed: 1,
    versions: [
      {
        at: t("2026-12-30", "12:00"),
        by: "system",
        deliverables: [
          ["Reel after two weeks", "reel", IG, "2027-01-20"],
          ["Stories, set of 3", "story", IG, "2027-02-10"],
        ],
        price: 500,
        revisions: 1,
        usage: "creator_only",
        payments: [
          ["on_start", 250, "2027-01-06"],
          ["on_date", 250, "2027-02-01"],
        ],
      },
      {
        at: t("2027-01-02", "16:00"),
        by: "brand",
        deliverables: [
          ["Reel after two weeks", "reel", IG, "2027-01-20"],
          ["Stories, set of 3", "story", IG, "2027-02-10"],
        ],
        price: 500,
        revisions: 1,
        usage: "creator_only",
        payments: [
          ["on_start", 250, "2027-01-06"],
          ["after_approval", 250, "2027-03-01"],
        ],
        brandAccepted: t("2027-01-02", "16:00"),
        creatorAccepted: t("2027-01-03", "10:30"),
      },
    ],
    deliverables: [
      { state: "approved", url: "https://instagram.com/reel/C2eDormRoutine", submitted: t("2027-01-19", "22:00"), approved: t("2027-01-20", "12:00"), metrics: [22000, 1010, 134] },
      { state: "changes_requested", url: "https://instagram.com/stories/mariam.routine/39110", submitted: t("2027-02-09", "21:00"), note: "The stories don't show the product name. Please add one story with the jar and the link." },
    ],
    payments: [
      { state: "confirmed", ref: "ZC-39002", marked: t("2027-01-06", "10:00"), confirmed: t("2027-01-06", "18:00") },
      { state: "marked_paid", ref: "ZC-47102", receipt: true, marked: t("2027-03-01", "11:20") },
    ],
    dispute: {
      by: "creator",
      at: t("2027-03-08", "10:45"),
      reason: "The brand marked payment 2 as paid on 1 March but nothing arrived.",
      previous: "active",
    },
    chat: [
      { at: t("2027-03-01", "11:22"), by: "brand", body: "Payment 2 sent, reference ZC-47102." },
      { at: t("2027-03-04", "09:00"), by: "creator", body: "I checked my wallet and my bank, there is nothing from Noor since January. Can you send the receipt?" },
      { at: t("2027-03-05", "14:10"), by: "brand", body: "Receipt attached to the payment. It shows as delivered on our side.", attachments: [receiptOf("ZC-47102")] },
      { at: t("2027-03-08", "10:40"), by: "creator", body: "The number on that receipt is not my wallet. I'm raising this with Wasla." },
    ],
  },
  // ---------------------------------------------------------------- Ali Eats with other brands
  {
    id: "deal-sufra-ali",
    campaign: "camp-sufra-launch",
    brand: "sufra",
    creator: "ali-eats",
    state: "active",
    created: t("2027-02-08", "10:00"),
    versions: [
      {
        at: t("2027-02-08", "10:00"),
        by: "system",
        deliverables: [
          ["1 TikTok video, two orders", "video", TT, "2027-02-23"],
          ["Stories from the second order", "story", IG, "2027-02-25"],
        ],
        price: 1200,
        revisions: 2,
        usage: "paid_ads_3m",
        payments: [
          ["on_start", 400, "2027-02-15"],
          ["on_date", 400, "2027-02-24"],
          ["after_approval", 400, "2027-03-12"],
        ],
        creatorAccepted: t("2027-02-09", "12:00"),
        brandAccepted: t("2027-02-10", "09:00"),
      },
    ],
    deliverables: [
      { state: "approved", url: "https://tiktok.com/@alieats/video/7340011223344", shot: screenshotOf("ali-sufra-video"), submitted: t("2027-02-22", "21:15"), approved: t("2027-02-23", "10:00"), metrics: [51000, 4610, 388] },
      { state: "approved", url: "https://instagram.com/stories/alieats.iq/50712", submitted: t("2027-02-26", "22:00"), approved: t("2027-02-27", "09:00"), metrics: [8000, null, null] },
    ],
    payments: [
      { state: "confirmed", ref: "SF-2114", marked: t("2027-02-14", "13:00"), confirmed: t("2027-02-14", "20:00") },
      { state: "confirmed", ref: "SF-2203", marked: t("2027-02-27", "16:00"), confirmed: t("2027-02-28", "10:30") },
      { state: "marked_paid", ref: "SF-2291", receipt: true, marked: t("2027-03-11", "16:40") },
    ],
    chat: [
      { at: t("2027-02-23", "10:02"), by: "brand", body: "51 thousand views in a day. Approved, and thank you for mentioning the late rider, we fixed that zone." },
      { at: t("2027-02-27", "16:02"), by: "brand", body: "Sorry the second payment is three days late, finance was closed for the holiday." },
      { at: t("2027-03-11", "16:42"), by: "brand", body: "Final payment sent, reference SF-2291. Please confirm so we can close the deal." },
    ],
  },
  {
    id: "deal-bth-ali",
    campaign: "camp-bth-winter",
    brand: "baghdad-tea-house",
    creator: "ali-eats",
    state: "completed",
    created: t("2027-01-14", "10:00"),
    completed: t("2027-01-31", "19:00"),
    versions: [
      {
        at: t("2027-01-14", "10:00"),
        by: "system",
        deliverables: [["1 reel, five chais ranked", "reel", IG, "2027-01-31"]],
        price: 900,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 450, "2027-01-20"],
          ["after_approval", 450, "2027-02-05"],
        ],
        creatorAccepted: t("2027-01-15", "11:00"),
        brandAccepted: t("2027-01-16", "09:30"),
      },
    ],
    deliverables: [{ state: "approved", url: "https://instagram.com/reel/C3fFiveChais", submitted: t("2027-01-30", "18:45"), approved: t("2027-01-31", "10:20"), metrics: [18000, 990, 108] }],
    payments: [
      { state: "confirmed", ref: "BT-0117", marked: t("2027-01-18", "12:00"), confirmed: t("2027-01-18", "15:00") },
      { state: "confirmed", ref: "BT-0131", marked: t("2027-01-31", "13:00"), confirmed: t("2027-01-31", "19:00") },
    ],
  },
  {
    id: "deal-dm-ali",
    campaign: "camp-dm-breakfast",
    brand: "dijla-mills",
    creator: "ali-eats",
    state: "completed",
    created: t("2026-12-12", "10:00"),
    completed: t("2027-01-13", "11:00"),
    versions: [
      {
        at: t("2026-12-12", "10:00"),
        by: "system",
        deliverables: [["1 YouTube video, winter breakfast", "video", YT, "2027-01-15"]],
        price: 1050,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [["on_start", 1050, "2026-12-20"]],
        creatorAccepted: t("2026-12-13", "18:00"),
        brandAccepted: t("2026-12-15", "09:00"),
      },
    ],
    // Ali's YouTube channel is not connected to Wasla, so the post has no numbers.
    deliverables: [{ state: "approved", url: "https://youtube.com/watch?v=dIbIsWrAsHi1", submitted: t("2027-01-12", "17:00"), approved: t("2027-01-13", "11:00") }],
    payments: [{ state: "confirmed", ref: "DM-5520", marked: t("2026-12-19", "10:00"), confirmed: t("2026-12-19", "14:30") }],
  },
  // ---------------------------------------------------------------- the rest of the platform
  {
    id: "deal-gym-hawre",
    campaign: "camp-gym",
    brand: "iron-house",
    creator: "hawre-kitchen",
    state: "disputed",
    created: t("2027-02-24", "10:00"),
    revisionsUsed: 1,
    versions: [
      {
        at: t("2027-02-24", "10:00"),
        by: "system",
        deliverables: [["1 TikTok video, a full session", "video", TT, "2027-03-08"]],
        price: 700,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 350, "2027-03-01"],
          ["after_approval", 350, "2027-03-18"],
        ],
        creatorAccepted: t("2027-02-24", "18:00"),
        brandAccepted: t("2027-02-25", "09:00"),
      },
    ],
    deliverables: [
      { state: "submitted", url: "https://tiktok.com/@hawrekitchen/video/7341199887766", shot: screenshotOf("hawre-gym-video"), submitted: t("2027-03-10", "20:00"), metrics: [27000, 2260, 190] },
    ],
    payments: [{ state: "confirmed", ref: "IH-0301", marked: t("2027-03-01", "10:00"), confirmed: t("2027-03-01", "13:00") }, { state: "pending" }],
    dispute: {
      by: "brand",
      at: t("2027-03-11", "11:30"),
      reason: "The video shows another gym's logo on the creator's shirt. We asked for a re-shoot and he refused; the one revision is used up.",
      previous: "in_review",
    },
    chat: [
      { at: t("2027-03-07", "09:00"), by: "brand", body: "The first cut has a competitor's logo on your shirt for the whole video. We need it re-shot." },
      { at: t("2027-03-10", "20:02"), by: "creator", body: "I blurred the logo and re-uploaded. A full re-shoot was not in the terms." },
      { at: t("2027-03-11", "11:28"), by: "brand", body: "The blur is still readable. We are asking Wasla to look at this." },
    ],
  },
  {
    id: "deal-abaya-huda",
    campaign: "camp-abaya",
    brand: "shanasheel-fashion",
    creator: "huda-styles",
    state: "cancelled",
    created: t("2027-03-04", "10:00"),
    cancelled: t("2027-03-07", "15:00"),
    versions: [
      {
        at: t("2027-03-04", "10:00"),
        by: "system",
        deliverables: [
          ["1 reel, two looks", "reel", IG, "2027-04-08"],
          ["1 feed post", "post", IG, "2027-04-10"],
        ],
        price: 1000,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 500, "2027-03-12"],
          ["after_approval", 500, "2027-04-17"],
        ],
        brandAccepted: t("2027-03-04", "10:00"),
      },
    ],
    chat: [
      { at: t("2027-03-06", "13:00"), by: "creator", body: "I've just signed an exclusive with another abaya label for April, so I have to step back. I'm sorry." },
      { at: t("2027-03-07", "14:58"), by: "brand", body: "Understood, thank you for telling us early. I'll cancel the deal." },
    ],
  },
  {
    id: "deal-oud-tabarek",
    campaign: "camp-oud",
    brand: "layali-perfumes",
    creator: "tabarek-makeup",
    state: "active",
    created: t("2027-03-09", "10:00"),
    versions: [
      {
        at: t("2027-03-09", "10:00"),
        by: "system",
        deliverables: [["1 reel, the gift moment", "reel", IG, "2027-04-02"]],
        price: 1000,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 500, "2027-03-12"],
          ["after_approval", 500, "2027-04-09"],
        ],
        creatorAccepted: t("2027-03-09", "20:00"),
        brandAccepted: t("2027-03-10", "09:00"),
      },
    ],
    deliverables: [{ state: "todo" }],
    payments: [{ state: "confirmed", ref: "LP-0310", marked: t("2027-03-10", "12:00"), confirmed: t("2027-03-10", "18:00") }, { state: "pending" }],
  },
  {
    id: "deal-sufra-omar",
    campaign: "camp-sufra-launch",
    brand: "sufra",
    creator: "omar-eats-basra",
    state: "completed",
    created: t("2027-02-06", "10:00"),
    completed: t("2027-02-26", "12:00"),
    versions: [
      {
        at: t("2027-02-06", "10:00"),
        by: "system",
        deliverables: [["1 TikTok video, a visitor orders in", "video", TT, "2027-02-20"]],
        price: 900,
        revisions: 1,
        usage: "organic_repost_3m",
        payments: [
          ["on_start", 450, "2027-02-12"],
          ["after_approval", 450, "2027-02-27"],
        ],
        creatorAccepted: t("2027-02-06", "19:00"),
        brandAccepted: t("2027-02-07", "09:00"),
      },
    ],
    deliverables: [{ state: "approved", url: "https://tiktok.com/@omareatsbasra/video/7339900112233", submitted: t("2027-02-19", "20:00"), approved: t("2027-02-20", "10:00"), metrics: [94000, 7120, 610] }],
    payments: [
      { state: "confirmed", ref: "SF-2098", marked: t("2027-02-11", "12:00"), confirmed: t("2027-02-11", "16:00") },
      { state: "confirmed", ref: "SF-2188", marked: t("2027-02-25", "12:00"), confirmed: t("2027-02-26", "12:00") },
    ],
  },
];

export interface DealSeedResult {
  deals: Deal[];
  terms: ContractTerms[];
  deliverables: Deliverable[];
  payments: Payment[];
  messages: Message[];
  audit: AuditEntry[];
}

const toInput = (v: VersionSeed): TermsInput => ({
  deliverables: v.deliverables.map(([title, type, platform, dueDate]) => ({ title, type, platform, dueDate })),
  price: v.price * 1000,
  revisions: v.revisions,
  usageRights: v.usage,
  payments: v.payments.map(([trigger, thousands, dueDate]) => ({ trigger, amount: thousands * 1000, dueDate })),
});

export function seedDeals(applications: Application[], brands: BrandProfile[], creators: CreatorProfile[]): DealSeedResult {
  const out: DealSeedResult = { deals: [], terms: [], deliverables: [], payments: [], messages: [], audit: [] };

  for (const seed of seeds) {
    const brand = brands.find((b) => b.id === brandId(seed.brand))!;
    const creator = creators.find((c) => c.id === creatorId(seed.creator))!;
    const application = applications.find((a) => a.campaignId === seed.campaign && a.creatorId === creator.id);
    if (!application) throw new Error(`Deal ${seed.id} has no application`);
    const names = { brand: `${brand.contactName}, ${brand.name}`, creator: creator.displayName, system: "Wasla" };
    const userIds = { brand: brand.userId, creator: creator.userId };
    const lines: Message[] = [];
    const system = (when: string, event: SystemEvent, params: Record<string, string | number>, by: Party | null) =>
      lines.push({
        id: "",
        dealId: seed.id,
        kind: "system",
        authorUserId: by ? userIds[by] : null,
        authorParty: by,
        authorName: by ? names[by] : names.system,
        body: "",
        attachments: [],
        createdAt: when,
        system: { event, params },
      });
    const audit = (entity: AuditEntry["entity"], entityId: string, from: string | null, to: string, by: Party | null, when: string) =>
      out.audit.push({
        id: `audit-${String(out.audit.length + 1).padStart(4, "0")}`,
        dealId: seed.id,
        entity,
        entityId,
        from,
        to,
        byUserId: by ? userIds[by] : null,
        byName: by ? names[by] : names.system,
        at: when,
      });

    // ---- terms versions
    let lockedVersion: number | null = null;
    let startedAt: string | null = null;
    let previous: TermsInput | null = null;
    seed.versions.forEach((v, i) => {
      const version = i + 1;
      const input = toInput(v);
      const isLast = i === seed.versions.length - 1;
      const both = isLast && v.brandAccepted && v.creatorAccepted;
      const lockedAt = both ? (v.brandAccepted! > v.creatorAccepted! ? v.brandAccepted! : v.creatorAccepted!) : null;
      if (lockedAt) {
        lockedVersion = version;
        startedAt = lockedAt;
      }
      out.terms.push({
        id: `${seed.id}-v${version}`,
        dealId: seed.id,
        version,
        ...input,
        editedBy: v.by,
        editedByUserId: v.by === "system" ? null : userIds[v.by],
        createdAt: v.at,
        acceptedByBrandAt: v.brandAccepted ?? null,
        acceptedByCreatorAt: v.creatorAccepted ?? null,
        lockedAt,
        changes: previous ? diffTerms(previous, input) : [],
      });
      if (version === 1) {
        const opening = { source: application.origin, actor: names.creator, amount: application.proposedPrice ?? input.price };
        system(v.at, "deal_created", application.origin === "application" && application.pitch ? { ...opening, pitch: application.pitch } : opening, "creator");
      }
      else system(v.at, "terms_edited", { version, actor: names[v.by] }, v.by === "system" ? null : v.by);
      audit("terms", `${seed.id}-v${version}`, version === 1 ? null : `v${version - 1}`, `v${version}`, v.by === "system" ? null : v.by, v.at);
      if (lockedAt) {
        system(lockedAt, "terms_locked", { version }, null);
        audit("deal", seed.id, "negotiating", "active", null, lockedAt);
      }
      previous = input;
    });
    const last = toInput(seed.versions[seed.versions.length - 1]);

    // ---- deliverables
    (seed.deliverables ?? []).forEach((d, i) => {
      const spec = last.deliverables[i];
      const id = `${seed.id}-d${i + 1}`;
      out.deliverables.push({
        id,
        dealId: seed.id,
        ...spec,
        state: d.state,
        postUrl: d.url ?? null,
        screenshot: d.shot ?? null,
        submittedAt: d.submitted ?? null,
        approvedAt: d.approved ?? null,
        changeNote: d.note ?? null,
        metrics: d.metrics
          ? { views: d.metrics[0], likes: d.metrics[1], comments: d.metrics[2], viewsByDay: viewsByDay(d.metrics[0]), readAt: at(DEMO_NOW.slice(0, 10), "06:00") }
          : null,
      });
      if (d.submitted) {
        system(d.submitted, "deliverable_submitted", { actor: names.creator, title: spec.title }, "creator");
        audit("deliverable", id, "todo", "submitted", "creator", d.submitted);
      }
      if (d.approved) {
        system(d.approved, "deliverable_approved", { actor: names.brand, title: spec.title }, "brand");
        audit("deliverable", id, "submitted", "approved", "brand", d.approved);
      }
    });

    // ---- payments
    (seed.payments ?? []).forEach((p, i) => {
      const spec = last.payments[i];
      const id = `${seed.id}-p${i + 1}`;
      out.payments.push({
        id,
        dealId: seed.id,
        sequence: i + 1,
        amount: spec.amount,
        currency: "IQD",
        dueDate: spec.dueDate,
        state: p.state,
        trigger: spec.trigger,
        reference: p.ref ?? null,
        receipt: p.receipt && p.ref ? receiptOf(p.ref) : null,
        markedPaidAt: p.marked ?? null,
        confirmedAt: p.confirmed ?? null,
        notReceivedNote: null,
      });
      if (p.marked) {
        system(p.marked, "payment_marked_paid", { actor: names.brand, amount: spec.amount, sequence: i + 1 }, "brand");
        audit("payment", id, "pending", "marked_paid", "brand", p.marked);
      }
      if (p.confirmed) {
        system(p.confirmed, "payment_confirmed", { actor: names.creator, amount: spec.amount, sequence: i + 1 }, "creator");
        audit("payment", id, "marked_paid", "confirmed", "creator", p.confirmed);
      }
    });

    if (seed.completed) {
      system(seed.completed, "deal_completed", {}, null);
      audit("deal", seed.id, "active", "completed", null, seed.completed);
    }
    if (seed.cancelled) {
      system(seed.cancelled, "deal_cancelled", { actor: names.brand }, "brand");
      audit("deal", seed.id, "negotiating", "cancelled", "brand", seed.cancelled);
    }
    if (seed.dispute) {
      system(seed.dispute.at, "dispute_raised", { actor: names[seed.dispute.by] }, seed.dispute.by);
      audit("deal", seed.id, seed.dispute.previous, "disputed", seed.dispute.by, seed.dispute.at);
    }

    for (const chat of seed.chat ?? []) {
      lines.push({
        id: "",
        dealId: seed.id,
        kind: "user",
        authorUserId: userIds[chat.by],
        authorParty: chat.by,
        authorName: names[chat.by],
        body: chat.body,
        attachments: chat.attachments ?? [],
        createdAt: chat.at,
        system: null,
        ...(chat.i18n ? { i18n: chat.i18n } : {}),
      });
    }
    lines
      .sort((a, b) => a.createdAt.localeCompare(b.createdAt))
      .forEach((line, i) => out.messages.push({ ...line, id: `${seed.id}-m${String(i + 1).padStart(2, "0")}` }));

    out.deals.push({
      id: seed.id,
      campaignId: seed.campaign,
      brandId: brand.id,
      creatorId: creator.id,
      applicationId: application.id,
      state: seed.state,
      currentVersion: seed.versions.length,
      lockedVersion,
      totalPrice: last.price,
      revisionsUsed: seed.revisionsUsed ?? 0,
      createdAt: seed.created,
      startedAt,
      completedAt: seed.completed ?? null,
      cancelledAt: seed.cancelled ?? null,
      dispute: seed.dispute
        ? {
            raisedBy: seed.dispute.by,
            raisedByUserId: userIds[seed.dispute.by],
            reason: seed.dispute.reason,
            raisedAt: seed.dispute.at,
            previousState: seed.dispute.previous,
            settledAt: null,
            outcome: null,
            adminNote: null,
          }
        : null,
    });
  }

  return out;
}
