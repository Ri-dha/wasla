"use client";

import { useEffect, useState } from "react";
import { downloadFile, needsToken } from "./api/files";
import { DataError, isDataError } from "./source";
import type { FileRef } from "./types";

export interface FileUrl {
  /** Ready for `href`, `src` or `data`; null while a private file is loading or after it failed. */
  url: string | null;
  error: DataError | null;
}

/**
 * A URL the browser can load a file from. Demo and public files are used as they are. A file the
 * API serves only with the access token is fetched and handed over as an object URL, which is
 * released when the component goes away.
 */
export function useFileUrl(file: FileRef | null | undefined): FileUrl {
  const privateFile = file && needsToken(file) ? file : null;
  const [loaded, setLoaded] = useState<{ id: string; url: string | null; error: DataError | null } | null>(null);

  useEffect(() => {
    if (!privateFile) return;
    let live = true;
    let objectUrl: string | null = null;
    downloadFile(privateFile).then(
      (bytes) => {
        if (!live) return;
        objectUrl = URL.createObjectURL(bytes);
        setLoaded({ id: privateFile.id, url: objectUrl, error: null });
      },
      (reason) => {
        if (live) setLoaded({ id: privateFile.id, url: null, error: isDataError(reason) ? reason : new DataError("generic") });
      },
    );
    return () => {
      live = false;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [privateFile?.id]);

  if (!file) return { url: null, error: null };
  if (!privateFile) return { url: file.url, error: null };
  return loaded?.id === privateFile.id ? { url: loaded.url, error: loaded.error } : { url: null, error: null };
}
