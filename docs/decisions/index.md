# Decisions

Architecture decision records (ADRs). Each records a decision that a future
contributor could plausibly make differently, with the context that made it
right at the time.

| ADR                                                                 | Decision                  |
| ------------------------------------------------------------------- | ------------------------- |
| [ADR-0001](adr-0001-backend-module-layout.md)                       | Backend module layout     |
| [ADR-0002](adr-0002-formatting-null-safety-toolchain.md)            | Formatting and null-safety toolchain |
| [ADR-0003](adr-0003-openapi-contract-pipeline.md)                  | OpenAPI contract pipeline             |
| [ADR-0004](adr-0004-frontend-auth-in-the-browser.md)              | Frontend auth in the browser          |
| [ADR-0005](adr-0005-core-product-domain.md)                        | Core product domain and public API surface |
| [ADR-0006](adr-0006-plugin-system.md)                              | Plugin system (extension API v1) |
| [ADR-0007](adr-0007-unmeasured-ingredients.md)                     | Unmeasured ingredients |
| [ADR-0008](adr-0008-visual-direction.md)                           | Visual direction (Evening Kitchen) |
| [ADR-0009](adr-0009-plugin-context-today.md)                       | Tell plugins which day it is (proposed) |
| [ADR-0010](adr-0010-keycloak-login-theme.md)                       | Keycloak login theme |
| [ADR-0011](adr-0011-account-export-import.md)                      | Account export and import |
| [ADR-0012](adr-0012-published-images.md)                           | Published images and runtime web config |
| [ADR-0013](adr-0013-per-user-plugin-opt-in.md)                     | Plugins are opt-in per user |
| [ADR-0014](adr-0014-agent-access-mcp.md)                           | Agent access over MCP |
| [ADR-0015](adr-0015-ingredient-catalog.md)                         | Ingredient catalog and calculated nutrition |
| [ADR-0016](adr-0016-personal-ingredients.md)                       | Personal ingredients and the ingredient search |
| [ADR-0017](adr-0017-plugin-week-panels.md)                         | Week panels, and plugins that remember their users |
| [ADR-0018](adr-0018-recipes-as-ingredients.md)                     | Recipes as ingredients |
| [ADR-0019](adr-0019-households.md)                                 | Households |
| [ADR-0020](adr-0020-sign-up.md)                                    | Sign-up |
| [ADR-0021](adr-0021-keycloak-follows-app-theme.md)                 | Keycloak pages follow the app theme |
| [ADR-0022](adr-0022-training-fuel-targets.md)                      | Training-aware fuel targets |
| [ADR-0023](adr-0023-recipe-pictures.md)                            | Recipe pictures |
| [ADR-0024](adr-0024-stay-signed-in.md)                             | Stay signed in |
| [ADR-0025](adr-0025-food-product-lookup.md)                        | Food product lookup by barcode |
| [ADR-0026](adr-0026-planned-foods.md)                              | Planned foods |
| [ADR-0027](adr-0027-shopping-list-added-items.md)                  | Items added to the shopping list by hand |
| [ADR-0028](adr-0028-plan-ledger.md)                                | The plan page is a ledger |
| [ADR-0029](adr-0029-android-app.md)                                | Native Android app |
| [ADR-0030](adr-0030-app-https-only.md)                            | The Android app connects over HTTPS only |
| [ADR-0031](adr-0031-no-cloud-provider.md)                         | Mimos depends on no cloud provider |
| [ADR-0032](adr-0032-object-storage.md)                            | Object storage: any S3-compatible server, Garage as reference |
| [ADR-0034](adr-0034-offline-shopping-list.md)                     | The app's shopping list works offline            |
| [ADR-0035](adr-0035-recipe-ratings.md)                            | Recipe ratings                                   |
| [ADR-0036](adr-0036-recipe-tabs.md)                               | Recipe tabs                                      |
| [ADR-0037](adr-0037-recipe-sharing.md)                            | Recipe sharing                                   |
| [ADR-0038](adr-0038-plan-notes.md)                                | Plan notes                                       |
| [ADR-0039](adr-0039-press-and-popover-motion.md)                  | Press and popover motion                         |
| [ADR-0040](adr-0040-depth-and-purposeful-motion.md)               | Depth and purposeful motion                      |
| [ADR-0041](adr-0041-java-25.md)                                   | Java 25                                          |
| [ADR-0042](adr-0042-edit-shopping-list-items.md)                  | Change and remove shopping list items            |
| [ADR-0043](adr-0043-observability.md)                             | Opt-in observability for operators               |
| [ADR-0044](adr-0044-recipe-history.md)                            | When a recipe was last eaten, while planning     |
| [ADR-0045](adr-0045-recipe-options.md)                           | Recipe options                                   |
| [ADR-0046](adr-0046-switch.md)                                   | Switch                                           |

New ADRs are sequential: `adr-NNNN-title.md`, with the numbering in this
index. Once accepted, an ADR is never rewritten — superseding decisions get
their own ADR that links back.
