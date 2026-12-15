import { LegalDocument } from "../LegalDocument";

export default async function TermsPage({ params }: PageProps<"/[lang]/legal/terms">) {
  const { lang } = await params;
  return <LegalDocument lang={lang} doc="terms" />;
}
