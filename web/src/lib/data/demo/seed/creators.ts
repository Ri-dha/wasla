import type {
  AccountDocument,
  AudienceSlice,
  CreatorProfile,
  DeliverableType,
  Platform,
  RateCard,
  ReviewStatus,
  SocialAccount,
  StatsSnapshot,
  User,
  UserStatus,
} from "../../types";
import { DEMO_TODAY, addDays, at, lastMonths } from "../clock";
import { defaultPrefs } from "./brands";
import { avatarOf, idCardOf } from "./files";
import roster from "./roster.json";

/** `[platform, handle, followers, avgViews, engagementRate, days since last sync, "off" if disconnected]` */
type AccountSeed = [Platform, string, number, number, number, number, "off"?];
/** `[platform, format, price in thousands, quantity]` */
type RateSeed = [Platform, DeliverableType, number, number?];

interface CreatorSeed {
  slug: string;
  native?: { ar?: string; ckb?: string };
  city: string;
  niches: string[];
  languages: string[];
  joined: string;
  bio: string;
  bioAr?: string;
  bioCkb?: string;
  accounts: AccountSeed[];
  /** Left out: worked out from the follower count. */
  rates?: RateSeed[];
  email?: string;
  status?: UserStatus;
  review?: ReviewStatus;
  emailVerified?: boolean;
  publicOff?: boolean;
}

const IG: Platform = "instagram";
const TT: Platform = "tiktok";
const YT: Platform = "youtube";

