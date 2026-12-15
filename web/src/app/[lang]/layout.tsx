import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { Noto_Sans, Noto_Sans_Arabic } from "next/font/google";
import { Suspense } from "react";
import { AppNav } from "@/components/AppNav";
import { DemoBar } from "@/components/shell/DemoBar";
import { SiteFooter } from "@/components/SiteFooter";
import { dirOf, isLocale, locales } from "@/i18n/config";
import { getDictionary } from "@/i18n/dictionaries";
import { I18nProvider } from "@/i18n/I18nProvider";
import { AuthProvider } from "@/lib/auth/AuthProvider";
import { isDemoMode } from "@/lib/data";
import "../globals.css";

// Noto Sans Arabic covers both Arabic and Kurdish (Sorani) script.
const arabic = Noto_Sans_Arabic({ variable: "--font-arabic", subsets: ["arabic"] });
const latin = Noto_Sans({ variable: "--font-latin", subsets: ["latin"] });

export function generateStaticParams() {
  return locales.map((lang) => ({ lang }));
}

export async function generateMetadata({ params }: LayoutProps<"/[lang]">): Promise<Metadata> {
  const { lang } = await params;
  if (!isLocale(lang)) return {};
  const dict = await getDictionary(lang);
  return { title: dict.common.appName, description: dict.common.tagline };
}

export default async function RootLayout({ children, params }: LayoutProps<"/[lang]">) {
  const { lang } = await params;
  if (!isLocale(lang)) notFound();
  const dictionary = await getDictionary(lang);

  return (
    <html lang={lang} dir={dirOf(lang)} data-theme="wasla" className={`${arabic.variable} ${latin.variable} h-full antialiased`}>
      <body className="flex min-h-full flex-col">
        <I18nProvider locale={lang} dictionary={dictionary}>
          <AuthProvider>
            {isDemoMode && <DemoBar />}
            {/* The nav reads the path for its active link. On pages with an id in the path that is
                only known at request time, so the static shell shows the bar with just the name. */}
            <Suspense
              fallback={
                <header className="flex items-center border-b border-base-300 bg-base-100 px-4 py-2 sm:px-6">
                  <span className="inline-flex min-h-11 items-center text-xl font-extrabold text-primary">{dictionary.common.appName}</span>
                </header>
              }
            >
              <AppNav />
            </Suspense>
            <main className="flex flex-1 flex-col">{children}</main>
            <SiteFooter />
          </AuthProvider>
        </I18nProvider>
      </body>
    </html>
  );
}
