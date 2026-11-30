# Akash — GitHub Actions CI implementation notes (Flutter + Android)

Scope: pinned action versions, JDK/Flutter setup, base64 keystore decoding from
GitHub Secrets, a debug fallback when secrets are unavailable (fork PRs), and artifact
upload.

Confidence legend:

- `[VERIFIED]` — read from a primary doc/repository opened for this note; `[n]` points to
  **Sources**.
- `[INFERRED]` — engineering choice not stated in the opened docs.
- `[UNTESTED]` — the workflow has not been executed in this environment.

Version numbers and SHAs below were resolved from the actions' own repositories and the
GitHub release API on **2026-11-30**; re-check before relying on them later.

---

## 1. Pinned action versions

| Action | Pinned major used here | Exact tag resolved 2026-11-30 | Commit SHA (40 hex, from the tag) |
|---|---|---|---|
| `actions/checkout` | `@v7` | `v7.0.1` | `3d3c42e5aac5ba805825da76410c181273ba90b1` |
| `actions/setup-java` | `@v6` | `v6.3.0` | `d1374f8ac74474200d16ef8ecee22c7ae7a51880` |
| `subosito/flutter-action` | `@v2` | `v2.23.0` | `1a449444c387b1966244ae4d4f8c696479add0b2` |
| `actions/upload-artifact` | `@v7` | `v7.0.2` | `cf430e030ddbb5b0abf93d22962f4752f3646cd9` |

Evidence from the opened docs:

- `actions/checkout` README is "Checkout v7"; v7 adds safer fork-PR handling, v6 moved
  `persist-credentials` storage out of `.git/config` into `$RUNNER_TEMP`, v5 moved to the
  Node 24 runtime (runner >= 2.327.1), and `fetch-depth: 0` is required for full
  tag/history access. `[VERIFIED][7]`
- `actions/setup-java` README documents v6 and explicitly says v1–v4 are deprecated;
  inputs `distribution: temurin`, `java-version`, and `cache: gradle` are documented.
  The README examples use Java 25, but Akash should pin the JDK required by its
  Android Gradle Plugin (17 or 21), not float to the README example. `[VERIFIED][8]` +
  `[INFERRED]` (which JDK Akash needs).
- `subosito/flutter-action` README shows `@v2`, inputs `channel`, `flutter-version`,
  `cache`, `pub-cache`, `cache-key`; it uses `actions/cache@v5` internally and requires
  runner >= 2.327.1 for cache support. `[VERIFIED][9]`
- `actions/upload-artifact` README shows `@v7` in all current examples; v3 was
  deprecated on 2024-11-30. `[VERIFIED][10]`

Security recommendation: GitHub's secure-use guide says to pin actions to a **full-length
commit SHA** and to trust a tag only if you trust the creator (Verified creator badge is
a useful signal). `[VERIFIED][11]` Therefore the workflow below uses SHA pins with a
`# vX.Y.Z` comment. If policy permits major tags, the equivalent lines are:

```yaml
- uses: actions/checkout@v7
- uses: actions/setup-java@v6
- uses: subosito/flutter-action@v2
- uses: actions/upload-artifact@v7
```

---

## 2. Complete workflow (`.github/workflows/flutter-android.yml`)