// Arabic and Kurdish text here was written by Claude and has not had a native review.
const seeds: CreatorSeed[] = [
  {
    slug: "ali-eats",
    native: { ar: "علي كريم" },
    city: "baghdad",
    niches: ["food", "restaurants", "street_food"],
    languages: ["ar", "en"],
    joined: "2026-10-15",
    email: "ali@alieats.iq",
    bio: "I eat my way around Baghdad and film it. Honest reviews, family recipes and where to find the best masgouf.",
    bioAr: "أتذوق بغداد كلها وأصوّرها. تقييمات صادقة، وصفات البيت، وأين تجد أطيب مسگوف.",
    accounts: [
      [IG, "alieats.iq", 40200, 21400, 6.8, 0],
      [TT, "alieats", 15100, 44000, 8.9, 8],
    ],
    rates: [
      [IG, "reel", 700],
      [IG, "story", 250, 3],
      [IG, "post", 400],
      [TT, "video", 450],
    ],
  },
  {
    slug: "zainab-style",
    native: { ar: "زينب التميمي" },
    city: "basra",
    niches: ["beauty", "fashion"],
    languages: ["ar"],
    joined: "2026-10-20",
    email: "zainab@example.com",
    bio: "Makeup looks and modest fashion from Basra. I test every product for a week before I talk about it.",
    bioAr: "إطلالات مكياج وأزياء محتشمة من البصرة. أجرّب كل منتج أسبوعاً كاملاً قبل أن أتكلم عنه.",
    accounts: [[IG, "zainab.style", 112000, 38900, 4.1, 1]],
    rates: [
      [IG, "reel", 1200],
      [IG, "story", 400, 3],
      [IG, "post", 600],
    ],
  },
  {
    slug: "hawre-kitchen",
    native: { ckb: "هاورێ عەزیز" },
    city: "erbil",
    niches: ["food"],
    languages: ["ckb", "ar"],
    joined: "2026-11-08",
    bio: "Kurdish home cooking in under a minute. Dolma, kfta and my grandmother's bread, filmed in my kitchen in Erbil.",
    bioCkb: "چێشتی ماڵەوەی کوردی لە کەمتر لە خولەکێکدا. دۆڵمە، کفتە و نانی داپیرەم، لە چێشتخانەکەم لە هەولێر.",
    accounts: [[TT, "hawrekitchen", 28700, 44000, 9.3, 0]],
    rates: [[TT, "video", 500]],
  },
  {
    slug: "lana-beauty",
    native: { ckb: "لانا جەلال" },
    city: "erbil",
    niches: ["beauty"],
    languages: ["ckb", "ar"],
    joined: "2026-11-02",
    bio: "Skincare first, makeup second. Reviews in Kurdish and Arabic for dry and sensitive skin.",
    bioCkb: "یەکەم چاودێری پێست، پاشان مکیاژ. هەڵسەنگاندن بە کوردی و عەرەبی بۆ پێستی وشک و هەستیار.",
    accounts: [[IG, "lana.beauty", 64800, 29500, 7.4, 0]],
    rates: [
      [IG, "reel", 800],
      [IG, "story", 250, 3],
    ],
  },
  {
    slug: "mariam-routine",
    native: { ar: "مريم هادي" },
    city: "baghdad",
    niches: ["beauty"],
    languages: ["ar", "en"],
    joined: "2026-11-20",
    bio: "Morning and evening routines for students on a budget. Pharmacy finds under IQD 15,000.",
    accounts: [
      [IG, "mariam.routine", 19300, 8100, 5.2, 9],
      [TT, "mariamroutine", 6400, 5200, 6.1, 0],
    ],
    rates: [
      [IG, "reel", 450],
      [IG, "story", 150, 3],
    ],
  },
  {
    slug: "dana-notes",
    native: { ckb: "دانا عومەر" },
    city: "sulaymaniyah",
    niches: ["lifestyle"],
    languages: ["ckb", "en"],
    joined: "2027-02-18",
    email: "dana@example.com",
    bio: "Slow mornings, books and cafe corners in Sulaymaniyah. Just getting started.",
    accounts: [],
    rates: [[IG, "post", 300]],
  },
  {
    slug: "sara-glow",
    native: { ar: "سارة محمود" },
    city: "baghdad",
    niches: ["beauty", "lifestyle"],
    languages: ["ar"],
    joined: "2026-11-12",
    bio: "Glowy skin without ten steps. I share what works in Baghdad's heat and what is a waste of money.",
    accounts: [[IG, "sara.glow", 33500, 14200, 4.9, 0]],
    rates: [
      [IG, "reel", 600],
      [IG, "story", 200, 3],
    ],
  },
  {
    slug: "hassan-grills",
    native: { ar: "حسن الساعدي" },
    city: "baghdad",
    niches: ["food", "street_food"],
    languages: ["ar"],
    joined: "2026-10-26",
    bio: "Charcoal, tikka and kebab. I visit one grill a week and rank them without mercy.",
    accounts: [
      [IG, "hassan.grills", 52300, 24000, 5.6, 0],
      [YT, "HassanGrills", 18400, 9800, 3.9, 1],
    ],
  },
  {
    slug: "noor-bakes",
    native: { ar: "نور الهدى جاسم" },
    city: "najaf",
    niches: ["food", "home"],
    languages: ["ar"],
    joined: "2026-11-25",
    bio: "Kleicha, cakes and bread from a small home oven in Najaf. Recipes that work the first time.",
    accounts: [[IG, "noor.bakes", 27900, 11300, 6.2, 0]],
  },
  {
    slug: "yusuf-tech",
    native: { ar: "يوسف الربيعي" },
    city: "baghdad",
    niches: ["tech", "gaming"],
    languages: ["ar", "en"],
    joined: "2026-11-30",
    bio: "Phones, laptops and what they really cost in Iraq. No unboxing without a two-week test.",
    accounts: [
      [YT, "YusufTech", 86000, 31000, 4.4, 0],
      [TT, "yusuftech", 41200, 52000, 7.1, 2],
    ],
  },
  {
    slug: "shene-fit",
    native: { ckb: "شێنێ ڕەسوڵ" },
    city: "sulaymaniyah",
    niches: ["fitness", "health"],
    languages: ["ckb"],
    joined: "2026-12-04",
    bio: "Home workouts for women, no equipment needed. Certified trainer in Sulaymaniyah.",
    bioCkb: "ڕاهێنانی ماڵەوە بۆ ژنان، بەبێ هیچ ئامێرێک. ڕاهێنەری بڕوانامەدار لە سلێمانی.",
    accounts: [[IG, "shene.fit", 22600, 9400, 8.1, 0]],
  },
  {
    slug: "mustafa-drives",
    native: { ar: "مصطفى الزبيدي" },
    city: "basra",
    niches: ["cars"],
    languages: ["ar"],
    joined: "2026-12-09",
    bio: "Used car reviews from the Basra market. What to check before you pay, and what it costs to fix.",
    accounts: [
      [YT, "MustafaDrives", 121000, 48000, 3.2, 0],
      [IG, "mustafa.drives", 44900, 17500, 3.8, 3],
    ],
  },
  {
    slug: "fatima-home",
    native: { ar: "فاطمة الموسوي" },
    city: "karbala",
    niches: ["home", "family"],
    languages: ["ar"],
    joined: "2026-12-12",
    bio: "A tidy home with three children. Storage ideas, cleaning routines and honest product tests.",
    bioAr: "بيت مرتب مع ثلاثة أطفال. أفكار للتخزين، روتين التنظيف وتجارب صادقة للمنتجات.",
    accounts: [[IG, "fatima.home", 38200, 13900, 5.9, 0]],
  },
  {
    slug: "rebin-travels",
    native: { ckb: "ڕێبین حەمە" },
    city: "erbil",
    niches: ["travel", "photography"],
    languages: ["ckb", "en"],
    joined: "2026-12-18",
    bio: "Mountains, waterfalls and road trips across Kurdistan and the south. Drone shots and practical routes.",
    accounts: [
      [IG, "rebin.travels", 71500, 26800, 5.1, 1],
      [YT, "RebinTravels", 24300, 11000, 4.0, 1],
    ],
  },
  {
    slug: "huda-styles",
    native: { ar: "هدى العاني" },
    city: "baghdad",
    niches: ["fashion", "beauty"],
    languages: ["ar"],
    joined: "2026-12-21",
    bio: "Outfits for work, university and weddings, mostly from Iraqi shops. Try-ons with real prices.",
    accounts: [
      [IG, "huda.styles", 95400, 33100, 3.6, 0],
      [TT, "hudastyles", 58000, 61000, 6.4, 0],
    ],
  },
  {
    slug: "karwan-laughs",
    native: { ckb: "کاروان ئیبراهیم" },
    city: "sulaymaniyah",
    niches: ["comedy"],
    languages: ["ckb"],
    joined: "2026-12-27",
    bio: "Short sketches about Kurdish family life. If your mother has said it, I have filmed it.",
    bioCkb: "کورتە نواندن دەربارەی ژیانی خێزانی کوردی. ئەگەر دایکت وتبێتی، من تۆمارم کردووە.",
    accounts: [[TT, "karwanlaughs", 143000, 210000, 11.2, 0]],
  },
  {
    slug: "ahmed-plays",
    native: { ar: "أحمد الدليمي" },
    city: "mosul",
    niches: ["gaming", "tech"],
    languages: ["ar"],
    joined: "2027-01-04",
    bio: "FIFA, PUBG and budget gaming setups from Mosul. Live on weekends.",
    accounts: [
      [YT, "AhmedPlays", 64200, 22400, 5.0, 0],
      [TT, "ahmedplays", 30100, 37000, 8.3, 5],
    ],
  },
  {
    slug: "rana-reads",
    native: { ar: "رنا يوسف" },
    city: "mosul",
    niches: ["education", "lifestyle"],
    languages: ["ar", "en"],
    joined: "2027-01-07",
    bio: "One book a week, in Arabic and English, and study tips for sixth-grade exams.",
    accounts: [[IG, "rana.reads", 14800, 5900, 7.7, 0]],
  },
  {
    slug: "omar-eats-basra",
    native: { ar: "عمر المالكي" },
    city: "basra",
    niches: ["food", "restaurants"],
    languages: ["ar"],
    joined: "2027-01-10",
    bio: "Basra's fish, biryani and breakfast spots. I pay for my own food unless I say otherwise.",
    accounts: [
      [TT, "omareatsbasra", 76300, 88000, 7.9, 0],
      [IG, "omar.eats.basra", 21700, 9100, 5.3, 0],
    ],
  },
  {
    slug: "tara-skin",
    native: { ckb: "تارا ئەحمەد" },
    city: "sulaymaniyah",
    niches: ["beauty", "health"],
    languages: ["ckb", "ar"],
    joined: "2027-01-13",
    bio: "Pharmacist. I explain ingredients in plain Kurdish and say when a cheaper product does the same job.",
    accounts: [[IG, "tara.skin", 47600, 19800, 6.6, 0]],
  },
  {
    slug: "ali-lifts",
    native: { ar: "علي حسين كاظم" },
    city: "najaf",
    niches: ["fitness"],
    languages: ["ar"],
    joined: "2027-01-17",
    bio: "Strength training and Iraqi food that fits your macros. Gym tours around Najaf.",
    accounts: [
      [IG, "ali.lifts", 31400, 12700, 6.0, 2],
      [TT, "alilifts", 19900, 23000, 9.0, 2],
    ],
  },
  {
    slug: "dina-diaries",
    native: { ar: "دينا صباح" },
    city: "baghdad",
    niches: ["lifestyle", "family"],
    languages: ["ar", "en"],
    joined: "2027-01-20",
    bio: "Daily life in Baghdad with two toddlers: weekend outings, simple dinners and things that save me time.",
    accounts: [
      [IG, "dina.diaries", 58900, 21600, 4.6, 0],
      [YT, "DinaDiaries", 12100, 6400, 3.5, 0],
    ],
  },
  {
    slug: "saman-bites",
    native: { ckb: "سامان قادر" },
    city: "erbil",
    niches: ["food", "street_food"],
    languages: ["ckb"],
    joined: "2027-01-24",
    bio: "Erbil street food after dark. Liver sandwiches, tashreeb and the best tea carts by the citadel.",
    accounts: [
      [TT, "samanbites", 34800, 47500, 8.8, 0],
      [IG, "saman.bites", 16200, 7300, 6.9, 0],
    ],
  },
  {
    slug: "zahraa-crafts",
    native: { ar: "زهراء الخفاجي" },
    city: "karbala",
    niches: ["home", "education"],
    languages: ["ar"],
    joined: "2027-01-27",
    bio: "Crochet, embroidery and crafts to do with children. Free patterns every Friday.",
    accounts: [[IG, "zahraa.crafts", 12300, 4800, 8.4, 12]],
  },
  {
    slug: "bilal-reviews",
    native: { ar: "بلال العبيدي" },
    city: "baghdad",
    niches: ["tech"],
    languages: ["ar", "en"],
    joined: "2027-01-30",
    bio: "Long-form reviews of phones, internet providers and smart home gear that actually works on Iraqi power.",
    accounts: [
      [YT, "BilalReviews", 154000, 62000, 3.7, 0],
      [IG, "bilal.reviews", 36700, 12200, 3.1, 0],
    ],
  },
  {
    slug: "shilan-cooks",
    native: { ckb: "شیلان مستەفا" },
    city: "erbil",
    niches: ["food", "family"],
    languages: ["ckb", "ar"],
    joined: "2027-02-02",
    bio: "Family dinners for six on a normal salary. Weekly menus with a shopping list.",
    accounts: [[IG, "shilan.cooks", 43100, 18400, 7.0, 1]],
  },
  {
    slug: "haider-shots",
    native: { ar: "حيدر الأسدي" },
    city: "najaf",
    niches: ["photography", "travel"],
    languages: ["ar"],
    joined: "2027-02-04",
    bio: "Street and architecture photography from Najaf, Kufa and the marshes. Phone photography lessons.",
    accounts: [[IG, "haider.shots", 29500, 10800, 6.3, 0]],
  },
  {
    slug: "nada-mama",
    native: { ar: "ندى الجبوري" },
    city: "mosul",
    niches: ["family", "lifestyle"],
    languages: ["ar"],
    joined: "2027-02-07",
    bio: "Motherhood in Mosul without the filter. School lunches, bedtime and keeping a budget.",
    accounts: [
      [IG, "nada.mama", 67200, 23900, 5.4, 0],
      [TT, "nadamama", 22800, 26000, 7.2, 0],
    ],
  },
  {
    slug: "aram-tech",
    native: { ckb: "ئارام ساڵح" },
    city: "sulaymaniyah",
    niches: ["tech", "gaming"],
    languages: ["ckb", "en"],
    joined: "2027-02-09",
    bio: "Tech news and PC builds in Kurdish. I build one budget PC a month with parts from Sulaymaniyah shops.",
    accounts: [
      [YT, "AramTech", 39800, 15600, 4.8, 0],
      [TT, "aramtech", 18500, 21000, 7.5, 11],
    ],
  },
  {
    slug: "layla-looks",
    native: { ar: "ليلى الهاشمي" },
    city: "basra",
    niches: ["fashion"],
    languages: ["ar"],
    joined: "2027-02-11",
    bio: "Abaya styling, hijab tutorials and fabric shopping in Basra's old souk.",
    accounts: [[IG, "layla.looks", 83600, 30200, 4.0, 0]],
  },
  {
    slug: "kawa-outdoors",
    native: { ckb: "کاوە ڕەشید" },
    city: "erbil",
    niches: ["travel", "fitness"],
    languages: ["ckb"],
    joined: "2027-02-13",
    bio: "Hiking, camping and cycling in the Zagros mountains. Gear lists and safe routes for beginners.",
    accounts: [
      [IG, "kawa.outdoors", 25800, 11900, 7.8, 0],
      [YT, "KawaOutdoors", 9600, 5100, 5.2, 0],
    ],
  },
  {
    slug: "sajjad-street",
    native: { ar: "سجاد اللامي" },
    city: "baghdad",
    niches: ["street_food", "comedy"],
    languages: ["ar"],
    joined: "2027-02-16",
    bio: "Falafel, laffa and jokes with the cart owners of Baghdad. Everything under IQD 5,000.",
    bioAr: "فلافل ولفّات ونكات مع أصحاب العربات في بغداد. كل شيء بأقل من ٥ آلاف دينار.",
    accounts: [[TT, "sajjadstreet", 98700, 134000, 10.1, 0]],
  },
  {
    slug: "ruqaya-wellness",
    native: { ar: "رقية الحكيم" },
    city: "najaf",
    niches: ["health", "beauty"],
    languages: ["ar"],
    joined: "2027-02-19",
    bio: "Dietitian. Simple meal plans, hair care from the kitchen and myths I hear in the clinic.",
    accounts: [[IG, "ruqaya.wellness", 17600, 6700, 6.8, 10]],
  },
  {
    slug: "zana-music",
    native: { ckb: "زانا کەریم" },
    city: "sulaymaniyah",
    niches: ["music"],
    languages: ["ckb"],
    joined: "2027-02-21",
    bio: "Saz and guitar covers of Kurdish classics, recorded live in one take.",
    accounts: [
      [YT, "ZanaMusic", 72400, 28000, 4.2, 0],
      [IG, "zana.music", 40500, 15300, 5.5, 0],
    ],
  },
  {
    slug: "tabarek-makeup",
    native: { ar: "تبارك الشمري" },
    city: "baghdad",
    niches: ["beauty"],
    languages: ["ar"],
    joined: "2027-02-23",
    bio: "Bridal and evening makeup artist. Full-face tutorials with products you can buy in Baghdad.",
    accounts: [
      [IG, "tabarek.makeup", 128000, 45700, 3.9, 0],
      [TT, "tabarekmakeup", 87400, 96000, 6.0, 1],
    ],
  },
  {
    slug: "murtadha-cars",
    native: { ar: "مرتضى البهادلي" },
    city: "karbala",
    niches: ["cars", "tech"],
    languages: ["ar"],
    joined: "2027-02-25",
    bio: "Car care at home: oil, tyres and detailing. Product tests on my own 2015 Camry.",
    accounts: [
      [IG, "murtadha.cars", 23900, 9900, 4.7, 0],
      [YT, "MurtadhaCars", 15800, 8200, 4.1, 0],
    ],
  },
  {
    slug: "helin-home",
    native: { ckb: "هێلین شێروان" },
    city: "erbil",
    niches: ["home", "lifestyle"],
    languages: ["ckb", "en"],
    joined: "2027-02-27",
    bio: "Small-apartment makeovers in Erbil. Furniture from local carpenters and where to find it.",
    accounts: [[IG, "helin.home", 35400, 13000, 6.1, 0]],
  },
  {
    slug: "abbas-on-the-shatt",
    native: { ar: "عباس المياحي" },
    city: "basra",
    niches: ["travel", "food"],
    languages: ["ar"],
    joined: "2027-03-01",
    bio: "Fishing trips on the Shatt al-Arab and cooking the catch on the boat.",
    accounts: [
      [TT, "abbasontheshatt", 26400, 33000, 8.6, 0],
      [YT, "AbbasOnTheShatt", 11200, 5800, 4.9, 0],
    ],
  },
  {
    slug: "jwan-studies",
    native: { ckb: "جوان نەوزاد" },
    city: "sulaymaniyah",
    niches: ["education"],
    languages: ["ckb", "en"],
    joined: "2027-03-03",
    bio: "Medical student. Study routines, English practice and exam planning in Kurdish.",
    accounts: [],
  },
  {
    slug: "hamza-football",
    native: { ar: "حمزة التكريتي" },
    city: "mosul",
    niches: ["fitness", "comedy"],
    languages: ["ar"],
    joined: "2027-03-04",
    bio: "Five-a-side football, skills challenges and match-day vlogs from Mosul.",
    accounts: [
      [TT, "hamzafootball", 54600, 71000, 8.0, 0],
      [IG, "hamza.football", 20400, 8600, 5.8, 14],
    ],
  },
  {
    slug: "mina-minimal",
    native: { ar: "مينا جورج" },
    city: "baghdad",
    niches: ["lifestyle", "home"],
    languages: ["ar", "en"],
    joined: "2027-03-05",
    bio: "Owning less in a city that loves more. Capsule wardrobes and a calm desk.",
    accounts: [],
  },
  {
    slug: "shahad-sweets",
    native: { ar: "شهد الغراوي" },
    city: "karbala",
    niches: ["food", "home"],
    languages: ["ar"],
    joined: "2027-03-06",
    bio: "Iraqi sweets from scratch: dehin, zlabia and date maamoul, with exact measurements.",
    accounts: [
      [IG, "shahad.sweets", 49800, 20500, 6.5, 0],
      [TT, "shahadsweets", 27300, 31000, 8.2, 0],
    ],
  },
  {
    slug: "baran-vlogs",
    native: { ckb: "باران کەمال" },
    city: "sulaymaniyah",
    niches: ["lifestyle"],
    languages: ["ckb"],
    joined: "2027-01-05",
    bio: "University life and weekend trips around Sulaymaniyah.",
    accounts: [[IG, "baran.vlogs", 18900, 7200, 5.0, 20, "off"]],
  },
  {
    slug: "quick-fame",
    city: "baghdad",
    niches: ["lifestyle"],
    languages: ["ar"],
    joined: "2027-02-08",
    bio: "Giveaways every day.",
    accounts: [[IG, "quick.fame", 9000, 900, 0.6, 30]],
    status: "suspended",
  },
  {
    slug: "rawan-vlogs",
    native: { ar: "روان العزاوي" },
    city: "baghdad",
    niches: ["lifestyle"],
    languages: ["ar"],
    joined: "2027-03-11",
    email: "rawan@example.com",
    bio: "Cafes, exhibitions and things to do in Baghdad this weekend.",
    accounts: [],
    review: "pending",
  },
  {
    slug: "hiba-cooks",
    native: { ar: "هبة الكربلائي" },
    city: "karbala",
    niches: ["food"],
    languages: ["ar"],
    joined: "2027-03-10",
    email: "hiba@example.com",
    bio: "Quick lunches for working mothers.",
    accounts: [[IG, "hiba.cooks", 8400, 3100, 7.0, 0]],
    emailVerified: false,
  },
];

