import type { AccountDocument, BrandProfile, Locale, ReviewStatus, User, UserStatus } from "../../types";
import { at } from "../clock";
import { logoOf, tradeLicenceOf } from "./files";
import roster from "./roster.json";

interface BrandSeed {
  slug: string;
  contact: string;
  email: string;
  city: string;
  industry: string;
  website: string;
  joined: string;
  locale?: Locale;
  description: string;
  ar?: { name: string; description?: string };
  ckb?: { name: string; description?: string };
  status?: UserStatus;
  review?: ReviewStatus;
  emailVerified?: boolean;
  /** Admin's note on a rejected licence. */
  note?: string;
}

// Arabic and Kurdish text here was written by Claude and has not had a native review.
const seeds: BrandSeed[] = [
  {
    slug: "noor-skincare",
    contact: "Sara",
    email: "sara@noorskincare.iq",
    city: "baghdad",
    industry: "beauty_skincare",
    website: "https://noorskincare.iq",
    joined: "2026-10-12",
    locale: "en",
    description:
      "Noor makes gentle skincare for the Iraqi climate. We sell online and in pharmacies in Baghdad, Erbil and Basra.",
    ar: {
      name: "نور للعناية بالبشرة",
      description: "نور تصنع منتجات لطيفة للعناية بالبشرة تناسب مناخ العراق. نبيع عبر الإنترنت وفي الصيدليات في بغداد وأربيل والبصرة.",
    },
    ckb: { name: "نوور بۆ چاودێری پێست" },
  },
  {
    slug: "baghdad-tea-house",
    contact: "Mahdi",
    email: "hello@baghdadteahouse.example",
    city: "baghdad",
    industry: "food_drink",
    website: "https://baghdadteahouse.example",
    joined: "2026-10-28",
    description:
      "A tea house on Abu Nuwas street with a full Iraqi kitchen. Cardamom chai all day, masgouf on weekends and a set iftar menu in Ramadan.",
    ar: { name: "بيت الشاي البغدادي", description: "بيت شاي على شارع أبو نؤاس مع مطبخ عراقي كامل. شاي بالهيل طوال اليوم ومسگوف في عطلة نهاية الأسبوع." },
  },
  {
    slug: "sufra",
    contact: "Yasir",
    email: "partners@sufra.example",
    city: "baghdad",
    industry: "technology",
    website: "https://sufra.iq",
    joined: "2026-11-05",
    description: "Sufra is a food delivery app. We deliver from 200 restaurants across Baghdad, usually in under 40 minutes.",
    ar: { name: "سُفرة", description: "سُفرة تطبيق لتوصيل الطعام من ٢٠٠ مطعم في بغداد، غالباً خلال أقل من ٤٠ دقيقة." },
  },
  {
    slug: "dijla-mills",
    contact: "Qusay",
    email: "info@dijlamills.iq",
    city: "baghdad",
    industry: "food_drink",
    website: "https://dijlamills.iq",
    joined: "2026-11-18",
    description: "Family-owned mill and food company. Flour, tahini and date syrup made from Iraqi dates since 1987.",
    ar: { name: "مطاحن دجلة", description: "شركة عائلية للمطاحن والأغذية. طحين وراشي ودبس من التمر العراقي منذ ١٩٨٧." },
  },
  {
    slug: "zagros-coffee",
    contact: "Rawaz",
    email: "team@zagroscoffee.example",
    city: "erbil",
    industry: "food_drink",
    website: "https://zagroscoffee.example",
    joined: "2026-12-03",
    locale: "ckb",
    description: "Specialty coffee roasted in Erbil. Our second shop opens on 60 Meter Road this spring.",
    ckb: { name: "قاوەی زاگرۆس", description: "قاوەی تایبەت کە لە هەولێر دەبرژێنرێت. دووەم لقمان ئەم بەهارە لەسەر شەقامی ٦٠ مەتری دەکرێتەوە." },
    ar: { name: "قهوة زاگروس" },
  },
  {
    slug: "al-mansour-market",
    contact: "Hind",
    email: "marketing@almansourmarket.example",
    city: "baghdad",
    industry: "retail",
    website: "https://almansourmarket.example",
    joined: "2026-12-14",
    description: "A supermarket in Al-Mansour with home delivery. Our weekly family meal box feeds five for four dinners.",
    ar: { name: "سوق المنصور", description: "سوبرماركت في المنصور مع توصيل للبيوت. صندوق الوجبات العائلي الأسبوعي يكفي خمسة أشخاص لأربع وجبات." },
  },
  {
    slug: "iron-house",
    contact: "Karrar",
    email: "club@ironhouse.example",
    city: "baghdad",
    industry: "fitness_sport",
    website: "https://ironhouse.example",
    joined: "2027-01-09",
    description: "Two gyms in Baghdad, in Zayouna and Karrada, with separate hours for women and personal training.",
    ar: { name: "آيرن هاوس" },
  },
  {
    slug: "fast-boost",
    contact: "Unknown",
    email: "deals@example.net",
    city: "baghdad",
    industry: "marketing",
    website: "https://fastboost.example",
    joined: "2027-02-02",
    description: "Grow any account overnight.",
    status: "suspended",
    review: "rejected",
    note: "The licence number does not match the trade name, and the campaign offered to sell followers.",
  },
  {
    slug: "shanasheel-fashion",
    contact: "Reem",
    email: "studio@shanasheel.example",
    city: "basra",
    industry: "fashion",
    website: "https://shanasheel.example",
    joined: "2027-01-15",
    description: "Abayas and modest wear designed and sewn in Basra. New collections every season, shipped across Iraq.",
    ar: { name: "شناشيل للأزياء", description: "عباءات وأزياء محتشمة تُصمَّم وتُخاط في البصرة. مجموعة جديدة كل موسم مع شحن لكل العراق." },
  },
  {
    slug: "layali-perfumes",
    contact: "Jaafar",
    email: "orders@layaliperfumes.example",
    city: "najaf",
    industry: "beauty_skincare",
    website: "https://layaliperfumes.example",
    joined: "2027-01-22",
    description: "Oud and musk perfumes blended in Najaf. Gift boxes for Eid and weddings.",
    ar: { name: "عطور ليالي", description: "عطور العود والمسك تُمزج في النجف. علب هدايا للعيد والأعراس." },
  },
  {
    slug: "slemani-bikes",
    contact: "Darya",
    email: "ride@slemanibikes.example",
    city: "sulaymaniyah",
    industry: "fitness_sport",
    website: "https://slemanibikes.example",
    joined: "2027-02-06",
    locale: "ckb",
    description: "Bike shop and repair in Sulaymaniyah. City bikes, mountain bikes and group rides to Goizha every Friday.",
    ckb: { name: "پاسکیلی سلێمانی", description: "فرۆشگا و چاککردنەوەی پاسکیل لە سلێمانی. هەموو هەینییەک گەشتی بەکۆمەڵ بۆ گۆیژە." },
  },
  {
    slug: "mosul-honey-house",
    contact: "Thamer",
    email: "sales@mosulhoney.example",
    city: "mosul",
    industry: "food_drink",
    website: "https://mosulhoney.example",
    joined: "2027-02-15",
    description: "Raw mountain honey from beekeepers around Mosul and Aqrah, sold in jars and gift packs.",
    ar: { name: "بيت العسل الموصلي", description: "عسل جبلي طبيعي من نحّالين حول الموصل وعقرة، في مرطبانات وعلب هدايا." },
  },
  {
    slug: "karbala-sweets",
    contact: "Abdullah",
    email: "shop@karbalasweets.example",
    city: "karbala",
    industry: "food_drink",
    website: "https://karbalasweets.example",
    joined: "2027-03-12",
    locale: "ar",
    description: "Dehin, baklava and zlabia made fresh every morning near the old market.",
    ar: { name: "حلويات كربلاء", description: "دهين وبقلاوة وزلابية طازجة كل صباح قرب السوق القديم." },
    review: "pending",
  },
  {
    slug: "babil-books",
    contact: "Salam",
    email: "salam@babilbooks.example",
    city: "baghdad",
    industry: "education_books",
    website: "https://babilbooks.example",
    joined: "2027-03-11",
    description: "An independent bookshop on Mutanabbi street, now selling online.",
    ar: { name: "مكتبة بابل" },
    review: "pending",
    emailVerified: false,
  },
];

