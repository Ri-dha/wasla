import Link from "next/link";
import { notFound } from "next/navigation";
import { buttonVariants } from "@/components/ui/button";
import { Card, CardTitle } from "@/components/ui/card";
import { isLocale } from "@/i18n/config";
import { getDictionary } from "@/i18n/dictionaries";

export default async function Home({ params }: PageProps<"/[lang]">) {
  const { lang } = await params;
  if (!isLocale(lang)) notFound();
  const { home } = await getDictionary(lang);

  return (
    <div className="space-y-12">
      <section className="space-y-5 text-start">
        <h1 className="text-4xl font-bold leading-tight">{home.title}</h1>
        <p className="max-w-2xl text-lg text-muted-foreground">{home.subtitle}</p>
        <div className="flex flex-wrap gap-3">
          <Link href={`/${lang}/signup?role=BRAND`} className={buttonVariants({ size: "lg" })}>
            {home.ctaBrand}
          </Link>
          <Link href={`/${lang}/signup?role=CREATOR`} className={buttonVariants({ size: "lg", variant: "outline" })}>
            {home.ctaCreator}
          </Link>
        </div>
      </section>
      <section className="grid gap-4 md:grid-cols-2">
        <Card>
          <CardTitle>{home.forBrands}</CardTitle>
          <p className="mt-2 text-muted-foreground">{home.forBrandsBody}</p>
        </Card>
        <Card>
          <CardTitle>{home.forCreators}</CardTitle>
          <p className="mt-2 text-muted-foreground">{home.forCreatorsBody}</p>
        </Card>
      </section>
    </div>
  );
}