const names = new Map(roster.creators.map((c) => [c.slug, c]));

export const creatorId = (slug: string) => `c-${slug}`;
export const creatorUserId = (slug: string) => `u-${slug}`;

const round = (value: number, step: number) => Math.round(value / step) * step;

const countryMixes: Record<string, [string, number][]> = {
  baghdad: [["IQ", 81], ["JO", 6], ["AE", 5], ["other", 8]],
  basra: [["IQ", 84], ["AE", 6], ["SA", 4], ["other", 6]],
  erbil: [["IQ", 76], ["TR", 8], ["DE", 7], ["other", 9]],
  sulaymaniyah: [["IQ", 78], ["DE", 7], ["SE", 6], ["other", 9]],
  mosul: [["IQ", 83], ["TR", 6], ["JO", 4], ["other", 7]],
  najaf: [["IQ", 86], ["AE", 4], ["SA", 3], ["other", 7]],
  karbala: [["IQ", 87], ["AE", 4], ["JO", 3], ["other", 6]],
};

const ageMixes: number[][] = [
  [38, 41, 14, 7],
  [46, 34, 13, 7],
  [29, 43, 19, 9],
  [52, 31, 11, 6],
  [24, 39, 25, 12],
];
const ageBands = ["18-24", "25-34", "35-44", "45+"];