const names = new Map(roster.brands.map((b) => [b.slug, b.name]));

export const brandId = (slug: string) => `b-${slug}`;
export const brandUserId = (slug: string) => `u-${slug}`;

export const defaultPrefs = { applications: true, terms: true, deliverables: true, payments: true, messages: false };

export function seedBrands(): { users: User[]; brands: BrandProfile[]; documents: AccountDocument[] } {
  const users: User[] = [];
  const brands: BrandProfile[] = [];
  const documents: AccountDocument[] = [];
  for (const seed of seeds) {
    const name = names.get(seed.slug);
    if (!name) throw new Error(`Brand ${seed.slug} is missing from roster.json`);
    const review = seed.review ?? "approved";
    const joinedAt = at(seed.joined, seed.review === "pending" ? "07:40" : "10:15");
    users.push({
      id: brandUserId(seed.slug),
      email: seed.email,
      displayName: name,
      role: "BRAND",
      status: seed.status ?? "active",
      reviewStatus: review,
      emailVerified: seed.emailVerified ?? true,
      locale: seed.locale ?? "ar",
      createdAt: joinedAt,
      passwordChangedAt: seed.slug === "noor-skincare" ? at("2027-01-12") : joinedAt,
      pendingEmail: null,
      googleLinked: false,
      brandId: brandId(seed.slug),
      creatorId: null,
      notificationPrefs: { ...defaultPrefs },
    });
    const i18n: BrandProfile["i18n"] = {};
    if (seed.ar) i18n.ar = seed.ar;
    if (seed.ckb) i18n.ckb = seed.ckb;
    brands.push({
      id: brandId(seed.slug),
      userId: brandUserId(seed.slug),
      name,
      contactName: seed.contact,
      logo: logoOf(seed.slug),
      website: seed.website,
      industryId: seed.industry,
      country: "IQ",
      cityId: seed.city,
      description: seed.description,
      ...(Object.keys(i18n).length ? { i18n } : {}),
      createdAt: joinedAt,
    });
    documents.push({
      id: `doc-${seed.slug}`,
      userId: brandUserId(seed.slug),
      kind: "TRADE_LICENCE",
      file: tradeLicenceOf(seed.slug),
      decision: review,
      note: seed.note ?? null,
      uploadedAt: joinedAt,
      // Reviews in the seed took between 3 and 15 hours.
      decidedAt: review === "pending" ? null : at(seed.joined, `${String(13 + (seed.slug.length % 9)).padStart(2, "0")}:30`),
      decidedByUserId: review === "pending" ? null : "u-admin",
    });
  }
  return { users, brands, documents };
}
