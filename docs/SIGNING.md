# Release signing

## The key

- Release builds are signed with the **upload key** created on 2026-12-16
  (alias `chronova-upload`, RSA 4096, PKCS12 keystore, valid 10000 days).
- The keystore and its passwords live **outside git**: on the maintainer's
  machine under `~/.config/chronova-android-signing/` (backed up in the
  maintainer's password manager) and in GitHub Actions secrets.
- No keystore and no password may ever be committed. `.gitignore` blocks
  `*.jks`, `*.keystore` and `keystore.properties`.

## The old key is burned

`chronova-release-key.keystore` and its password were committed to this public
repository. They are removed from the tree, but git history still holds them,
so **anyone can sign APKs with that key**. Never use it again, and do not trust
any APK signed with it that did not come from this repository's GitHub
Releases. Releases from 2026-12-16 on are signed with the new key; they do not
install as an update over a build signed with the old key.

## GitHub Actions secrets

| Secret | Content |
|--------|---------|
| `ANDROID_KEYSTORE_BASE64` | `base64 -w0` of the keystore file |
| `ANDROID_KEYSTORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | key alias (`chronova-upload`) |
| `ANDROID_KEY_PASSWORD` | key password (same as the keystore password: PKCS12) |

They are used only by `.github/workflows/release.yml`, which runs only by
manual `workflow_dispatch` in the `release` environment. It builds
`assembleRelease` + `bundleRelease`, verifies the APK signature, uploads the
signed APK and AAB as workflow artifacts and deletes the decoded keystore.
`build.yml` (pull requests) gets no secrets and builds an unsigned release.

The verify step in `release.yml` fails unless the APK's signer certificate
SHA-256 equals `EXPECTED_CERT_SHA256` in the workflow
(`73b4e2bd0c0e106846c29053134cbbb383ae4df9e9029b2dbec2320b084a0e50`).

### Hardening (repo settings, done by hand)

The four secrets are repository secrets today, so any workflow run that a
user with write access starts (for example from a pushed branch) can read
them. To limit them to reviewed releases from `main`:

1. Settings → Environments → `release`: deployment branches "Selected
   branches" = `main`, optionally required reviewers.
2. Move the four secrets into that environment
   (`gh secret set NAME --env release -R nx-solutions-ug/chronova-android < file`)
   and delete the repository-level copies.

## Building a signed release locally

`app/build.gradle` signs the release build type only when all four values are
present, read from the environment first, else from a git-ignored
`keystore.properties` in the repo root:

| Environment variable | `keystore.properties` key |
|----------------------|---------------------------|
| `ANDROID_KEYSTORE_FILE` | `storeFile` (absolute, or relative to the repo root) |
| `ANDROID_KEYSTORE_PASSWORD` | `storePassword` |
| `ANDROID_KEY_ALIAS` | `keyAlias` |
| `ANDROID_KEY_PASSWORD` | `keyPassword` |

```bash
set -a
. ~/.config/chronova-android-signing/passwords-2026-12-16.env
set +a
ANDROID_KEYSTORE_FILE=~/.config/chronova-android-signing/upload-2026-12-16.jks \
  ./gradlew assembleRelease
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

Without these values `./gradlew assembleRelease` still works and produces
`app-release-unsigned.apk`; `./gradlew check` and debug builds never need them.

## Rotating the key again

1. Create a new keystore outside git with `keytool -genkeypair`.
2. Update the four secrets with `gh secret set NAME < file` (never pass a value
   as a command-line argument).
3. Update `EXPECTED_CERT_SHA256` in `release.yml` and this file. A new key
   breaks in-place updates for existing installs.
