import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { currentCreatorStats, resetCreatorStats, showsPostNumbers, watchCreatorStats } from "./platforms";

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (body: unknown) => new Response(JSON.stringify(body), { status: 200, headers: { "Content-Type": "application/json" } });

/** Subscribes as a page does and waits for the API's answer to arrive. */
async function watched() {
  const changed = new Promise<void>((resolve) => {
    const stop = watchCreatorStats(() => {
      stop();
      resolve();
    });
  });
  await changed;
  return currentCreatorStats();
}

beforeEach(() => {
  vi.stubGlobal("fetch", fetchMock);
  resetCreatorStats();
});

afterEach(() => {
  fetchMock.mockReset();
  vi.unstubAllGlobals();
});

describe("which platforms can be connected (THE-24)", () => {
  it("is not ready, and shows no stats, until the API has answered", () => {
    expect(currentCreatorStats()).toEqual({ ready: false, on: false, platforms: [] });
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("turns the stats parts on when the API lists a platform, and asks only once for every page", async () => {
    fetchMock.mockImplementation(async () => json({ platforms: [{ platform: "instagram", simulated: true }] }));
    expect(await watched()).toEqual({ ready: true, on: true, platforms: [{ platform: "instagram", simulated: true }] });
    watchCreatorStats(() => {})();
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("keeps them off when no platform has an adapter: the site looks as it did before platforms", async () => {
    fetchMock.mockImplementation(async () => json({ platforms: [] }));
    expect(await watched()).toEqual({ ready: true, on: false, platforms: [] });
  });

  it("keeps them off when the API cannot be reached, and asks again the next time", async () => {
    fetchMock.mockImplementationOnce(async () => {
      throw new TypeError("offline");
    });
    expect(await watched()).toEqual({ ready: true, on: false, platforms: [] });
    fetchMock.mockImplementation(async () => json({ platforms: [{ platform: "tiktok", simulated: false }] }));
    expect((await watched()).on).toBe(true);
  });
});

describe("whether a report shows the numbers read from posts (THE-39)", () => {
  const none = { ready: true, on: false, platforms: [] };
  const instagramOnly = { ready: true, on: true, platforms: [{ platform: "instagram" as const, simulated: true }] };

  it("shows none while no platform can be connected, or before the API has answered", () => {
    expect(showsPostNumbers(none)).toBe(false);
    expect(showsPostNumbers(none, ["instagram"])).toBe(false);
    expect(showsPostNumbers({ ready: false, on: false, platforms: [] }, ["instagram", "tiktok"])).toBe(false);
  });

  it("shows them for a report across platforms when any can be connected, and for a campaign when one of its own can", () => {
    expect(showsPostNumbers(instagramOnly)).toBe(true);
    expect(showsPostNumbers(instagramOnly, ["tiktok", "instagram"])).toBe(true);
    expect(showsPostNumbers(instagramOnly, ["youtube"])).toBe(false);
    expect(showsPostNumbers(instagramOnly, [])).toBe(true);
  });
});
