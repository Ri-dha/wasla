-- V006: reference lists for profiles and campaigns: niches, industries, Iraqi cities, languages (P-01, NFR-03).
--
-- Public data: every request may read it, signed in or not. The API role cannot write it;
-- rows change only through migrations.

create table niches (
    id         text primary key,
    label_en   text        not null,
    label_ar   text        not null,
    label_ckb  text        not null,
    sort_order integer     not null,
    active     boolean     not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table niches enable row level security;
create policy niches_select on niches for select using (true);
revoke insert, update, delete on niches from ${app_role};
grant select on niches to ${app_role};

create table industries (
    id         text primary key,
    label_en   text        not null,
    label_ar   text        not null,
    label_ckb  text        not null,
    sort_order integer     not null,
    active     boolean     not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table industries enable row level security;
create policy industries_select on industries for select using (true);
revoke insert, update, delete on industries from ${app_role};
grant select on industries to ${app_role};

create table cities (
    id         text primary key,
    label_en   text        not null,
    label_ar   text        not null,
    label_ckb  text        not null,
    country    text        not null default 'IQ',
    sort_order integer     not null,
    active     boolean     not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table cities enable row level security;
create policy cities_select on cities for select using (true);
revoke insert, update, delete on cities from ${app_role};
grant select on cities to ${app_role};

create table languages (
    id         text primary key,
    label_en   text        not null,
    label_ar   text        not null,
    label_ckb  text        not null,
    sort_order integer     not null,
    active     boolean     not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table languages enable row level security;
create policy languages_select on languages for select using (true);
revoke insert, update, delete on languages from ${app_role};
grant select on languages to ${app_role};

insert into niches (id, label_en, label_ar, label_ckb, sort_order) values
    ('food', 'Food', 'الطعام', 'خواردن', 10),
    ('restaurants', 'Restaurants', 'المطاعم', 'چێشتخانە', 20),
    ('street_food', 'Street food', 'أكل الشارع', 'خواردنی سەر شەقام', 30),
    ('beauty', 'Beauty', 'الجمال', 'جوانکاری', 40),
    ('fashion', 'Fashion', 'الأزياء', 'مۆدە', 50),
    ('lifestyle', 'Lifestyle', 'أسلوب الحياة', 'شێوازی ژیان', 60),
    ('tech', 'Tech', 'التقنية', 'تەکنەلۆژیا', 70),
    ('gaming', 'Gaming', 'الألعاب', 'یاری', 80),
    ('fitness', 'Fitness', 'اللياقة', 'لەشجوانی', 90),
    ('health', 'Health', 'الصحة', 'تەندروستی', 100),
    ('travel', 'Travel', 'السفر', 'گەشت', 110),
    ('photography', 'Photography', 'التصوير', 'وێنەگرتن', 120),
    ('family', 'Family', 'العائلة', 'خێزان', 130),
    ('home', 'Home', 'المنزل', 'ماڵ', 140),
    ('education', 'Education', 'التعليم', 'پەروەردە', 150),
    ('comedy', 'Comedy', 'الكوميديا', 'کۆمیدیا', 160),
    ('cars', 'Cars', 'السيارات', 'ئۆتۆمبێل', 170),
    ('music', 'Music', 'الموسيقى', 'مۆسیقا', 180);

insert into industries (id, label_en, label_ar, label_ckb, sort_order) values
    ('beauty_skincare', 'Beauty and skincare', 'الجمال والعناية بالبشرة', 'جوانکاری و چاودێری پێست', 10),
    ('food_drink', 'Food and drink', 'الأطعمة والمشروبات', 'خواردن و خواردنەوە', 20),
    ('fashion', 'Fashion', 'الأزياء', 'مۆدە', 30),
    ('technology', 'Technology', 'التقنية', 'تەکنەلۆژیا', 40),
    ('retail', 'Retail', 'التجزئة', 'تاکفرۆشی', 50),
    ('fitness_sport', 'Fitness and sport', 'اللياقة والرياضة', 'لەشجوانی و وەرزش', 60),
    ('education_books', 'Education and books', 'التعليم والكتب', 'پەروەردە و کتێب', 70),
    ('marketing', 'Marketing services', 'خدمات التسويق', 'خزمەتگوزاری بازاڕکردن', 80);

insert into cities (id, label_en, label_ar, label_ckb, sort_order) values
    ('baghdad', 'Baghdad', 'بغداد', 'بەغدا', 10),
    ('basra', 'Basra', 'البصرة', 'بەسرە', 20),
    ('erbil', 'Erbil', 'أربيل', 'هەولێر', 30),
    ('mosul', 'Mosul', 'الموصل', 'مووسڵ', 40),
    ('sulaymaniyah', 'Sulaymaniyah', 'السليمانية', 'سلێمانی', 50),
    ('najaf', 'Najaf', 'النجف', 'نەجەف', 60),
    ('karbala', 'Karbala', 'كربلاء', 'کەربەلا', 70),
    ('kirkuk', 'Kirkuk', 'كركوك', 'کەرکووک', 80),
    ('duhok', 'Duhok', 'دهوك', 'دهۆک', 90);

insert into languages (id, label_en, label_ar, label_ckb, sort_order) values
    ('ar', 'Arabic', 'العربية', 'عەرەبی', 10),
    ('ckb', 'Kurdish', 'الكردية', 'کوردی', 20),
    ('en', 'English', 'الإنجليزية', 'ئینگلیزی', 30);
