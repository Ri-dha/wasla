import type { FileRef } from "../../types";
import manifest from "./demo-files.json";

const sizes: Record<string, number> = manifest;

const contentTypes: Record<string, string> = {
  svg: "image/svg+xml",
  pdf: "application/pdf",
  png: "image/png",
  jpg: "image/jpeg",
  json: "application/json",
};

/** A FileRef for a file under web/public/demo, written by scripts/make-demo-files.mjs. */
export function demoFile(path: string, name?: string): FileRef {
  const size = sizes[path];
  if (size === undefined) throw new Error(`No demo file at ${path}. Run: node scripts/make-demo-files.mjs`);
  const fileName = path.slice(path.lastIndexOf("/") + 1);
  const extension = fileName.slice(fileName.lastIndexOf(".") + 1);
  return {
    id: `file:${path}`,
    name: name ?? fileName,
    contentType: contentTypes[extension] ?? "application/octet-stream",
    size,
    url: path,
  };
}

export const logoOf = (slug: string) => demoFile(`/demo/logos/${slug}.svg`);
export const avatarOf = (slug: string) => demoFile(`/demo/avatars/${slug}.svg`);
export const tradeLicenceOf = (slug: string) => demoFile(`/demo/documents/trade-licence-${slug}.pdf`);
export const idCardOf = (slug: string) => demoFile(`/demo/documents/id-${slug}.pdf`);
export const receiptOf = (reference: string) => demoFile(`/demo/receipts/receipt-${reference}.pdf`);
export const screenshotOf = (slug: string, name?: string) => demoFile(`/demo/posts/${slug}.svg`, name);
export const UPLOAD_PLACEHOLDER = "/demo/uploads/placeholder.svg";

export const allDemoFilePaths = Object.keys(sizes);
