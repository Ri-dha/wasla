import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { afterEach, describe, expect, it, vi } from "vitest";
import { needsToken } from "./api/files";
import type { FileRef } from "./types";
import { useFileUrl } from "./useFileUrl";

const file = (url: string): FileRef => ({ id: "f-1", name: "logo.png", contentType: "image/png", size: 10, url });

function Probe({ value }: { value: FileRef }) {
  return createElement("i", null, useFileUrl(value).url ?? "loading");
}

const rendered = (value: FileRef) => renderToStaticMarkup(createElement(Probe, { value }));

afterEach(() => vi.unstubAllGlobals());

describe("useFileUrl (THE-13: logos and profile photos are public images)", () => {
  it("returns a public file's URL as it is, with no token fetch", () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    const logo = file("/api/v1/public/files/f-1");
    expect(needsToken(logo)).toBe(false);
    expect(rendered(logo)).toBe("<i>/api/v1/public/files/f-1</i>");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("holds a private file's URL back until it has been fetched with the token", () => {
    const document = file("/api/v1/files/f-1");
    expect(needsToken(document)).toBe(true);
    expect(rendered(document)).toBe("<i>loading</i>");
  });
});
