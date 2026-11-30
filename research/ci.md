# Akash — GitHub Actions CI implementation notes (Flutter + Android)

Scope: pinned action versions, JDK/Flutter setup, base64 keystore decoding from GitHub
Secrets, a debug fallback when secrets are unavailable (fork PRs), and artifact upload,
aligned with the files actually present in `/opt/data/work/akash`.

Confidence legend:

- `[VERIFIED]` — read from a primary doc/repository opened for this note; `[n]` points to
  **Sources**. Facts read from the local Akash repo are marked `[VERIFIED — local file]`.
- `[INFERRED]` — engineering choice not stated in the opened docs.
- `[UNTESTED]` — not executed in this environment.

Version numbers and SHAs below were resolved from the actions' own repositories and the
GitHub release API on **2026-11-30**; re-check before relying on them later.

---

## 1. Current Akash CI state (`[VERIFIED — local file]`)

`.github/workflows/ci.yml`:

- triggers: push on all branches + `v*` tags, `pull_request`, `workflow_dispatch`;
  `permissions: contents: write` at workflow level (broader than a build job needs —
  `[INFERRED]` least-privilege note).
- pins: `actions/checkout@v4`, `actions/setup-java@v4`, `subosito/flutter-action@v2`,
  `actions/upload-artifact@v4`, `softprops/action-gh-release@v2`.
- Java 17 (`temurin`), Flutter `3.50.1`, `cache: true`; runs `flutter pub get`,
  `flutter analyze`, `flutter test`, `./gradlew testDebugUnitTest --no-daemon`, then
  `flutter build apk --release --split-per-abi`.
- signing step decodes `${{ secrets.KEYSTORE_BASE64 }}` to `android/app/upload-keystore.jks`
  and writes `android/key.properties`, then sets `AKASH_SIGNING=release|debug` via
  `$GITHUB_ENV`.
- artifacts: `akash-test-reports`, `akash-apks-${{ github.sha }}`; on `v*` tags attaches
  APKs to a GitHub Release.

`android/app/build.gradle.kts`:

- Kotlin DSL (`.kts`), **not** Groovy. Namespace/applicationId
  `com.mitu.akash.akash`; Java 17 source/target and Kotlin JVM 17.
- `buildTypes.release.signingConfig = signingConfigs.getByName("debug")` is hardcoded.
  **No code reads `android/key.properties`**, so the workflow's decoded keystore and the
  `AKASH_SIGNING` flag are currently ignored: release APKs stay debug-signed. This is the
  single most important gap to fix. `[VERIFIED — local file]` + `[INFERRED]` (impact).

---

## 2. Pinned major versions (verified 2026-11-30)

| Action | Akash pin today | Latest tag found | Commit SHA dereferenced from that tag |
|---|---|---|---|
| `actions/checkout` | `@v4` | `v7.0.1` | `3d3c42e5aac5ba805825da76410c181273ba90b1` |
| `actions/setup-java` | `@v4` | `v6.3.0` | `d1374f8ac74474200d16ef8ecee22c7ae7a51880` |
| `subosito/flutter-action` | `@v2` | `v2.23.0` | `1a449444c387b1966244ae4d4f8c696479add0b2` |
| `actions/upload-artifact` | `@v4` | `v7.0.2` | `cf430e030ddbb5b0abf93d22962f4752f3646cd9` |

The existing `@v4`/`@v4`/`@v2`/`@v4` pins are valid *major* pins. Two upgrade pressures:

- `actions/setup-java` README states versions **v1 through v4 are deprecated** and
  recommends `v6`; inputs `distribution: temurin`, `java-version`, `cache: gradle` are
  unchanged. `[VERIFIED][8]`
- `actions/checkout` v5+ moved to the Node 24 runtime, requiring runner >= 2.327.1 and
  adding safer fork-PR handling in v7; v6 moved `persist-credentials` storage to
  `$RUNNER_TEMP`. `fetch-depth: 0` is required for tags/full history. `[VERIFIED][7]`
- `flutter-action` is still on major `v2`; it documents `channel`, `flutter-version`,
  `cache`, `pub-cache`, `cache-key`, and uses `actions/cache@v5` internally (runner >=
  2.327.1 for caching). `[VERIFIED][9]`
- `upload-artifact` v4+ artifacts are **immutable** and the same name cannot be written
  by two jobs; unique names such as `akash-apks-${{ github.sha }}` are correct. v3 was
  deprecated 2024-11-30; v4+ is unsupported on GHES (use v3.2.2 there). `[VERIFIED][10]`

Security: GitHub's secure-use guide recommends pinning to a **full-length commit SHA** and
trusting a tag only if you trust the creator (Verified creator badge). `[VERIFIED][11]`
So the safer form is:

```yaml
- uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1  # v7.0.1
- uses: actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6.3.0
- uses: subosito/flutter-action@1a449444c387b1966244ae4d4f8c696479add0b2 # v2.23.0
- uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
```

If Akash keeps its current majors, only swap the SHAs/comments for the `@v4` pins and
resolve those SHAs yourself. `softprops/action-gh-release@v2` is also a third-party action
and should be SHA-pinned by the same rule (SHA not resolved here). `[INFERRED]`

