// Writes the dummy files the demo data points at into public/demo/: brand logos and creator
// avatars (SVG initials), sample sign-up documents and payment receipts (hand-written PDFs),
// and post screenshots (SVG mock-ups). Nothing is downloaded and nothing shows a real person or
// company. Also writes src/lib/data/demo/seed/demo-files.json so the seed knows each file's size.
//
//   node scripts/make-demo-files.mjs
//
// The output is committed; rerun only after changing src/lib/data/demo/seed/roster.json.

import { mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const web = join(dirname(fileURLToPath(import.meta.url)), "..");
const out = join(web, "public", "demo");
const seedDir = join(web, "src", "lib", "data", "demo", "seed");
const roster = JSON.parse(readFileSync(join(seedDir, "roster.json"), "utf8"));

const manifest = {};
function write(relative, content) {
  const path = join(out, relative);
  mkdirSync(dirname(path), { recursive: true });
  const bytes = typeof content === "string" ? Buffer.from(content, "utf8") : content;
  writeFileSync(path, bytes);
  manifest[`/demo/${relative}`] = bytes.length;
}

// ---------------------------------------------------------------- SVG

// Calm, mid-dark colours that keep white initials readable.
const palette = [
  "#0f766e", "#1d4ed8", "#7c3aed", "#b45309", "#be185d", "#15803d", "#0e7490", "#4338ca",
  "#a16207", "#9f1239", "#047857", "#6d28d9", "#c2410c", "#0369a1", "#4d7c0f", "#86198f",
];

function initials(name) {
  const words = name.replace(/[^A-Za-z ]/g, " ").split(/\s+/).filter(Boolean);
  const pick = words.length > 2 ? [words[0], words[words.length - 1]] : words;
  return pick.map((w) => w[0].toUpperCase()).join("").slice(0, 2);
}

const font = "font-family=\"Noto Sans, Helvetica, Arial, sans-serif\"";
const xml = (s) => String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");

function logoSvg(name, colour) {
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256" width="256" height="256" role="img" aria-label="${xml(name)} logo (sample)">
  <rect width="256" height="256" rx="40" fill="${colour}"/>
  <rect x="20" y="20" width="216" height="216" rx="28" fill="none" stroke="#ffffff" stroke-opacity="0.25" stroke-width="4"/>
  <text x="128" y="128" text-anchor="middle" dominant-baseline="central" ${font} font-size="104" font-weight="700" fill="#ffffff">${initials(name)}</text>
</svg>
`;
}

// The art fills the whole square so a round crop never clips the initials.
function avatarSvg(name, colour) {
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256" width="256" height="256" role="img" aria-label="${xml(name)} (sample avatar)">
  <rect width="256" height="256" fill="${colour}"/>
  <circle cx="128" cy="128" r="104" fill="#ffffff" fill-opacity="0.14"/>
  <text x="128" y="128" text-anchor="middle" dominant-baseline="central" ${font} font-size="92" font-weight="600" fill="#ffffff">${initials(name)}</text>
</svg>
`;
}

const n = (value) => value.toLocaleString("en-US");

function screenshotSvg(shot) {
  const rate = (((shot.likes + shot.comments) / shot.views) * 100).toFixed(1);
  const bars = [41, 33, 22, 14, 9, 7, 5]
    .map((h, i) => `<rect x="${52 + i * 40}" y="${560 - h * 3}" width="24" height="${h * 3}" rx="4" fill="#0f766e"/>`)
    .join("\n  ");
  const stat = (x, y, label, value) =>
    `<text x="${x}" y="${y}" ${font} font-size="15" fill="#6b7280">${label}</text>
  <text x="${x}" y="${y + 34}" ${font} font-size="30" font-weight="700" fill="#111827">${value}</text>`;
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 390 680" width="390" height="680" role="img" aria-label="Sample ${xml(shot.kind)}">
  <rect width="390" height="680" fill="#f3f4f6"/>
  <rect x="16" y="16" width="358" height="648" rx="24" fill="#ffffff" stroke="#e5e7eb"/>
  <text x="40" y="62" ${font} font-size="20" font-weight="700" fill="#111827">${xml(shot.kind)}</text>
  <text x="40" y="88" ${font} font-size="14" fill="#6b7280">${xml(shot.platform)} · ${xml(shot.handle)} · ${xml(shot.date)}</text>
  <rect x="40" y="108" width="310" height="150" rx="14" fill="#d1fae5"/>
  <polygon points="182,158 182,208 222,183" fill="#0f766e"/>
  ${stat(40, 300, "Views", n(shot.views))}
  ${stat(210, 300, "Engagement", `${rate}%`)}
  ${stat(40, 380, "Likes", n(shot.likes))}
  ${stat(210, 380, "Comments", n(shot.comments))}
  <text x="40" y="448" ${font} font-size="15" fill="#6b7280">Views per day after posting</text>
  ${bars}
  <line x1="40" y1="561" x2="350" y2="561" stroke="#e5e7eb"/>
  <text x="195" y="620" text-anchor="middle" ${font} font-size="13" font-weight="700" fill="#b91c1c">SAMPLE · NOT A REAL SCREENSHOT</text>
  <text x="195" y="640" text-anchor="middle" ${font} font-size="11" fill="#6b7280">Made for the Wasla demo</text>
</svg>
`;
}

// ---------------------------------------------------------------- PDF

const esc = (s) => String(s).replace(/\\/g, "\\\\").replace(/\(/g, "\\(").replace(/\)/g, "\\)");

/** A one-page A4 PDF. `lines` are { text, size, bold, gap } drawn top-down from the left margin. */
function pdf(title, lines) {
  let y = 770;
  const ops = [
    // Frame.
    "0.75 0.75 0.75 RG 1 w 36 36 523 770 re S",
    // Diagonal watermark.
    "q 0.93 0.87 0.87 rg BT /F2 64 Tf 0.7071 0.7071 -0.7071 0.7071 150 250 Tm (SAMPLE) Tj ET Q",
    // Red banner.
    "0.73 0.11 0.11 rg 36 776 523 30 re f",
    "1 1 1 rg BT /F2 13 Tf 1 0 0 1 60 786 Tm (SAMPLE - NOT A REAL DOCUMENT) Tj ET",
    "0.07 0.09 0.15 rg",
  ];
  for (const line of lines) {
    y -= line.gap ?? 22;
    ops.push(`BT /${line.bold ? "F2" : "F1"} ${line.size ?? 12} Tf 1 0 0 1 60 ${y} Tm (${esc(line.text)}) Tj ET`);
  }
  const stream = ops.join("\n");
  const objects = [
    "<< /Type /Catalog /Pages 2 0 R >>",
    "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R /F2 6 0 R >> >> >>",
    `<< /Length ${Buffer.byteLength(stream, "latin1")} >>\nstream\n${stream}\nendstream`,
    "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
    "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>",
    `<< /Title (${esc(title)}) /Producer (Wasla demo file script) >>`,
  ];
  let body = "%PDF-1.4\n";
  const offsets = [];
  objects.forEach((object, i) => {
    offsets.push(Buffer.byteLength(body, "latin1"));
    body += `${i + 1} 0 obj\n${object}\nendobj\n`;
  });
  const xref = Buffer.byteLength(body, "latin1");
  body += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`;
  for (const offset of offsets) body += `${String(offset).padStart(10, "0")} 00000 n \n`;
  body += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R /Info 7 0 R >>\nstartxref\n${xref}\n%%EOF\n`;
  return Buffer.from(body, "latin1");
}

const heading = (text) => ({ text, size: 20, bold: true, gap: 44 });
const field = (label, value) => [
  { text: label, size: 10, gap: 28 },
  { text: value, size: 13, bold: true, gap: 16 },
];
const small = (text, gap = 16) => ({ text, size: 9, gap });
const disclaimer = [
  small("This file was generated for the Wasla demo. The names, numbers and dates on it are invented.", 48),
  small("It is not issued by any authority and proves nothing."),
];

// Invented, obviously sample numbers, stable for a given position in the roster.
const pad = (value, width) => String(value).padStart(width, "0");

function tradeLicence(brand, i) {
  return pdf(`Sample trade licence, ${brand.name}`, [
    heading("Trade licence (sample)"),
    ...field("Registered trade name", brand.name),
    ...field("Licence number", `SAMPLE-TL-${pad(1000 + i * 37, 5)}`),
    ...field("Registered in", `${brand.city}, Iraq`),
    ...field("Activity", "General trading and marketing"),
    ...field("Issued", `${pad((i % 27) + 1, 2)}/0${(i % 9) + 1}/2025`),
    ...field("Valid until", `${pad((i % 27) + 1, 2)}/0${(i % 9) + 1}/2028`),
    ...field("Issuing office", "Sample Chamber of Commerce (does not exist)"),
    ...disclaimer,
  ]);
}

function nationalId(creator, i) {
  return pdf(`Sample ID, ${creator.person}`, [
    heading("National ID card (sample)"),
    ...field("Full name", creator.person),
    ...field("Card number", `SAMPLE-ID-${pad(200000 + i * 4391, 8)}`),
    ...field("Place of residence", `${creator.city}, Iraq`),
    ...field("Year of birth", String(1990 + (i % 13))),
    ...field("Issued", `${pad((i % 27) + 1, 2)}/1${i % 3}/2023`),
    ...field("Account on Wasla", creator.name),
    ...disclaimer,
  ]);
}

function receipt(r) {
  return pdf(`Sample receipt ${r.ref}`, [
    heading("Transfer receipt (sample)"),
    ...field("Reference", r.ref),
    ...field("From", r.from),
    ...field("To", r.to),
    ...field("Amount", `IQD ${n(r.amount)}`),
    ...field("Date", r.date),
    ...field("For", r.note),
    ...field("Sent through", "Sample Wallet (does not exist)"),
    ...disclaimer,
  ]);
}

// ---------------------------------------------------------------- write everything

rmSync(out, { recursive: true, force: true });

roster.brands.forEach((brand, i) => {
  write(`logos/${brand.slug}.svg`, logoSvg(brand.name, palette[(i * 3) % palette.length]));
  write(`documents/trade-licence-${brand.slug}.pdf`, tradeLicence(brand, i));
});
roster.creators.forEach((creator, i) => {
  write(`avatars/${creator.slug}.svg`, avatarSvg(creator.name, palette[(i * 5 + 1) % palette.length]));
  write(`documents/id-${creator.slug}.pdf`, nationalId(creator, i));
});
// For accounts created by signing up inside the demo.
write("documents/sample-trade-licence.pdf", tradeLicence({ name: "New brand (demo sign-up)", city: "Baghdad" }, 77));
write("documents/sample-id.pdf", nationalId({ name: "New creator (demo sign-up)", person: "Demo Creator", city: "Baghdad" }, 77));
for (const shot of roster.screenshots) write(`posts/${shot.slug}.svg`, screenshotSvg(shot));
for (const r of roster.receipts) write(`receipts/receipt-${r.ref}.pdf`, receipt(r));
// Stands in for a file uploaded earlier in the tab whose in-memory copy a reload dropped.
write(
  "uploads/placeholder.svg",
  `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 320 200" width="320" height="200" role="img" aria-label="Uploaded file (demo placeholder)">
  <rect width="320" height="200" rx="16" fill="#f3f4f6" stroke="#d1d5db"/>
  <path d="M136 62h34l20 20v56h-54z" fill="#ffffff" stroke="#6b7280" stroke-width="3"/>
  <text x="160" y="170" text-anchor="middle" ${font} font-size="13" fill="#6b7280">Demo upload · reloaded</text>
</svg>
`,
);

const sorted = Object.fromEntries(Object.entries(manifest).sort(([a], [b]) => a.localeCompare(b)));
writeFileSync(join(seedDir, "demo-files.json"), `${JSON.stringify(sorted, null, 2)}\n`);
console.log(`Wrote ${Object.keys(manifest).length} files to public/demo and the size manifest.`);
