{ pkgs, ... }:

# Nix dev shell for working on Mimos without installing toolchains on the
# host. Versions track CI (.github/workflows/): JDK 21, Node 22,
# Python 3.13 for MkDocs. Docker itself is NOT provided here — Testcontainers
# and compose need a host daemon (e.g. `virtualisation.docker.enable = true`
# on NixOS); only the CLI is on the PATH.
let
  mobileVersions = (builtins.fromTOML (builtins.readFile ./apps/mobile/gradle/libs.versions.toml)).versions;
  android = pkgs.androidenv.composeAndroidPackages {
    # System images follow platformVersions; the emulator runs targetSdk.
    platformVersions = [ mobileVersions.compileSdk mobileVersions.targetSdk ];
    buildToolsVersions = [ mobileVersions.buildTools ];
    includeEmulator = true;
    includeSystemImages = true;
    systemImageTypes = [ "default" ];
    abiVersions = [ "x86_64" ];
  };
  androidSdk = "${android.androidsdk}/libexec/android-sdk";
  # The emulator's browser (`harness mobile`): the default system image ships
  # none, and sign-in (ADR-0029) runs in one. Cromite is free software and
  # Chromium-based; the APK is fixed by hash here, never fetched at run time.
  cromite = pkgs.fetchurl {
    url = "https://github.com/uazo/cromite/releases/download/v153.0.8010.37-11507ac1061b5ea227806f5e84db5a57df6ccf6a/x64_ChromePublic.apk";
    sha256 = "0sihb3ilz203z51ip4g3hj0sir8m67hqmhfjs616lyd1jy70qgpn";
  };
in
{
  # Backend: Java 21 + the checked-in Maven wrapper (./mvnw), which pins and
  # downloads its own Maven version — no Maven package needed.
  languages.java = {
    enable = true;
    jdk.package = pkgs.jdk21;
  };

  # Frontend, API client/SDK generation, and plugins (npm workspaces).
  # package.json engines + country-week need Node >= 22.18.
  languages.javascript = {
    enable = true;
    package = pkgs.nodejs_22;
    npm.enable = true;
  };

  # Docs: MkDocs pinned via docs/requirements.txt, same as CI.
  languages.python = {
    enable = true;
    package = pkgs.python313;
    venv = {
      enable = true;
      requirements = ./docs/requirements.txt;
    };
  };

  packages = [
    pkgs.docker-client
    pkgs.docker-compose
    pkgs.git
    # Agent harness: ad-hoc inspection of JSON evidence in .harness/runs/.
    pkgs.jq
    # Exploratory browsing for agents (registered in .mcp.json); its wrapper
    # points at the same nixpkgs browsers as below.
    pkgs.playwright-mcp
    # Rebuilding the committed web fonts (apps/web/src/fonts/README.md):
    # pyftsubset subsets the upstream TTFs, woff2_compress packs them. The
    # product build only uses the committed files.
    pkgs.python313Packages.fonttools
    pkgs.woff2
    android.androidsdk
    pkgs.maestro
  ];

  # Browsers for `harness ui` (Playwright scenarios) come from nixpkgs:
  # Playwright's downloaded builds don't run on NixOS, and agent tooling comes
  # from devenv anyway. The npm @playwright/test pin in tools/harness must equal
  # pkgs.playwright-driver.version, or the browser revisions won't match —
  # enterTest checks it; bump both together when devenv.lock moves.
  env = {
    PLAYWRIGHT_BROWSERS_PATH = "${pkgs.playwright-driver.browsers}";
    PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD = "1";
    PLAYWRIGHT_SKIP_VALIDATE_HOST_REQUIREMENTS = "true";
    ANDROID_HOME = androidSdk;
    ANDROID_SDK_ROOT = androidSdk;
    MIMOS_ANDROID_BROWSER_APK = "${cromite}";
    # The aapt2 AGP downloads from Maven does not run on NixOS; use the SDK's.
    GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${androidSdk}/build-tools/${mobileVersions.buildTools}/aapt2";
  };

  # Agent harness (docs/harness/): deploy, drive, observe, and debug the local
  # stack. Agents call it as `devenv shell -- harness <cmd>`.
  scripts.harness = {
    exec = ''node "$DEVENV_ROOT/tools/harness/src/cli.ts" "$@"'';
    description = "Mimos agent harness — harness --help";
  };

  enterShell = ''
    # stderr, so `devenv shell -- <cmd>` leaves the command's stdout clean
    # (e.g. TOKEN=$(devenv shell -- harness token)).
    echo "mimos dev shell: $(java -version 2>&1 | head -n1), node $(node --version)" >&2
    # Commit subjects are checked as they are written, not only on the PR.
    if [ -d .git ] && [ "$(git config core.hooksPath)" != tools/git-hooks ]; then
      git config core.hooksPath tools/git-hooks
    fi
    if ! docker info >/dev/null 2>&1; then
      echo "warning: no Docker daemon reachable — ./mvnw verify (Testcontainers) and compose need one" >&2
    fi
  '';

  enterTest = ''
    java -version 2>&1 | grep -q '"21'
    node -e 'const [a,b]=process.versions.node.split(".").map(Number); process.exit(a>22||(a===22&&b>=18)?0:1)'
    mkdocs --version
    ./mvnw -v
    harness --version
    pinned=$(jq -r '.devDependencies["@playwright/test"]' tools/harness/package.json)
    if [ "$pinned" != "${pkgs.playwright-driver.version}" ]; then
      echo "tools/harness pins @playwright/test $pinned but nixpkgs' playwright-driver is ${pkgs.playwright-driver.version} — pin it exactly to match" >&2
      exit 1
    fi
  '';
}
