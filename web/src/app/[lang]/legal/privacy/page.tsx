import { LegalDocument } from "../LegalDocument";

export default async function PrivacyPage({ params }: PageProps<"/[lang]/legal/privacy">) {
  const { lang } = await params;
  return <LegalDocument lang={lang} doc="privacy" />;
}
