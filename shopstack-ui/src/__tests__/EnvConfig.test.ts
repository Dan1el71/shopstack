import { API_BASE_URL } from "../env-config";

/**
 * The production bundle is served by the same Nginx that proxies /api/, so an
 * unset build variable must stay same-origin instead of falling back to
 * localhost.
 */
describe("API base URL", () => {
  it("defaults to same-origin", () => {
    expect(API_BASE_URL).toBe("");
  });
});