```yaml
name: flutter-android

on:
  push:
    branches: [main]
  pull_request:
  workflow_dispatch:

jobs:
  build:
    runs-on: ubuntu-latest
    timeout-minutes: 45

    env:
      # [VERIFIED] An unset secret evaluates to an empty string, so this becomes
      # the literal string 'true' or 'false'. Secrets are allowed in job-level
      # env, but NOT directly in `if:` conditions. [12][13]
      SIGNING_AVAILABLE: ${{ secrets.ANDROID_KEYSTORE_BASE64 != '' && secrets.ANDROID_KEYSTORE_PASSWORD != '' && secrets.ANDROID_KEY_ALIAS != '' && secrets.ANDROID_KEY_PASSWORD != '' }}
      # [VERIFIED] Pass secrets via environment variables; do not interpolate
      # them into shell source, which is a script-injection risk. [11][12]
      AKASH_KEYSTORE_PASSWORD: ${{ secrets.ANDROID_KEYSTORE_PASSWORD }}
      AKASH_KEY_ALIAS: ${{ secrets.ANDROID_KEY_ALIAS }}
      AKASH_KEY_PASSWORD: ${{ secrets.ANDROID_KEY_PASSWORD }}
      # [VERIFIED] `runner` context is NOT available in job-level env, so use a
      # literal path here. It IS available in step-level env. [13]
      AKASH_KEYSTORE_FILE: /tmp/akash-upload.jks

    steps:
      - name: Checkout
        uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1
        with:
          fetch-depth: 0            # [VERIFIED] needed for tags/full history [7]
          persist-credentials: false # [INFERRED] least privilege for a build job

      - name: Set up JDK
        uses: actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6.3.0
        with:
          distribution: temurin     # [VERIFIED][8]
          java-version: '17'        # pin to the JDK Akash's AGP requires [8]
          cache: gradle             # [VERIFIED][8]

      - name: Set up Flutter
        uses: subosito/flutter-action@1a449444c387b1966244ae4d4f8c696479add0b2 # v2.23.0
        with:
          channel: stable
          # [INFERRED] Pin an exact SDK for reproducible builds; `stable` floats.
          flutter-version: '3.35.0'   # replace with the version pinned by the project
          cache: true
          pub-cache: true
          cache-key: 'flutter-:os:-:channel:-:version:-:arch:-:hash:' # [VERIFIED][9]

      - name: Get dependencies
        run: flutter pub get

      - name: Analyze
        run: flutter analyze

      - name: Test
        run: flutter test

      - name: Decode base64 keystore
        if: env.SIGNING_AVAILABLE == 'true'
        env:
          KEYSTORE_B64: ${{ secrets.ANDROID_KEYSTORE_BASE64 }}
        run: |
          set -euo pipefail
          mkdir -p "$(dirname "$AKASH_KEYSTORE_FILE")"
          chmod 700 "$(dirname "$AKASH_KEYSTORE_FILE")"
          # [INFERRED] printf avoids a trailing newline; `base64 --decode` is the
          # GNU form available on ubuntu-latest (macOS uses `base64 -D`).
          printf '%s' "$KEYSTORE_B64" | base64 --decode > "$AKASH_KEYSTORE_FILE"
          chmod 600 "$AKASH_KEYSTORE_FILE"
          # Fail fast on a corrupt/empty secret rather than a confusing Gradle error.
          test -s "$AKASH_KEYSTORE_FILE"

      - name: Build
        run: |
          set -euo pipefail
          if [ "$SIGNING_AVAILABLE" = "true" ]; then
            flutter build appbundle --release
          else
            # [VERIFIED] Secrets are not passed to fork-PR workflows. [12]
            # [INFERRED] Still produce a runnable, debug-signed artifact.
            flutter build apk --debug
          fi

      - name: Upload signed app bundle
        if: env.SIGNING_AVAILABLE == 'true'
        uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
        with:
          name: akash-app-release       # [VERIFIED] names must be unique [10]
          path: build/app/outputs/bundle/release/app-release.aab
          if-no-files-found: error
          retention-days: 14

      - name: Upload debug fallback APK
        if: env.SIGNING_AVAILABLE != 'true'
        uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
        with:
          name: akash-apk-debug         # distinct name from the release artifact
          path: build/app/outputs/flutter-apk/app-debug.apk
          if-no-files-found: error
          retention-days: 7

      - name: Remove keystore
        if: always()
        run: rm -f "$AKASH_KEYSTORE_FILE"
```

Notes on the workflow:

- `jobs.<job_id>.env` supports `secrets` and `env`-style expressions, and
  `jobs.<job_id>.steps.if` supports `env` but **not** `secrets`; hence the
  `SIGNING_AVAILABLE` indirection. `[VERIFIED][12][13]`
- Secrets are not passed to workflows triggered from a forked repository (with the
  exception of `GITHUB_TOKEN`), so fork PRs always take the debug branch. `[VERIFIED][12]`
- Secrets are redacted but redaction is not guaranteed in every transformed form; keep
  them out of command lines and only in env vars/stdin. `[VERIFIED][11][12]`
- Output paths (`app-release.aab`, `app-debug.apk`) are Flutter conventions. `[INFERRED]`
- `[UNTESTED]`: the workflow has not been run on GitHub.

---

## 3. Gradle signing config (`android/app/build.gradle`, Groovy)

