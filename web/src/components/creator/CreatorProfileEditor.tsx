"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { buttonVariants } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { ErrorNotice, LoadingBlocks } from "./common";
import { EditorAbout } from "./EditorAbout";
import { EditorDocument } from "./EditorDocument";
import { EditorPlatforms } from "./EditorPlatforms";
import { EditorPublicLink } from "./EditorPublicLink";
import { EditorRateCard } from "./EditorRateCard";

/** The creator's own profile editor (/profile). Each section saves on its own. */
export function CreatorProfileEditor() {
  const { t, locale } = useI18n();
  const ds = getDataSource();
  const { data, loading, error, reload } = useData("my-creator-profile", () => ds.profiles.getCreator(), []);
  // Bumped by "Cancel" so the form starts again from what is saved.
  const [formVersion, setFormVersion] = useState(0);

  // Links such as /profile#platforms arrive before the sections exist, so scroll once they do.
  const ready = !!data;
  useEffect(() => {
    if (!ready || !window.location.hash) return;
    document.getElementById(window.location.hash.slice(1))?.scrollIntoView();
  }, [ready]);

  return (
    <PageContainer className="max-w-[920px]">
      <PageHeader
        title={t("pages.creatorProfileEdit")}
        description={t("creatorEdit.subtitle")}
        actions={
          data?.profile.publicProfileEnabled && (
            <Link href={routes.creator(locale, data.profile.publicHandle)} className={buttonVariants({ variant: "outline" })}>
              {t("creatorCommon.viewPublicProfile")}
            </Link>
          )
        }
      />
      {!data ? (
        loading ? (
          <LoadingBlocks rows={4} />
        ) : (
          <>
            <ErrorNotice error={error} />
            <EditorDocument />
          </>
        )
      ) : (
        <>
          <EditorAbout key={formVersion} view={data} onSaved={reload} onCancel={() => setFormVersion((v) => v + 1)} />
          <EditorPlatforms defaultHandle={data.profile.publicHandle} onChanged={reload} />
          <EditorRateCard onChanged={reload} />
          <EditorPublicLink profile={data.profile} onChanged={reload} />
          <EditorDocument />
        </>
      )}
    </PageContainer>
  );
}