---

## 3. Exact signing step to replace lines 53–75 of `ci.yml`

Keep the existing secret names. Decode into a temp path, pass credentials via env (never
interpolate secrets into shell source), and gate the build on a flag written to
`$GITHUB_ENV`.

```yaml
      - name: Prepare release signing (base64 keystore, debug fallback)
        env:
          KEYSTORE_BASE64: ${{ secrets.KEYSTORE_BASE64 }}
          KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
          KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
          STORE_PASSWORD: ${{ secrets.STORE_PASSWORD }}
        run: |
          set -euo pipefail
          if [ -n "${KEYSTORE_BASE64:-}" ] && [ -n "${KEY_ALIAS:-}" ] && \
             [ -n "${KEY_PASSWORD:-}" ] && [ -n "${STORE_PASSWORD:-}" ]; then
            dest="$RUNNER_TEMP/akash-upload.jks"
            printf '%s' "$KEYSTORE_BASE64" | base64 --decode > "$dest"
            chmod 600 "$dest"
            test -s "$dest"   # fail fast on a corrupt/empty secret
            {
              echo "AKASH_KEYSTORE_FILE=$dest"
              echo "AKASH_KEY_ALIAS=$KEY_ALIAS"
              echo "AKASH_KEY_PASSWORD=$KEY_PASSWORD"
              echo "AKASH_STORE_PASSWORD=$STORE_PASSWORD"
            } >> "$GITHUB_ENV"
            echo "AKASH_SIGNING=release" >> "$GITHUB_ENV"
          else
            echo "AKASH_SIGNING=debug" >> "$GITHUB_ENV"
          fi

      - name: Build release APKs (split per ABI)
        run: flutter build apk --release --split-per-abi
```

Key facts:

- Secrets are **not passed** to workflows triggered from a fork (except `GITHUB_TOKEN`),
  and an unset secret evaluates to an empty string, so the four `-n` checks are the
  correct "are secrets available" test. `[VERIFIED][12]`
- Secrets cannot be referenced directly in `if:`; using `$GITHUB_ENV` (or job-level
  `env`) and then `if: env.AKASH_SIGNING == 'release'` is the documented workaround.
  `[VERIFIED][12][13]` The availability of GITHUB_ENV-written values in later steps'
  `env` is `[INFERRED]` (standard Actions behaviour, not spelled out in the docs opened).
- `printf '%s' "$KEYSTORE_BASE64" | base64 --decode` avoids injecting the secret into
  shell source and avoids the newline `echo` adds. `[VERIFIED][11][12]` + `[INFERRED]`
  (newline/base64 nuance). `base64 --decode` is the GNU form on `ubuntu-latest`;
  macOS uses `base64 -D`.
- Do not keep the keystore under `android/app/` where it could be caught by a broad
  artifact path; `$RUNNER_TEMP` plus `chmod 600` and a `if: always()` cleanup step is
  safer. `[INFERRED]`
- If the project keeps `android/key.properties`, ensure it is gitignored and never
  uploaded; it holds cleartext passwords. `[INFERRED]`

Optional artifact gating (so debug fallback artifacts are not mistaken for releases):

```yaml
      - name: Upload release APKs
        if: env.AKASH_SIGNING == 'release'
        uses: actions/upload-artifact@v4
        with:
          name: akash-apks-${{ github.sha }}
          path: build/app/outputs/flutter-apk/*.apk
          if-no-files-found: error

      - name: Upload debug fallback APKs
        if: env.AKASH_SIGNING != 'release'
        uses: actions/upload-artifact@v4
        with:
          name: akash-apks-debug-${{ github.sha }}
          path: build/app/outputs/flutter-apk/*.apk
          if-no-files-found: error
```

Release-signed and debug-signed artifacts must not share a name: `upload-artifact@v4+`
artifacts are immutable. `[VERIFIED][10]` Never publish a debug-signed APK/AAB to Play.
`[INFERRED]`

---

## 4. Gradle signing config

### 4a. Requested Groovy form (`android/app/build.gradle`)

Use this if the module is ever converted back to Groovy:

```groovy
// Put this before the `android { ... }` block.
def akashKeystorePath = System.getenv("AKASH_KEYSTORE_FILE")
def akashHaveKeystore = akashKeystorePath != null &&
        akashKeystorePath.trim().length() > 0 &&
        file(akashKeystorePath).exists()

android {
    signingConfigs {
        debug { /* default debug keystore */ }
        release {
            // Guard on file existence: a missing storeFile fails configuration.
            if (akashHaveKeystore) {
                storeFile file(akashKeystorePath)
                storePassword System.getenv("AKASH_STORE_PASSWORD")
                keyAlias System.getenv("AKASH_KEY_ALIAS")
                keyPassword System.getenv("AKASH_KEY_PASSWORD")
                // Omit storeType for JKS; add storeType "pkcs12" for PKCS#12. [INFERRED]
            }
        }
    }

    buildTypes {
        debug { signingConfig signingConfigs.debug }
        release {
            // Debug fallback keeps local/CI builds runnable with no secrets.
            // NEVER publish this artifact to Play. [INFERRED]
            signingConfig akashHaveKeystore ? signingConfigs.release : signingConfigs.debug
            minifyEnabled true
            shrinkResources true
            proguardFiles getDefaultProguardFile('proguard-android-optimize.txt'),
                    'proguard-rules.pro'
        }
    }
}
```

