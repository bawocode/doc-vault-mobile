# DocVault — mobile app

The Android and iOS app for DocVault, a private, searchable document library:
- Upload PDFs and Word files.
- Each one becomes a card with a summary and key points.
- Find documents by keyword or meaning.
- Ask questions and get answers with citations that open the exact page and passage.

The API, workers, infrastructure and all project documentation (requirements, architecture, ADRs, plan, build status) live in **[doc-vault-backend](https://github.com/bawocode/doc-vault-backend)**.

**Status:** Stage 2 (library sync, resumable uploads, card states, delete) verified on the Android emulator. iOS compiles; it runs only in CI (Apple-silicon runners). See [BUILD_STATUS](https://github.com/bawocode/doc-vault-backend/blob/main/docs/BUILD_STATUS.md).

## Stack

Kotlin 2.4 Multiplatform · Compose Multiplatform 1.12 (shared UI, ADR-0001) · Ktor 3 · Koin 4 · SQLDelight 2 on bundled SQLite with FTS5 (ADR-0011) · Roborazzi + Robolectric screenshot tests.

| Path | What |
|---|---|
| `shared/` | All app code: UI (`ui/`), data (`data/`: API clients, sync, uploads, local DB), platform code in `androidMain` / `iosMain` |
| `androidApp/` | Android entry point (Application, Activity, manifest) |
| `iosApp/` | Xcode project hosting the shared Compose UI |
| `contracts/` | API contracts vendored from the backend, used by the contract test ([contracts/README.md](contracts/README.md)) |

## Prerequisites

- Android Studio (SDK; its bundled JDK 21 runs Gradle).
- For iOS: Xcode 26+ on an Apple-silicon Mac.
- A running backend for anything beyond tests. See the backend README: `make up`, migrations, API, Node worker, Python worker.

## Run

**Android** (emulator). The debug build talks to `http://10.0.2.2:3000`. In the backend's `.env`, set `S3_PUBLIC_ENDPOINT=http://10.0.2.2:58333` so upload URLs are reachable from the emulator. Gradle needs the SDK location: Android Studio writes `local.properties`, or export `ANDROID_HOME=~/Library/Android/sdk`.
```bash
./gradlew :androidApp:installDebug
```

**iOS:** open `iosApp/iosApp.xcodeproj` in Xcode. The debug build talks to `http://localhost:3000`.

Sign-in codes arrive in the backend's Mailpit at <http://localhost:58025>.

## Tests

| What | Command |
|---|---|
| Shared tests (JVM host: unit, contract, Robolectric) | `./gradlew :shared:testAndroidHostTest` |
| Screenshots | `./gradlew :shared:verifyRoborazziAndroidHostTest` (re-record: `recordRoborazziAndroidHostTest`) |
| Instrumented (emulator running) | `./gradlew :androidApp:connectedDebugAndroidTest` |
| iOS compile | `./gradlew :shared:compileKotlinIosArm64` |
| Update API contracts | `scripts/sync-contracts.sh ../doc-vault-backend`, then the shared tests |

CI: `android.yml` runs on every push and PR. `ios.yml` (macOS) runs on main, on manual dispatch, and on PRs labelled `ios`.

## Troubleshooting

- **Gradle or Java can't download anything (connect timeout) while `curl` works.** The network is probably IPv6-only with NAT64, and Java prefers IPv4. Run Gradle with:
  ```bash
  export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv6Addresses=true"
  ```
- **`Cannot query the value of this provider` on `compileDebugJavaWithJavac`.** The local SDK's `platforms/android-36` may be damaged; reinstall it with the SDK Manager. The project compiles against API 37.
- **iOS simulator on an Intel Mac.** Compose Multiplatform ≥ 1.11 publishes no x86_64 simulator artifacts. The app builds for arm64 but runs only on Apple-silicon simulators or devices.
