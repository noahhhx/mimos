# syntax=docker/dockerfile:1

# A fake Open Food Facts for the harness (deploy/docker/compose.fakes.yml),
# never part of the product stack. Zero dependencies: it runs straight from
# TypeScript source on Node's native type stripping, so the image needs
# nothing but its source. The harness gate typechecks and tests it.
FROM node:22-alpine@sha256:83d923b3c7447fd998cbada9d918d67f64efc7375a104f4ce681f0e8cd496400

RUN addgroup --system --gid 1001 mimos \
 && adduser --system --uid 1001 --ingroup mimos --home /app mimos

WORKDIR /app
ENV PORT=8080

COPY --chown=mimos:mimos tools/harness/fakes/open-food-facts/src ./src

USER mimos
EXPOSE 8080
CMD ["node", "src/server.ts"]
