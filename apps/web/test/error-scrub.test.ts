import assert from "node:assert/strict";
import { describe, it } from "node:test";

import { scrubEvent } from "../src/lib/error-scrub.ts";

describe("scrubEvent", () => {
  it("keeps what broke and drops the page, the people and the trail", () => {
    const event = scrubEvent({
      exception: { values: [{ type: "TypeError", value: "x is undefined" }] },
      request: { url: "https://mimos.home/shared/secret-token" },
      user: { ip_address: "203.0.113.7" },
      breadcrumbs: [{ message: "GET /api/v1/recipes?q=soup" }],
      transaction: "/shared/secret-token",
    });

    assert.deepEqual(event, {
      exception: { values: [{ type: "TypeError", value: "x is undefined" }] },
    });
  });
});
