// Saves the running API's OpenAPI spec to src/lib/api/openapi.json.
// Usage: npm run api:pull   (API_URL defaults to http://localhost:8080), then npm run api:types
import { writeFile } from "node:fs/promises";

const base = process.env.API_URL ?? "http://localhost:8080";
const res = await fetch(`${base}/v3/api-docs`);
if (!res.ok) {
  console.error(`GET ${base}/v3/api-docs -> ${res.status}`);
  process.exit(1);
}
const spec = await res.json();
delete spec.servers;
await writeFile(new URL("../src/lib/api/openapi.json", import.meta.url), JSON.stringify(spec, null, 2) + "\n");
console.log("Wrote src/lib/api/openapi.json");
