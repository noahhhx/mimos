# ADR-0041: Java 25

- Status: Accepted
- Date: 2026-12-17
- Supersedes: the "Java 21 LTS" constraint in
  [ADR-0001](adr-0001-backend-module-layout.md) and the
  `-XDaddTypeAnnotationsToSymbol=true` flag in
  [ADR-0002](adr-0002-formatting-null-safety-toolchain.md)

## Context

The backend was built for Java 21, the LTS release at the time
(ADR-0001). Java 25 is the next LTS release. Every tool in the build
supports it: Spring Boot 4.2, Error Prone with NullAway, Spotless with
palantir-java-format, ArchUnit, and, for the Android app, Gradle 9.9
with AGP 9.5.

## Decision

- **The backend targets Java 25.** That covers `java.version` in the root
  POM, the JDK in devenv and in every CI job, and the Temurin 25 images in
  `apps/api/Dockerfile`. They move together, as the Dependabot config
  already requires.
- **Drop `-XDaddTypeAnnotationsToSymbol=true`.** Error Prone needed it
  on JDK 21 (ADR-0002). On JDK 22 and later it is the default.
- **The Android app's bytecode target does not change.** Only the JDK
  that runs Gradle moves to 25.

## Consequences

- Backend code can use the language and library features finalized
  between 22 and 25.
- Contributors outside devenv need a JDK 25 to build the backend.