const slices = (pairs: [string, number][]): AudienceSlice[] => pairs.map(([label, percent]) => ({ label, percent }));

/** Ali's Instagram history is the one the creator report design shows. */
const aliInstagramHistory = [35100, 35900, 36800, 38000, 39000, 40200];

function defaultRates(accounts: AccountSeed[]): RateSeed[] {
  const rates: RateSeed[] = [];
  for (const [platform, , followers] of accounts) {
    const base = Math.max(150, round(followers * 0.0125, 50));
    if (platform === "instagram") {
      rates.push([IG, "reel", base], [IG, "story", Math.max(100, round(base * 0.35, 50)), 3]);
      if (followers > 30000) rates.push([IG, "post", Math.max(100, round(base * 0.6, 50))]);
    } else if (platform === "tiktok") {
      rates.push([TT, "video", Math.max(150, round(base * 0.8, 50))]);
    } else {
      rates.push([YT, "video", Math.max(250, round(base * 1.6, 50))]);
    }
  }
  return rates;
}

export interface CreatorSeedResult {
  users: User[];
  creators: CreatorProfile[];
  rateCards: RateCard[];
  accounts: SocialAccount[];
  snapshots: StatsSnapshot[];
  documents: AccountDocument[];
}

export function seedCreators(): CreatorSeedResult {
  const result: CreatorSeedResult = { users: [], creators: [], rateCards: [], accounts: [], snapshots: [], documents: [] };
  const months = lastMonths(6);

  seeds.forEach((seed, index) => {
    const entry = names.get(seed.slug);
    if (!entry) throw new Error(`Creator ${seed.slug} is missing from roster.json`);
    const id = creatorId(seed.slug);
    const review = seed.review ?? "approved";
    const joinedAt = at(seed.joined, `${String(9 + (index % 10)).padStart(2, "0")}:${String((index * 7) % 60).padStart(2, "0")}`);
    const handle = seed.slug.replace(/-/g, "");

    result.users.push({
      id: creatorUserId(seed.slug),
      email: seed.email ?? `${handle}@creators.example`,
      displayName: entry.name,
      role: "CREATOR",
      status: seed.status ?? "active",
      reviewStatus: review,
      emailVerified: seed.emailVerified ?? true,
      locale: seed.languages[0] === "ckb" ? "ckb" : seed.slug === "ali-eats" ? "en" : "ar",
      createdAt: joinedAt,
      passwordChangedAt: joinedAt,
      pendingEmail: null,
      googleLinked: index % 4 === 1,
      brandId: null,
      creatorId: id,
      notificationPrefs: { ...defaultPrefs, messages: true },
    });

    const i18n: CreatorProfile["i18n"] = {};
    if (seed.native?.ar || seed.bioAr) i18n.ar = { ...(seed.native?.ar ? { personName: seed.native.ar } : {}), ...(seed.bioAr ? { bio: seed.bioAr } : {}) };
    if (seed.native?.ckb || seed.bioCkb) i18n.ckb = { ...(seed.native?.ckb ? { personName: seed.native.ckb } : {}), ...(seed.bioCkb ? { bio: seed.bioCkb } : {}) };
    result.creators.push({
      id,
      userId: creatorUserId(seed.slug),
      displayName: entry.name,
      personName: entry.person,
      photo: avatarOf(seed.slug),
      bio: seed.bio,
      nicheIds: seed.niches,
      country: "IQ",
      cityId: seed.city,
      languageIds: seed.languages,
      publicHandle: handle,
      publicProfileEnabled: !seed.publicOff && review === "approved" && (seed.status ?? "active") === "active",
      ...(Object.keys(i18n).length ? { i18n } : {}),
      createdAt: joinedAt,
    });

    result.documents.push({
      id: `doc-${seed.slug}`,
      userId: creatorUserId(seed.slug),
      kind: "NATIONAL_ID",
      file: idCardOf(seed.slug),
      decision: review,
      note: null,
      uploadedAt: joinedAt,
      decidedAt: review === "pending" ? null : at(addDays(seed.joined, index % 3 === 0 ? 1 : 0), `${String(18 + (index % 5)).padStart(2, "0")}:10`),
      decidedByUserId: review === "pending" ? null : "u-admin",
    });

    (seed.rates ?? defaultRates(seed.accounts)).forEach(([platform, format, thousands, quantity], r) => {
      result.rateCards.push({ id: `rate-${seed.slug}-${r + 1}`, creatorId: id, platform, format, price: thousands * 1000, quantity: quantity ?? 1 });
    });

    seed.accounts.forEach(([platform, accountHandle, followers, avgViews, engagementRate, daysAgo, off]) => {
      const accountId = `acct-${seed.slug}-${platform}`;
      const lastSyncedAt = at(addDays(DEMO_TODAY, -daysAgo), "06:00");
      result.accounts.push({
        id: accountId,
        creatorId: id,
        platform,
        handle: platform === "youtube" ? accountHandle : `@${accountHandle}`,
        status: off ? "disconnected" : "connected",
        connectedAt: at(addDays(seed.joined, 1), "12:00"),
        lastSyncedAt,
      });

      const growth = 0.018 + ((index + platform.length) % 5) * 0.006;
      const isAliInstagram = seed.slug === "ali-eats" && platform === "instagram";
      const commentShare = isAliInstagram ? 0.082 : 0.06 + ((index * 3) % 5) * 0.01;
      const sharesAudience = platform !== "tiktok";
      const mix = countryMixes[seed.city] ?? countryMixes.baghdad;
      const ages = ageMixes[isAliInstagram ? 0 : (index + platform.length) % ageMixes.length];

      months.forEach((month, m) => {
        const isLatest = m === months.length - 1;
        // No snapshots from before the account was connected; the first is from the day after.
        if (!isLatest && month < seed.joined.slice(0, 7)) return;
        const firstDay = month === seed.joined.slice(0, 7) ? addDays(seed.joined, 1) : `${month}-01`;
        const takenAt = isLatest ? lastSyncedAt : at(firstDay, "06:00");
        const back = months.length - 1 - m;
        const scale = 1 / Math.pow(1 + growth, back);
        const monthFollowers = isLatest ? followers : isAliInstagram ? aliInstagramHistory[m] : round(followers * scale, 100);
        const ratio = monthFollowers / followers;
        const interactions = Math.round((engagementRate / 100) * monthFollowers);
        const comments = Math.round(interactions * commentShare);
        result.snapshots.push({
          id: `snap-${seed.slug}-${platform}-${month}`,
          accountId,
          followers: monthFollowers,
          avgViews: isLatest ? avgViews : round(avgViews * ratio, 100),
          avgLikes: interactions - comments,
          avgComments: comments,
          engagementRate,
          audienceByCountry: sharesAudience ? slices(mix) : null,
          audienceByAge: sharesAudience ? slices(ageBands.map((band, a) => [band, ages[a]])) : null,
          takenAt,
        });
      });
    });
  });

  return result;
}