```groovy
// Put this before the `android { ... }` block.
def akashKeystorePath = System.getenv("AKASH_KEYSTORE_FILE")
def akashHaveKeystore = akashKeystorePath != null &&
        akashKeystorePath.trim().length() > 0 &&
        file(akashKeystorePath).exists()

android {
    signingConfigs {
        debug {
            // Uses the default Android debug keystore.
        }
        release {
            // [INFERRED] Only configure release signing when the keystore file
            // actually exists; otherwise Gradle fails on a missing storeFile.
            if (akashHaveKeystore) {
                storeFile file(akashKeystorePath)
                storePassword System.getenv("AKASH_KEYSTORE_PASSWORD")
                keyAlias System.getenv("AKASH_KEY_ALIAS")
                keyPassword System.getenv("AKASH_KEY_PASSWORD")
                // Omit storeType for a JKS keystore; add
                //     storeType "pkcs12"
                // only if the file was generated as PKCS#12. [INFERRED]
            }
        }
    }

    buildTypes {
        debug {
            signingConfig signingConfigs.debug
        }
        release {
            // [INFERRED] Debug fallback keeps local/CI builds runnable when no
            // signing secrets are present. NEVER publish this artifact to Play.
            signingConfig akashHaveKeystore ? signingConfigs.release : signingConfigs.debug
            minifyEnabled true
            shrinkResources true
            proguardFiles getDefaultProguardFile('proguard-android-optimize.txt'),
                    'proguard-rules.pro'
        }
    }
}
```

Why `SIGNING_AVAILABLE` checks all four secrets: if the base64 secret is present but a
password/alias is missing, the file decodes yet signing fails. Treating that case as
"no signing" avoids a confusing mid-build failure. `[INFERRED]`

Local keystore encoding (do this once, outside CI):

```bash
# Linux (GNU base64): -w 0 prevents line wrapping
base64 -w 0 upload-keystore.jks > upload-keystore.b64
# macOS:
base64 -i upload-keystore.jks | pbcopy
```

`[INFERRED]` — these are tool-specific commands, not from the docs opened.

---

## 4. CI pitfalls

| Pitfall | Rule | Tag |
|---|---|---|
| Mutable `@vN` tags | Pin full 40-hex SHA with a `# vX.Y.Z` comment; use tags only if you trust the creator | `[VERIFIED][11]` |
| Fork PR secret leak | Secrets are absent on fork PRs; gate on job-level env, not `if: secrets...` | `[VERIFIED][12][13]` |
| `if:` with secrets | Not allowed; set job-level env then test `env.X` | `[VERIFIED][12][13]` |
| `runner.temp` in job env | Not available there; use step-level env or a literal path | `[VERIFIED][13]` |
| Script injection | Set secret/untrusted values as env vars and expand `"$VAR"`; never splice `${{ secrets.X }}` into `run:` | `[VERIFIED][11][12]` |
| Keystore secret inline | Use `printf '%s' "$KEYSTORE_B64" | base64 --decode`, chmod 600, delete with `if: always()` | `[INFERRED]` |
| Missing storeFile | Guard `signingConfigs.release` on `file(path).exists()` | `[INFERRED]` |
| Debug-signed release | Never upload to Play; keep a separate artifact name | `[INFERRED]` |
| Duplicate artifact name | `upload-artifact@v4+` artifacts are immutable; one name per job/run | `[VERIFIED][10]` |
| Hidden secret upload | `include-hidden-files` defaults to false; leave it false | `[VERIFIED][10]` |
| Silent missing outputs | `if-no-files-found: error` and check paths after build | `[VERIFIED][10]` |
| Cache/version drift | Pin exact `flutter-version` and JDK; record cache keys from `pubspec.lock` | `[VERIFIED][8][9]` + `[INFERRED]` |
| GHES | `upload-artifact@v4+` unsupported on GitHub Enterprise Server; use v3.2.2 there | `[VERIFIED][10]` |

## Sources

[7] https://github.com/actions/checkout
[8] https://github.com/actions/setup-java
[9] https://github.com/subosito/flutter-action
[10] https://github.com/actions/upload-artifact
[11] https://docs.github.com/en/actions/security-for-github-actions/security-guides/security-hardening-for-github-actions
[12] https://docs.github.com/en/actions/security-for-github-actions/security-guides/using-secrets-in-github-actions
[13] https://docs.github.com/en/actions/reference/workflows-and-actions/contexts
