import assert from "node:assert/strict";
import { describe, it } from "node:test";

import { scaleQuantity } from "../src/lib/scale.ts";

describe("scaleQuantity", () => {
  it("multiplies a quantity by the factor", () => {
    assert.equal(scaleQuantity(200, 0.5), 100);
    assert.equal(scaleQuantity(2, 5 / 4), 2.5);
    assert.equal(scaleQuantity(3, 1), 3);
  });

  it("leaves unmeasured lines as they are", () => {
    assert.equal(scaleQuantity(null, 2), null);
    assert.equal(scaleQuantity(undefined, 2), undefined);
  });
});