### 4b. Actual project form (`android/app/build.gradle.kts`)

Akash uses Kotlin DSL, so the Groovy block above is illustrative; this is the drop-in
replacement for its current hardcoded release debug signing:

```kotlin
import java.io.FileInputStream
import java.util.Properties

val akashKeystorePath = System.getenv("AKASH_KEYSTORE_FILE")
val akashStorePassword = System.getenv("AKASH_STORE_PASSWORD")
val akashKeyAlias = System.getenv("AKASH_KEY_ALIAS")
val akashKeyPassword = System.getenv("AKASH_KEY_PASSWORD")
val akashHaveKeystore = !akashKeystorePath.isNullOrBlank() &&
        !akashStorePassword.isNullOrBlank() &&
        !akashKeyAlias.isNullOrBlank() &&
        !akashKeyPassword.isNullOrBlank() &&
        file(akashKeystorePath!!).exists()

android {
    signingConfigs {
        create("release") {
            if (akashHaveKeystore) {
                storeFile = file(akashKeystorePath!!)
                storePassword = akashStorePassword
                keyAlias = akashKeyAlias
                keyPassword = akashKeyPassword
            }
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = if (akashHaveKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            // Keep existing minify/shrinker settings here if any are added.
        }
    }
}
```

All of §4 is `[INFERRED]` engineering guidance (Gradle DSL behaviour), not stated in the
Android/GitHub docs opened. If the workflow keeps writing `android/key.properties`, read
that `Properties` file instead of the four `AKASH_*` env vars; the `storeFile=` line in
the existing workflow is `app/upload-keystore.jks`, relative to the `android/` Gradle root.

Local encoding of the keystore (do once outside CI):

```bash
base64 -w 0 upload-keystore.jks > upload-keystore.b64   # Linux GNU base64
base64 -i upload-keystore.jks | pbcopy                   # macOS
```

`[INFERRED]` — tool-specific commands, not from the docs opened.

---

## 5. CI pitfalls

| Pitfall | Rule | Tag |
|---|---|---|
| Mutable `@vN` tags | Pin full 40-hex SHA with a `# vX.Y.Z` comment; trust tags only from trusted creators | `[VERIFIED][11]` |
| Stale major pin | `setup-java@v4` is deprecated upstream; evaluate `@v6` | `[VERIFIED][8]` |
| Fork PR has no secrets | All four secret checks fail; take the debug branch | `[VERIFIED][12]` |
| `if:` with secrets | Not allowed; use `$GITHUB_ENV` or job-level `env`, then `if: env.X` | `[VERIFIED][12][13]` |
| `runner.temp` in job-level `env` | Not available there (`runner` context is allowed in step-level `env`/`run`) | `[VERIFIED][13]` |
| Script injection | Pass values via `env:` and expand `"$VAR"`; never splice `${{ secrets.X }}` into `run:` | `[VERIFIED][11][12]` |
| Keystore decoding | Decode with `printf '%s' "$KEYSTORE_BASE64"` into `base64 --decode`; `chmod 600`, `test -s`, cleanup `if: always()` | `[INFERRED]` |
| Missing `storeFile` | Guard signing config on file/env presence before Gradle configures it | `[INFERRED]` |
| Debug-signed "release" | Current repo hardcodes debug signing for release; fix via §4b, and never publish debug artifacts | `[VERIFIED — local file]` + `[INFERRED]` |
| Duplicate artifact name | `upload-artifact@v4+` artifacts are immutable; one name per job/run | `[VERIFIED][10]` |
| Hidden secret upload | `include-hidden-files` defaults to false; leave it false | `[VERIFIED][10]` |
| Silent missing outputs | `if-no-files-found: error` on APK paths | `[VERIFIED][10]` |
| Cache/version drift | Keep exact `flutter-version: 3.50.1` and `java-version: '17'`; cache Flutter/pub | `[VERIFIED — local file]` + `[VERIFIED][9]` |
| Over-broad permissions | `contents: write` at workflow level is more than a build job needs | `[INFERRED]` |
| GHES | `upload-artifact@v4+` unsupported there; use v3.2.2 | `[VERIFIED][10]` |

## Sources

[7] https://github.com/actions/checkout
[8] https://github.com/actions/setup-java
[9] https://github.com/subosito/flutter-action
[10] https://github.com/actions/upload-artifact
[11] https://docs.github.com/en/actions/security-for-github-actions/security-guides/security-hardening-for-github-actions
[12] https://docs.github.com/en/actions/security-for-github-actions/security-guides/using-secrets-in-github-actions
[13] https://docs.github.com/en/actions/reference/workflows-and-actions/contexts
