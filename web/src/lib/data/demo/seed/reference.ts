import type { ReferenceItem, ReferenceLists } from "../../types";

// Arabic and Kurdish labels were written by Claude and have not had a native review.
const item = (id: string, en: string, ar: string, ckb: string): ReferenceItem => ({ id, label: { en, ar, ckb } });

export const niches: ReferenceItem[] = [
  item("food", "Food", "الطعام", "خواردن"),
  item("restaurants", "Restaurants", "المطاعم", "چێشتخانە"),
  item("street_food", "Street food", "أكل الشارع", "خواردنی سەر شەقام"),
  item("beauty", "Beauty", "الجمال", "جوانکاری"),
  item("fashion", "Fashion", "الأزياء", "مۆدە"),
  item("lifestyle", "Lifestyle", "أسلوب الحياة", "شێوازی ژیان"),
  item("tech", "Tech", "التقنية", "تەکنەلۆژیا"),
  item("gaming", "Gaming", "الألعاب", "یاری"),
  item("fitness", "Fitness", "اللياقة", "لەشجوانی"),
  item("health", "Health", "الصحة", "تەندروستی"),
  item("travel", "Travel", "السفر", "گەشت"),
  item("photography", "Photography", "التصوير", "وێنەگرتن"),
  item("family", "Family", "العائلة", "خێزان"),
  item("home", "Home", "المنزل", "ماڵ"),
  item("education", "Education", "التعليم", "پەروەردە"),
  item("comedy", "Comedy", "الكوميديا", "کۆمیدیا"),
  item("cars", "Cars", "السيارات", "ئۆتۆمبێل"),
  item("music", "Music", "الموسيقى", "مۆسیقا"),
];

export const industries: ReferenceItem[] = [
  item("beauty_skincare", "Beauty and skincare", "الجمال والعناية بالبشرة", "جوانکاری و چاودێری پێست"),
  item("food_drink", "Food and drink", "الأطعمة والمشروبات", "خواردن و خواردنەوە"),
  item("fashion", "Fashion", "الأزياء", "مۆدە"),
  item("technology", "Technology", "التقنية", "تەکنەلۆژیا"),
  item("retail", "Retail", "التجزئة", "تاکفرۆشی"),
  item("fitness_sport", "Fitness and sport", "اللياقة والرياضة", "لەشجوانی و وەرزش"),
  item("education_books", "Education and books", "التعليم والكتب", "پەروەردە و کتێب"),
  item("marketing", "Marketing services", "خدمات التسويق", "خزمەتگوزاری بازاڕکردن"),
];

export const cities: ReferenceItem[] = [
  item("baghdad", "Baghdad", "بغداد", "بەغدا"),
  item("basra", "Basra", "البصرة", "بەسرە"),
  item("erbil", "Erbil", "أربيل", "هەولێر"),
  item("mosul", "Mosul", "الموصل", "مووسڵ"),
  item("sulaymaniyah", "Sulaymaniyah", "السليمانية", "سلێمانی"),
  item("najaf", "Najaf", "النجف", "نەجەف"),
  item("karbala", "Karbala", "كربلاء", "کەربەلا"),
  item("kirkuk", "Kirkuk", "كركوك", "کەرکووک"),
  item("duhok", "Duhok", "دهوك", "دهۆک"),
];

export const languages: ReferenceItem[] = [
  item("ar", "Arabic", "العربية", "عەرەبی"),
  item("ckb", "Kurdish", "الكردية", "کوردی"),
  item("en", "English", "الإنجليزية", "ئینگلیزی"),
];

/** ISO codes; "other" is only used in audience breakdowns. */
export const countries: ReferenceItem[] = [
  item("IQ", "Iraq", "العراق", "عێراق"),
  item("JO", "Jordan", "الأردن", "ئوردن"),
  item("AE", "United Arab Emirates", "الإمارات العربية المتحدة", "ئیماراتی یەکگرتووی عەرەبی"),
  item("TR", "Türkiye", "تركيا", "تورکیا"),
  item("SA", "Saudi Arabia", "السعودية", "سعودیە"),
  item("DE", "Germany", "ألمانيا", "ئەڵمانیا"),
  item("SE", "Sweden", "السويد", "سوید"),
  item("other", "Other", "أخرى", "ئەوانی تر"),
];

export const referenceLists: ReferenceLists = { niches, industries, cities, languages, countries };
