import Link from "next/link";
import { notFound } from "next/navigation";
import { PageContainer } from "@/components/layout/PageContainer";
import { CashIcon, FileIcon, ShieldIcon } from "@/components/shared/icons";
import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { isLocale, type Locale } from "@/i18n/config";
import { getDictionary } from "@/i18n/dictionaries";
import { routes } from "@/lib/routes";

/** The made-up due date on the example deal card. A fixed day, so the page stays static. */
function exampleDueDate(lang: Locale): string {
  return new Intl.DateTimeFormat(lang === "ckb" ? "ckb-IQ" : `${lang}-IQ`, {
    day: "numeric",
    month: "short",
    timeZone: "UTC",
  }).format(new Date(Date.UTC(2027, 2, 14)));
}

export default async function Home({ params }: PageProps<"/[lang]">) {
  const { lang } = await params;
  if (!isLocale(lang)) notFound();
  const { landing, status } = await getDictionary(lang);

  const audiences = [
    {
      id: "brands",
      badge: landing.forBrands,
      title: landing.brandsTitle,
      steps: [landing.brandsStep1, landing.brandsStep2, landing.brandsStep3, landing.brandsStep4],
      cta: landing.brandsCta,
      href: routes.signupAs(lang, "BRAND"),
    },
    {
      id: "creators",
      badge: landing.forCreators,
      title: landing.creatorsTitle,
      steps: [landing.creatorsStep1, landing.creatorsStep2, landing.creatorsStep3, landing.creatorsStep4],
      cta: landing.creatorsCta,
      href: routes.signupAs(lang, "CREATOR"),
    },
  ];

  const differentiators = [
    { icon: <ShieldIcon />, title: landing.diffStatsTitle, body: landing.diffStatsBody },
    { icon: <FileIcon />, title: landing.diffRecordTitle, body: landing.diffRecordBody },
    { icon: <CashIcon />, title: landing.diffPaymentTitle, body: landing.diffPaymentBody },
  ];

  const exampleRow = "flex flex-wrap items-center justify-between gap-x-3 gap-y-1 rounded-lg border border-base-300 p-3";

  return (
    <>
      <section className="border-b border-base-300 bg-base-100">
        <PageContainer className="flex-none flex-row flex-wrap items-center gap-12 py-12 lg:py-18">
          <div className="flex min-w-0 flex-[1_1_440px] flex-col items-start gap-5">
            <span className="badge h-auto badge-soft py-1 text-start whitespace-normal badge-primary">
              {landing.badge}
            </span>
            <h1 className="text-4xl leading-[1.12] font-bold tracking-tight sm:text-5xl sm:leading-[1.1] lg:text-[52px] rtl:leading-snug rtl:tracking-normal">
              {landing.title}
            </h1>
            <p className="max-w-[52ch] text-lg text-base-content/70">{landing.subtitle}</p>
            <div className="flex flex-wrap gap-3">
              <Link href={routes.signupAs(lang, "BRAND")} className={buttonVariants({ size: "lg" })}>
                {landing.ctaBrand}
              </Link>
              <Link href={routes.signupAs(lang, "CREATOR")} className={buttonVariants({ size: "lg", variant: "outline" })}>
                {landing.ctaCreator}
              </Link>
            </div>
            <p className="text-sm text-base-content/70">{landing.pilotNote}</p>
          </div>

          <Card
            role="group"
            aria-label={landing.exampleLabel}
            className="min-w-0 flex-[1_1_400px] gap-4 shadow-[0_24px_48px_-24px] shadow-base-content/25"
          >
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex min-w-0 items-center gap-3">
                <InitialsAvatar name={landing.exampleBrand} shape="brand" />
                <div className="min-w-0">
                  <h2 className="font-semibold">{landing.exampleCampaign}</h2>
                  <p className="text-sm text-base-content/70">{landing.exampleParties}</p>
                </div>
              </div>
              <StatusBadge kind="deal" state="active" />
            </div>
            <ol className="steps w-full text-sm">
              <li className="step step-primary">{landing.stepTerms}</li>
              <li className="step step-primary">{landing.stepContent}</li>
              <li className="step">{landing.stepReview}</li>
              <li className="step">{landing.stepPaid}</li>
            </ol>
            <ul className="flex flex-col gap-2">
              <li className={exampleRow}>
                <span>{landing.exampleReel}</span>
                <StatusBadge kind="deliverable" state="submitted" />
              </li>
              <li className={exampleRow}>
                <span>{landing.exampleStories}</span>
                <span className="badge badge-ghost whitespace-nowrap">
                  {landing.exampleDue.replace("{date}", exampleDueDate(lang))}
                </span>
              </li>
              <li className={exampleRow}>
                <span>{landing.examplePayment}</span>
                <span className="font-semibold">
                  <Money amount={750_000} /> · {status.payment_confirmed}
                </span>
              </li>
            </ul>
          </Card>
        </PageContainer>
      </section>

      <section id="how" className="scroll-mt-4">
        <PageContainer className="flex-none gap-8 py-16">
          <div className="space-y-2">
            <h2 className="text-3xl leading-tight font-bold tracking-tight rtl:tracking-normal">{landing.howTitle}</h2>
            <p className="text-base-content/70">{landing.howSubtitle}</p>
          </div>
          <div className="grid gap-4 md:grid-cols-2">
            {audiences.map((audience) => (
              <Card key={audience.id} id={audience.id} className="scroll-mt-4 items-start gap-4">
                <span className="badge badge-neutral">{audience.badge}</span>
                <h3 className="text-xl leading-snug font-semibold">{audience.title}</h3>
                <ol className="flex list-decimal flex-col gap-2 ps-5">
                  {audience.steps.map((step) => (
                    <li key={step}>{step}</li>
                  ))}
                </ol>
                <Link href={audience.href} className={buttonVariants()}>
                  {audience.cta}
                </Link>
              </Card>
            ))}
          </div>
        </PageContainer>
      </section>

      <section className="border-y border-base-300 bg-base-100">
        <PageContainer className="flex-none gap-8 py-16">
          <h2 className="max-w-[24ch] text-3xl leading-tight font-bold tracking-tight rtl:tracking-normal">
            {landing.diffTitle}
          </h2>
          <div className="grid gap-x-4 gap-y-8 md:grid-cols-3">
            {differentiators.map((item) => (
              <div key={item.title} className="flex flex-col gap-3">
                <span
                  aria-hidden="true"
                  className="flex size-11 items-center justify-center rounded-full bg-primary/10 text-primary"
                >
                  {item.icon}
                </span>
                <h3 className="text-lg font-semibold">{item.title}</h3>
                <p className="text-base-content/70">{item.body}</p>
              </div>
            ))}
          </div>
        </PageContainer>
      </section>

      <section>
        <PageContainer className="flex-none items-center gap-5 py-18 text-center">
          <h2 className="max-w-[22ch] text-3xl text-balance leading-tight font-bold tracking-tight sm:text-4xl rtl:tracking-normal">
            {landing.closingTitle}
          </h2>
          <p className="max-w-[56ch] text-base-content/70">{landing.closingBody}</p>
          <div className="flex flex-wrap justify-center gap-3">
            <Link href={routes.signup(lang)} className={buttonVariants({ size: "lg" })}>
              {landing.closingCta}
            </Link>
            <Link href={routes.login(lang)} className={buttonVariants({ size: "lg", variant: "ghost" })}>
              {landing.closingLogin}
            </Link>
          </div>
        </PageContainer>
      </section>
    </>
  );
}
