import Link from "next/link";
import { notFound } from "next/navigation";
import { PageContainer } from "@/components/layout/PageContainer";
import { WarningIcon } from "@/components/shared/icons";
import { Card } from "@/components/ui/card";
import { isLocale } from "@/i18n/config";
import { getDictionary } from "@/i18n/dictionaries";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";

// Placeholders the lawyer review (THE-34) fills in. Keep them exactly as written.
const DATE = "[DATE]";
const LAWYER_NAME = "[LAWYER NAME]";
const CONTACT_EMAIL = "[CONTACT EMAIL]";

/** The privacy policy or the terms of use: the same layout, switched by two tabs that are real pages. */
export async function LegalDocument({ lang, doc }: { lang: string; doc: "privacy" | "terms" }) {
  if (!isLocale(lang)) notFound();
  const { legal } = await getDictionary(lang);

  const tabs = [
    { id: "privacy", label: legal.privacyTitle, href: routes.privacy(lang) },
    { id: "terms", label: legal.termsTitle, href: routes.terms(lang) },
  ] as const;

  const sections =
    doc === "privacy"
      ? [
          { title: legal.privacyStoreTitle, body: legal.privacyStoreBody },
          { title: legal.privacyPlatformsTitle, body: legal.privacyPlatformsBody },
          { title: legal.privacyVisibilityTitle, body: legal.privacyVisibilityBody },
          { title: legal.privacyDeleteTitle, body: legal.privacyDeleteBody },
        ]
      : [
          { title: legal.termsWhoTitle, body: legal.termsWhoBody },
          { title: legal.termsDealsTitle, body: legal.termsDealsBody },
          { title: legal.termsPaymentsTitle, body: legal.termsPaymentsBody },
          { title: legal.termsClosingTitle, body: legal.termsClosingBody },
        ];

  return (
    <PageContainer narrow>
      <nav aria-label={legal.tabsLabel} className="tabs tabs-border">
        {tabs.map((tab) => (
          <Link
            key={tab.id}
            href={tab.href}
            aria-current={tab.id === doc ? "page" : undefined}
            className={cn("tab h-11", tab.id === doc && "tab-active")}
          >
            {tab.label}
          </Link>
        ))}
      </nav>

      <Card className="gap-4.5 p-5 sm:p-8">
        <article className="contents">
          <header className="space-y-1">
            <h1 className="text-3xl leading-tight font-bold tracking-tight rtl:tracking-normal">
              {doc === "privacy" ? legal.privacyTitle : legal.termsTitle}
            </h1>
            <p className="text-sm text-base-content/70">
              {legal.lastUpdated} <bdi dir="ltr">{DATE}</bdi> · {legal.reviewedBy} <bdi dir="ltr">{LAWYER_NAME}</bdi>
            </p>
          </header>
          <div role="note" className="alert alert-warning alert-soft text-base-content">
            <WarningIcon className="flex-none" />
            <span>{legal.placeholderNotice}</span>
          </div>
          {sections.map((section) => (
            <section key={section.title} className="space-y-2">
              <h2 className="text-xl leading-snug font-semibold">{section.title}</h2>
              <p className="text-base-content/70">{section.body}</p>
            </section>
          ))}
          <section className="space-y-2">
            <h2 className="text-xl leading-snug font-semibold">{legal.contactTitle}</h2>
            <p className="text-base-content/70">
              <bdi dir="ltr">{CONTACT_EMAIL}</bdi>
            </p>
          </section>
        </article>
      </Card>
    </PageContainer>
  );
}
