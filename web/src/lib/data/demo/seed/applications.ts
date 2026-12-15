import type { Application, ApplicationState, Campaign, CreatorProfile, SocialAccount, StatsSnapshot, User } from "../../types";
import { addDays, at, dayOf, daysBetween } from "../clock";
import { creatorId } from "./creators";

/** Small seeded generator (mulberry32) so the filler rows are the same on every run. */
export function seededRandom(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

interface Explicit {
  campaign: string;
  creator: string;
  state: ApplicationState;
  /** Thousands of IQD; null for an unanswered invitation. */
  price: number | null;
  day: string;
  time?: string;
  pitch?: string;
  pitchI18n?: Application["i18n"];
  decided?: string;
  unseen?: boolean;
  invited?: boolean;
  deal?: string;
}

const e = (
  campaign: string,
  creator: string,
  state: ApplicationState,
  price: number | null,
  day: string,
  extra: Partial<Explicit> = {},
): Explicit => ({ campaign, creator, state, price, day, ...extra });

// Arabic and Kurdish text here was written by Claude and has not had a native review.
const explicit: Explicit[] = [
  // ---------------------------------------------------------- Ramadan skincare launch (Noor)
  e("camp-ramadan", "ali-eats", "accepted", 900, "2027-03-04", {
    time: "10:05",
    decided: "2027-03-04T16:30:00+03:00",
    deal: "deal-ramadan-ali",
    pitch:
      "I break my fast on camera every evening in Ramadan. I'd film a 30-second evening routine with the cleanser after iftar, in Baghdadi Arabic, plus three stories with a swipe-up.",
    pitchI18n: {
      ar: { pitch: "أفطر أمام الكاميرا كل مساء في رمضان. سأصوّر روتيناً مسائياً من ٣٠ ثانية مع الغسول بعد الإفطار باللهجة البغدادية، مع ثلاث ستوريات برابط." },
    },
  }),
  e("camp-ramadan", "zainab-style", "shortlisted", 1400, "2027-03-02", {
    decided: "2027-03-03T12:00:00+03:00",
    pitch:
      "My followers ask about my evening routine every Ramadan. I'd film it as a get-unready-with-me after taraweeh and keep the cleanser on screen for the full first step.",
    pitchI18n: { ar: { pitch: "متابعاتي يسألن عن روتيني المسائي كل رمضان. سأصوّره بعد التراويح وأُبقي الغسول ظاهراً طوال الخطوة الأولى." } },
  }),
  e("camp-ramadan", "tara-skin", "shortlisted", 900, "2027-03-03", {
    decided: "2027-03-05T10:00:00+03:00",
    pitch: "As a pharmacist I can explain in Kurdish why a gentle cleanser matters when you fast and drink less water. One reel, three stories.",
  }),
  e("camp-ramadan", "sara-glow", "shortlisted", 650, "2027-03-03", {
    decided: "2027-03-05T10:02:00+03:00",
    pitch: "I already use your ceramide cream, so this fits my routine. I'd film at my own sink, no studio lights.",
  }),
  e("camp-ramadan", "huda-styles", "shortlisted", 1300, "2027-03-05", {
    decided: "2027-03-06T09:40:00+03:00",
    pitch: "A reel on Instagram and the same cut on TikTok for one price. I'd film it as part of getting ready for a family iftar.",
  }),
  e("camp-ramadan", "hawre-kitchen", "applied", 650, "2027-03-06", {
    pitch: "I cook iftar on TikTok every day. After the kitchen I'd show how I wash the smoke and oil off my face. In Kurdish, short and funny.",
    pitchI18n: { ckb: { pitch: "هەموو ڕۆژێک لە تیکتۆک بەربانگ ئامادە دەکەم. دوای چێشتخانە پیشان دەدەم چۆن دووکەڵ و ڕۆن لە دەموچاوم دەشۆم. بە کوردی، کورت و خۆش." } },
  }),
  e("camp-ramadan", "mariam-routine", "applied", 500, "2027-03-05", {
    pitch: "Students are my audience and this price point suits them. I'd do the routine before suhoor study sessions.",
  }),
  e("camp-ramadan", "dana-notes", "applied", 400, "2027-03-07", {
    pitch: "I'm new and my account isn't connected yet, but I film calm evening routines and would love to make this one.",
  }),
  e("camp-ramadan", "fatima-home", "applied", 600, "2027-03-07", {
    pitch: "An evening routine after the children sleep. Mothers will recognise it.",
  }),
  ...(
    [
      ["dina-diaries", 800, "2027-03-09"],
      ["nada-mama", 850, "2027-03-09"],
      ["tabarek-makeup", 1500, "2027-03-10"],
      ["layla-looks", 1100, "2027-03-10"],
      ["helin-home", 600, "2027-03-10"],
      ["shene-fit", 550, "2027-03-11"],
      ["shilan-cooks", 700, "2027-03-11"],
      ["noor-bakes", 500, "2027-03-11"],
      ["shahad-sweets", 750, "2027-03-11"],
      ["mina-minimal", 400, "2027-03-09"],
      ["zahraa-crafts", 450, "2027-03-10"],
      ["jwan-studies", 400, "2027-03-11"],
      ["ruqaya-wellness", 500, "2027-03-11"],
      ["baran-vlogs", 450, "2027-03-11"],
    ] as [string, number, string][]
  ).map(([creator, price, day]) => e("camp-ramadan", creator, "applied", price, day, { unseen: true })),
  ...["karwan-laughs", "ahmed-plays", "mustafa-drives", "zana-music", "yusuf-tech"].map((creator, i) =>
    e("camp-ramadan", creator, "rejected", 700 + i * 100, "2027-03-01", { decided: "2027-03-03T11:00:00+03:00" }),
  ),
  e("camp-ramadan", "lana-beauty", "invited", null, "2027-03-08", { invited: true }),
  e("camp-ramadan", "rana-reads", "invited", null, "2027-03-10", { invited: true }),

  // ---------------------------------------------------------- Summer sunscreen (Noor)
  e("camp-summer", "hawre-kitchen", "accepted", 800, "2027-03-09", {
    decided: "2027-03-10T10:20:00+03:00",
    deal: "deal-summer-hawre",
    pitch: "I film outdoors all summer at picnics in Shaqlawa. I'd wear the sunscreen through a full day of grilling and show my face at sunset.",
  }),
  e("camp-summer", "ali-eats", "applied", 850, "2027-03-11", {
    time: "13:40",
    pitch: "Street food in July means standing next to a grill at noon. I'd take the sunscreen on a full food crawl and check in at every stop.",
  }),
  e("camp-summer", "rebin-travels", "shortlisted", 1200, "2027-03-08", {
    decided: "2027-03-09T15:00:00+03:00",
    pitch: "A full hiking day near Rawanduz with the sunscreen, shot for YouTube with a short reel cut for Instagram.",
  }),
  e("camp-summer", "kawa-outdoors", "applied", 750, "2027-03-09", { pitch: "A cycling day in the sun, start to finish, with honest notes on sweat and reapplying." }),
  e("camp-summer", "sara-glow", "applied", 800, "2027-03-10", { pitch: "Sunscreen under makeup in Baghdad's heat is my most-asked question. I'd test it for a week first." }),
  e("camp-summer", "dina-diaries", "applied", 900, "2027-03-10", { pitch: "A day out at the park with my kids, sunscreen for all three of us." }),

  // ---------------------------------------------------------- Eid gift sets (Noor)
  e("camp-eid", "zainab-style", "accepted", 1400, "2027-02-18", {
    decided: "2027-02-20T10:00:00+03:00",
    deal: "deal-eid-zainab",
    pitch: "I'd unbox all three sets, then wrap one for my sister on camera. Reel, stories and a styled flat-lay post.",
  }),
  e("camp-eid", "lana-beauty", "accepted", 800, "2027-02-27", {
    invited: true,
    decided: "2027-03-02T09:15:00+03:00",
    deal: "deal-eid-lana",
  }),

  // ---------------------------------------------------------- Winter hydration (Noor)
  e("camp-winter", "ali-eats", "accepted", 850, "2026-10-18", {
    decided: "2026-10-19T14:00:00+03:00",
    deal: "deal-winter-ali",
    pitch: "Not a beauty creator, but my hands crack every winter from washing up after shoots. I'd make it part of my kitchen routine.",
  }),
  e("camp-winter", "sara-glow", "accepted", 600, "2026-12-20", {
    decided: "2026-12-27T11:00:00+03:00",
    deal: "deal-winter-saraglow",
    pitch: "Two weeks of use, then a reel with what changed. I won't use a filter.",
  }),
  e("camp-winter", "mariam-routine", "accepted", 500, "2026-12-22", {
    decided: "2026-12-30T12:00:00+03:00",
    deal: "deal-winter-mariam",
    pitch: "Heaters in the dorm dry my skin badly. I'd document two weeks and show the routine.",
  }),

  // ---------------------------------------------------------- other brands
  e("camp-iftar", "ali-eats", "invited", null, "2027-03-06", { invited: true }),
  e("camp-iftar", "hassan-grills", "applied", 800, "2027-03-05", { pitch: "I'd judge the grill platter the way I judge every grill: charcoal, salt, bread." }),
  e("camp-iftar", "omar-eats-basra", "applied", 700, "2027-03-07", { pitch: "A Basrawi tries a Baghdadi iftar. I'm in Baghdad the week of the 20th." }),
  e("camp-iftar", "sajjad-street", "shortlisted", 600, "2027-03-04", {
    decided: "2027-03-08T10:00:00+03:00",
    pitch: "From a 1,000-dinar falafel to a full iftar table: I'd film the contrast.",
    pitchI18n: { ar: { pitch: "من فلافل بألف دينار إلى مائدة إفطار كاملة: سأصوّر الفرق." } },
  }),
  e("camp-delivery", "ali-eats", "applied", 700, "2027-03-10", {
    time: "19:20",
    pitch: "I order in more than I admit. I'd order kubba from Karrada at the busiest hour and time it door to door.",
  }),
  e("camp-date-syrup", "ali-eats", "shortlisted", 1100, "2027-03-08", {
    time: "11:30",
    decided: "2027-03-10T09:00:00+03:00",
    pitch: "Date syrup wings and my mother's dibis w rashi cake. I worked with you in December and the breakfast video did well.",
  }),
  e("camp-coffee", "ali-eats", "applied", 500, "2027-03-11", {
    time: "09:10",
    pitch: "I'm in Erbil that weekend for a food festival. I'd film in Arabic with Kurdish captions.",
  }),
  e("camp-coffee", "saman-bites", "applied", 450, "2027-03-09", {
    pitch: "I live ten minutes from the new shop. Opening day, first cup, in Kurdish.",
    pitchI18n: { ckb: { pitch: "دە خولەک لە لقە نوێیەکەوە دوورم. ڕۆژی کردنەوە، یەکەم کوپ، بە کوردی." } },
  }),
  e("camp-coffee", "helin-home", "shortlisted", 500, "2027-03-09", {
    decided: "2027-03-10T16:00:00+03:00",
    pitch: "I'd film the interior as much as the coffee. My audience loves a well-designed space.",
  }),
  e("camp-abaya", "huda-styles", "accepted", 1000, "2027-03-02", {
    decided: "2027-03-04T10:00:00+03:00",
    deal: "deal-abaya-huda",
    pitch: "Two looks, one day and one evening, shot on Abu Nuwas at golden hour.",
  }),
  e("camp-abaya", "layla-looks", "shortlisted", 900, "2027-03-03", {
    decided: "2027-03-05T10:00:00+03:00",
    pitch: "I'm in Basra, so I can come to the studio and pick the pieces in person.",
  }),
  e("camp-abaya", "zainab-style", "applied", 1200, "2027-03-06", { pitch: "Abaya styling is half of what I post. A reel and a carousel." }),
  e("camp-oud", "tabarek-makeup", "accepted", 1000, "2027-03-08", {
    decided: "2027-03-09T10:00:00+03:00",
    deal: "deal-oud-tabarek",
    pitch: "I'd gift it to my mother on camera on the last Friday of Ramadan.",
  }),
  e("camp-gym", "ali-eats", "rejected", 600, "2027-02-27", {
    time: "15:00",
    decided: "2027-03-01T10:00:00+03:00",
    pitch: "A food creator earns his dinner: one honest week in the gym, then the meal after.",
  }),
  e("camp-gym", "hawre-kitchen", "accepted", 700, "2027-02-20", {
    decided: "2027-02-24T10:00:00+03:00",
    deal: "deal-gym-hawre",
    pitch: "The cook goes to the gym. One week, one video, a lot of sweating.",
  }),
  e("camp-gym", "ali-lifts", "shortlisted", 650, "2027-02-18", {
    decided: "2027-02-22T10:00:00+03:00",
    pitch: "Strength training is all I post. I'd film a full push day with your trainer.",
  }),
  e("camp-gym", "shene-fit", "applied", 550, "2027-02-21", { pitch: "I'd cover the women's hours, which nobody films." }),
  e("camp-sufra-launch", "ali-eats", "accepted", 1200, "2027-01-25", {
    decided: "2027-02-08T10:00:00+03:00",
    deal: "deal-sufra-ali",
    pitch: "Two orders in launch week, one lunch and one late dinner, and I say what went wrong too.",
  }),
  e("camp-sufra-launch", "omar-eats-basra", "accepted", 900, "2027-01-28", {
    decided: "2027-02-06T10:00:00+03:00",
    deal: "deal-sufra-omar",
    pitch: "I'm in Baghdad for a month. A visitor's view of ordering in.",
  }),
  e("camp-bth-winter", "ali-eats", "accepted", 900, "2027-01-08", {
    decided: "2027-01-14T10:00:00+03:00",
    deal: "deal-bth-ali",
    pitch: "Five chais, one table, ranked from worst to best with my father, who has opinions about tea.",
  }),
  e("camp-bth-winter", "hassan-grills", "rejected", 1000, "2027-01-06", { decided: "2027-01-13T10:00:00+03:00", pitch: "Tea after a grill review, at your place." }),
  e("camp-dm-breakfast", "ali-eats", "accepted", 1050, "2026-11-30", {
    decided: "2026-12-12T10:00:00+03:00",
    deal: "deal-dm-ali",
    pitch: "Dibis w rashi is how every winter morning started in my grandfather's house. I'd film it there.",
  }),
  e("camp-dm-breakfast", "noor-bakes", "applied", 800, "2026-12-02", { pitch: "A breakfast kleicha filled with your date molasses." }),
];

/** How many filler rows each campaign gets, on top of the explicit ones above. */
const filler: Record<string, { from: string; to: string; applied?: number; shortlisted?: number; rejected?: number; decline?: number }> = {
  "camp-eid": { from: "2027-02-11", to: "2027-02-28", applied: 23, shortlisted: 6 },
  "camp-winter": { from: "2026-10-16", to: "2027-01-09", applied: 13, shortlisted: 2 },
  "camp-iftar": { from: "2027-03-03", to: "2027-03-11", applied: 3 },
  "camp-delivery": { from: "2027-03-07", to: "2027-03-11", applied: 5, shortlisted: 1 },
  "camp-date-syrup": { from: "2027-03-05", to: "2027-03-11", applied: 4 },
  "camp-coffee": { from: "2027-03-09", to: "2027-03-11", applied: 3 },
  "camp-meal-boxes": { from: "2027-03-10", to: "2027-03-11", applied: 3 },
  "camp-abaya": { from: "2027-03-02", to: "2027-03-11", applied: 3, rejected: 1 },
  "camp-oud": { from: "2027-03-08", to: "2027-03-11", applied: 4, shortlisted: 1 },
  "camp-bike": { from: "2027-03-10", to: "2027-03-11", applied: 2 },
  "camp-honey": { from: "2027-03-02", to: "2027-03-11", applied: 4, shortlisted: 1, decline: 1 },
  "camp-suhoor": { from: "2027-03-08", to: "2027-03-11", applied: 4 },
  "camp-gym": { from: "2027-02-16", to: "2027-03-04", applied: 2, rejected: 1 },
  "camp-sufra-launch": { from: "2027-01-21", to: "2027-02-04", applied: 2, rejected: 2 },
  "camp-bth-winter": { from: "2026-12-29", to: "2027-01-11", applied: 2 },
};

const pitches = [
  "This fits what I already post. I'd keep it simple: one take, natural light, my own words.",
  "My audience is mostly in Iraq and asks me for exactly this kind of recommendation. Happy to share past results.",
  "I'd film it over a weekend and send you a rough cut before posting, so there are no surprises.",
  "I've wanted to work with a local brand on this. I can deliver within a week of receiving the product.",
  "Short, honest and useful is my style. I'd show it in a real day, not a studio.",
  "I'd make two versions of the hook and post the one that tests better in stories.",
  "My last sponsored post reached well above my average. I can send the insights.",
  "I can add subtitles in Arabic and English at no extra cost.",
];
const pitchesAr = [
  "هذا قريب جداً مما أنشره. سأصوّره بطريقتي وبكلامي، بدون تمثيل.",
  "متابعيّ أغلبهم من العراق ويسألونني دائماً عن توصيات مثل هذه. أستطيع إرسال نتائج أعمالي السابقة.",
  "أصوّر خلال أسبوع من استلام المنتج وأرسل لكم نسخة أولية قبل النشر.",
];
const pitchesCkb = [
  "ئەمە زۆر نزیکە لەو شتانەی بڵاویان دەکەمەوە. بە شێوازی خۆم و بە قسەی خۆم تۆماری دەکەم.",
  "زۆربەی بەدواداچووانم لە کوردستانن. دەتوانم ئەنجامی کارەکانی پێشووم بنێرم.",
];

interface People {
  users: User[];
  creators: CreatorProfile[];
  accounts: SocialAccount[];
  snapshots: StatsSnapshot[];
}

export function seedApplications(campaigns: Campaign[], people: People): Application[] {
  const rows: Application[] = [];
  const taken = new Set<string>();
  const key = (campaignId: string, creator: string) => `${campaignId}|${creator}`;
  let n = 0;

  for (const x of explicit) {
    taken.add(key(x.campaign, creatorId(x.creator)));
    rows.push({
      id: `app-${String(++n).padStart(3, "0")}`,
      campaignId: x.campaign,
      creatorId: creatorId(x.creator),
      state: x.state,
      origin: x.invited ? "invitation" : "application",
      pitch: x.pitch ?? (x.invited ? "" : pitches[n % pitches.length]),
      proposedPrice: x.price === null ? null : x.price * 1000,
      createdAt: at(x.day, x.time ?? `${String(9 + (n % 11)).padStart(2, "0")}:${String((n * 13) % 60).padStart(2, "0")}`),
      decidedAt: x.decided ?? null,
      seenByBrand: !x.unseen,
      dealId: x.deal ?? null,
      ...(x.pitchI18n ? { i18n: x.pitchI18n } : {}),
    });
  }

  const userOf = new Map(people.users.map((u) => [u.creatorId, u]));
  const followersOn = (creator: string, platforms: string[]) => {
    let best = 0;
    for (const account of people.accounts) {
      if (account.creatorId !== creator || account.status !== "connected" || !platforms.includes(account.platform)) continue;
      const latest = people.snapshots.filter((s) => s.accountId === account.id).sort((a, b) => b.takenAt.localeCompare(a.takenAt))[0];
      if (latest && latest.followers > best) best = latest.followers;
    }
    return best;
  };

  const random = seededRandom(20270312);
  for (const [campaignId, plan] of Object.entries(filler)) {
    const campaign = campaigns.find((c) => c.id === campaignId);
    if (!campaign) throw new Error(`Unknown campaign ${campaignId}`);
    const eligible = people.creators.filter((creator) => {
      const user = userOf.get(creator.id);
      if (!user || user.status !== "active" || user.reviewStatus !== "approved" || !user.emailVerified) return false;
      // The demo personas' applications are all written out above.
      if (creator.id === creatorId("ali-eats") || taken.has(key(campaignId, creator.id))) return false;
      if (daysBetween(dayOf(user.createdAt), plan.to) < 1) return false;
      return campaign.followerMin === 0 || followersOn(creator.id, campaign.platforms) >= campaign.followerMin;
    });
    // Seeded shuffle.
    for (let i = eligible.length - 1; i > 0; i--) {
      const j = Math.floor(random() * (i + 1));
      [eligible[i], eligible[j]] = [eligible[j], eligible[i]];
    }
    const states: ApplicationState[] = [
      ...Array<ApplicationState>(plan.shortlisted ?? 0).fill("shortlisted"),
      ...Array<ApplicationState>(plan.rejected ?? 0).fill("rejected"),
      ...Array<ApplicationState>(plan.decline ?? 0).fill("declined"),
      ...Array<ApplicationState>(plan.applied ?? 0).fill("applied"),
    ];
    states.slice(0, eligible.length).forEach((state, i) => {
      const creator = eligible[i];
      const user = userOf.get(creator.id)!;
      const earliest = addDays(dayOf(user.createdAt), 1) > plan.from ? addDays(dayOf(user.createdAt), 1) : plan.from;
      const span = Math.max(daysBetween(earliest, plan.to), 0);
      const day = addDays(earliest, Math.floor(random() * (span + 1)));
      const low = campaign.budgetMin ?? 300_000;
      const high = campaign.budgetMax ?? 900_000;
      const price = Math.round((low + random() * (high - low)) / 50_000) * 50_000;
      const language = creator.languageIds[0];
      const localPitch = language === "ckb" ? pitchesCkb : pitchesAr;
      const useLocal = Math.floor(random() * 3) === 0;
      const declined = state === "declined";
      n++;
      rows.push({
        id: `app-${String(n).padStart(3, "0")}`,
        campaignId,
        creatorId: creator.id,
        state,
        origin: declined ? "invitation" : "application",
        pitch: declined ? "" : useLocal ? localPitch[n % localPitch.length] : pitches[n % pitches.length],
        proposedPrice: declined ? null : price,
        createdAt: at(day, `${String(8 + Math.floor(random() * 14)).padStart(2, "0")}:${String(Math.floor(random() * 60)).padStart(2, "0")}`),
        decidedAt: state === "applied" ? null : at(addDays(day, 1), "10:30"),
        seenByBrand: true,
        dealId: null,
      });
      taken.add(key(campaignId, creator.id));
    });
  }

  return rows;
}
