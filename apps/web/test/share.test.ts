import assert from "node:assert/strict";
import { describe, it } from "node:test";

import { returnPath } from "../src/lib/return-to.ts";
import { importPath, redactShareToken, sharedPath, sharedRecipePath, shareLink } from "../src/lib/share.ts";

const TOKEN = "Q1s87y5FIhGxL4Rvgc1Zy9pxIwXwTTOQyBjFRmS0lic";
const RECIPE = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";

describe("share paths", () => {
  it("keeps the token in every page of the share", () => {
    assert.equal(sharedPath(TOKEN), `/shared/${TOKEN}`);
    assert.equal(sharedRecipePath(TOKEN, RECIPE), `/shared/${TOKEN}/recipes/${RECIPE}`);
  });

  it("makes the link on this Mimos, whatever the app URL ends with", () => {
    assert.equal(shareLink("https://mimos.example", TOKEN), `https://mimos.example/shared/${TOKEN}`);
    assert.equal(shareLink("https://mimos.example/", TOKEN), `https://mimos.example/shared/${TOKEN}`);
  });

  it("redacts the token from a logged API URL", () => {
    const api = "http://api:8080/api/v1";
    assert.equal(redactShareToken(`${api}/public/shared-recipes/${TOKEN}`), `${api}/public/shared-recipes/{token}`);
    assert.equal(
      redactShareToken(`${api}/public/shared-recipes/${TOKEN}/recipes/${RECIPE}/pictures/x`),
      `${api}/public/shared-recipes/{token}/recipes/${RECIPE}/pictures/x`,
    );
    assert.equal(redactShareToken(`${api}/public/recipes/soup?q=a`), `${api}/public/recipes/soup?q=a`);
  });

  it("redacts the token from the web's own share addresses too", () => {
    assert.equal(redactShareToken(`/shared/${TOKEN}`), "/shared/{token}");
    assert.equal(
      redactShareToken(`GET /shared/${TOKEN}/recipes/${RECIPE}?x=1`),
      `GET /shared/{token}/recipes/${RECIPE}?x=1`,
    );
    assert.equal(redactShareToken(`/app/shared/${TOKEN}`), "/app/shared/{token}");
    assert.equal(redactShareToken("GET /shared/[token]"), "GET /shared/{token}");
  });

  it("imports from a page sign-in can return to", () => {
    assert.equal(returnPath({ returnTo: importPath(TOKEN) }), `/app/shared/${TOKEN}`);
  });
});
