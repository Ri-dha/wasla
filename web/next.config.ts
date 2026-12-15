import type { NextConfig } from "next";

// Where the Spring Boot API runs. Rewrites are resolved at build time, so set API_URL when
// building the Docker image (compose passes http://api:8080).
const apiUrl = process.env.API_URL ?? "http://localhost:8080";

const nextConfig: NextConfig = {
  output: "standalone",
  cacheComponents: true,
  partialPrefetching: true,
  // Always give the demo flag a value, so it is written into the bundle as a constant and a build
  // without it drops the demo data (see getDataSource in src/lib/data/index.ts).
  env: { NEXT_PUBLIC_WASLA_DEMO: process.env.NEXT_PUBLIC_WASLA_DEMO === "true" ? "true" : "false" },
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  async rewrites() {
    // Same-origin API calls keep the refresh cookie first-party and avoid CORS.
    return [{ source: "/api/:path*", destination: `${apiUrl}/api/:path*` }];
  },
};

export default nextConfig;
