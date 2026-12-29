# Repository Guidelines

Chronova Android is a Kotlin Android app for developer productivity analytics. It connects to a Chronova server (REST API, default `https://chronova.dev/`) to display coding statistics — language usage, project time, editor activity, file activity, and real-time heartbeats — across multiple time ranges (Today, 7 Days, 30 Days).

## Architecture & Data Flow

Custom MVVM + Repository pattern. No DI framework, no AAC ViewModel — Fragments hold state directly.

```
┌─────────────────────────────────────┐
│           UI Layer                  │
│  Activities, Fragments, Adapters    │
│  (ViewBinding, lifecycleScope)      │
└──────────────┬──────────────────────┘
               │ lifecycleScope.launch { repository.xxx() }
┌──────────────▼──────────────────────┐
│       Repository Layer              │
│   ChronovaRepository (SSOT)         │
│   - SharedPreferences (auth, URL)   │
│   - API calls via Retrofit          │
│   - Response → UI model transform   │
│   - Returns Result<T>               │
└──────────────┬──────────────────────┘
               │ suspend fun
┌──────────────▼──────────────────────┐
│           Data Layer                 │
│  ApiClient (Retrofit singleton)     │
│  ChronovaApiService (interface)      │
│  ApiModels (DTOs with @Gson)        │
└─────────────────────────────────────┘
```

**Entry flow**: `MainActivity` (launcher) checks auth → if not authenticated, navigates to `LoginActivity` → user enters server URL + API key or email/password → token saved to SharedPreferences → returns to `MainActivity` → `BottomNavigationView` hosts dashboard fragments.

**Fragment hierarchy**:
- `MainPagerFragment` (ViewPager2 + TabLayout) → `MainStatsFragment` (dashboard cards)
- `*PagerFragment` (e.g., `LanguagesPagerFragment`) → `*StatsFragment` (time-range-specific stats)
- Simple list fragments: `FilesFragment` (RecyclerView)

**Card system**: `CardsAdapter` renders heterogeneous dashboard cards via `CardsList` (defines card types: `TYPE_GLOBAL_SUMMARY`, `TYPE_PIE_CHART`, `TYPE_LINE_CHART`) and ViewHolders (`GlobalSummaryViewHolder`, `PieChartViewHolder`, `LineChartViewHolder`) using MPAndroidChart.

## Key Directories

| Directory | Purpose |
|-----------|---------|
| `app/src/main/java/com/chronova/app/data/` | API client, service interface, DTOs, repository |
| `app/src/main/java/com/chronova/app/ui/` | Fragments, adapters (dashboard, languages, projects, editors, files) |
| `app/src/main/java/com/chronova/app/ui/main/` | Main pager + stats fragments |
| `app/src/main/java/com/chronova/app/ui/main/cards/` | Dashboard card system (adapter, card list, viewholders) |
| `app/src/main/res/layout/` | 19 XML layouts (activities, fragments, item views) |
| `app/src/main/res/drawable/` | Icons and drawables |
| `.github/workflows/` | CI/CD (build, release, OMP agent, auto-manage) |
| `.claude/` | Claude Code project commands used by CI automation |
| `docs/` | Build guides and troubleshooting |

## Development Commands

```bash
# Build
./gradlew assembleDebug          # Debug APK → app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease        # Release APK (signed only if signing env vars are set, see docs/SIGNING.md)
./gradlew testDebugUnitTest      # Unit tests
./gradlew clean                  # Clean build outputs

# Scripts
./build.sh                       # Build + copy APK to ../public/downloads/
./build.sh release               # Release build variant
./docker-build.sh                # Docker build → build-output/apk/debug/

# Install
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Code Conventions & Common Patterns

### ViewBinding (Mandatory)

Never use `findViewById`. Always clear `_binding` in `onDestroyView()`:

```kotlin
class MyFragment : Fragment(R.layout.fragment_my) {
    private var _binding: FragmentMyBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater, container, savedInstanceState): View {
        _binding = FragmentMyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null  // CRITICAL: prevents memory leaks
    }
}
```

### Repository Access (No DI)

```kotlin
private val repository = ChronovaRepository(requireContext())
```

### Async with Result\<T\>

All repository methods return `Result<T>`. Use `lifecycleScope` for coroutines:

```kotlin
lifecycleScope.launch {
    repository.getStatsForRange(timeRange)
        .onSuccess { data -> /* update UI */ }
        .onFailure { error -> Toast.makeText(context, error.message, Toast.LENGTH_SHORT).show() }
}
```

### Fragment Factory Pattern

```kotlin
companion object {
    fun newInstance(timeRange: String) = MyFragment().apply {
        arguments = Bundle().apply { putString("timeRange", timeRange) }
    }
}
```

### ViewPager2 + TabLayout

```kotlin
val adapter = object : FragmentStateAdapter(this) {
    override fun createFragment(position: Int) = when(position) {
        0 -> StatsFragment.newInstance("Today")
        1 -> StatsFragment.newInstance("Last 7 Days")
        2 -> StatsFragment.newInstance("Last 30 Days")
        else -> throw IllegalArgumentException()
    }
    override fun getItemCount() = 3
}
binding.viewPager.adapter = adapter
TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, pos ->
    tab.text = when(pos) { 0 -> "Today"; 1 -> "7 Days"; else -> "30 Days" }
}.attach()
```

### Adding an API Endpoint

```kotlin
// In ChronovaApiService.kt
@GET("api/new-endpoint")
suspend fun newEndpoint(@Header("Authorization") apiKey: String): NewResponse

// In ChronovaRepository.kt
suspend fun getNewData(): Result<NewData> = try {
    val response = apiService.newEndpoint(apiKey)
    Result.success(transformResponse(response))
} catch (e: Exception) {
    Result.failure(e)
}
```

### Naming Conventions

- **Packages**: `com.chronova.app.data` (data layer), `com.chronova.app.ui` (UI), `com.chronova.app.ui.main.cards` (nested)
- **Classes**: PascalCase — `LanguagesPagerFragment`, `LanguageAdapter`, `PieChartViewHolder`
- **Layouts**: snake_case — `fragment_languages_pager.xml`, `item_language.xml`
- **SharedPreferences keys**: snake_case — `api_key`, `server_url`

### Critical Rules

1. Always use ViewBinding — never `findViewById`
2. Always use `lifecycleScope` for coroutines in Fragments/Activities
3. Always return `Result<T>` from Repository methods
4. Always clear `_binding` in `onDestroyView()`
5. Guard UI updates with `isAdded && _binding != null`
6. Cancel jobs in `onDestroyView()` (e.g., `loadDataJob?.cancel()`)

## Important Files

| File | Role |
|------|------|
| `app/src/main/java/com/chronova/app/LoginActivity.kt` | Auth entry — email/password or API key login |
| `app/src/main/java/com/chronova/app/MainActivity.kt` | Hosts BottomNavigationView, checks auth + PRO status |
| `app/src/main/java/com/chronova/app/data/ApiClient.kt` | Retrofit singleton with OkHttp logging; `serviceFor(baseUrl)` returns the service for exactly that server. Only `ChronovaRepository` calls it, with the saved `server_url`, for every request — never keep the service in a field |
| `app/src/main/java/com/chronova/app/data/ChronovaRepository.kt` | SSOT — SharedPreferences, API calls, data transformation, `Result<T>` |
| `app/src/main/java/com/chronova/app/data/ChronovaApiService.kt` | Retrofit interface — `login`, `getStats`, `getHeartbeats`, `getProjects` |
| `app/src/main/java/com/chronova/app/data/ApiModels.kt` | DTOs with Gson serialization annotations |
| `app/src/main/java/com/chronova/app/ui/main/cards/CardsAdapter.kt` | Heterogeneous RecyclerView adapter for dashboard cards |
| `app/src/main/java/com/chronova/app/ui/main/cards/CardsList.kt` | Card type definitions and payload model |
| `app/src/main/AndroidManifest.xml` | Permissions: `INTERNET`, `ACCESS_NETWORK_STATE`; `usesCleartextTraffic=true` |
| `app/build.gradle` | Dependencies, build types, signing config, ViewBinding enabled |
| `app/proguard-rules.pro` | ProGuard rules for Retrofit/Gson (note: `minifyEnabled=false` in release, so rules are inactive) |

## Runtime/Tooling Preferences

| Requirement | Value |
|-------------|-------|
| **Language** | Kotlin 2.1.20 |
| **JDK** | 17 (source + target compatibility) |
| **Gradle** | 9.2.1 (wrapper) — note: README says 8.13.2, that's the AGP version |
| **AGP** | 8.13.2 |
| **Min SDK** | 24 (Android 7.0) |
| **Target/Compile SDK** | 36 (Android 16) |
| **ViewBinding** | Enabled |
| **Build cache** | Disabled (`org.gradle.caching=false`, `settings.gradle` local cache off) — ensures fresh builds |
| **Repository mode** | `FAIL_ON_PROJECT_REPOS` — all deps declared in `settings.gradle` |
| **JitPack** | Required for MPAndroidChart (`maven { url 'https://jitpack.io' }`) |
| **Signing** | Key kept outside git; signing config from env vars / git-ignored `keystore.properties`; signed builds via `release.yml` (`workflow_dispatch`, environment `release`) — see `docs/SIGNING.md` |
| **Android Studio** | Ladybug (2024.2.1) or newer |

### Key Dependencies

| Category | Library | Version |
|----------|---------|---------|
| Networking | Retrofit + Gson converter | 3.0.0 |
| HTTP logging | OkHttp logging-interceptor | 5.3.2 |
| Charts | MPAndroidChart (JitPack) | 4.0.1 |
| Navigation | AndroidX Navigation KTX | 2.9.6 |
| Lifecycle | ViewModel + LiveData KTX | 2.10.0 / 2.9.4 |
| UI | Material Design | 1.13.0 |
| Lists | RecyclerView | 1.4.0 |
| Paging | ViewPager2 | 1.1.0 |
| Storage | Preference KTX | 1.2.1 |

## Testing & QA

Few tests exist, all JVM unit tests in `app/src/test/` (Android stubs return defaults, `unitTests.returnDefaultValues`); `app/src/androidTest/` is empty.

| Framework | Scope | Dependency |
|-----------|-------|------------|
| JUnit 4.13.2 | Unit tests (`src/test/`) | `testImplementation 'junit:junit:4.13.2'` |
| AndroidX Test JUnit 1.3.0 | Instrumented tests (`src/androidTest/`) | `androidTestImplementation 'androidx.test.ext:junit:1.3.0'` |
| Espresso 3.7.0 | UI tests | `androidTestImplementation 'androidx.test.espresso:espresso-core:3.7.0'` |

**Test runner**: `androidx.test.runner.AndroidJUnitRunner` (configured in `app/build.gradle`).

**No static analysis configured**: No ktlint, detekt, or custom lint.xml. Default Android lint applies. ProGuard rules exist but `minifyEnabled=false` means they're inactive.

## CI/CD

GitHub Actions workflows in `.github/workflows/`:

| Workflow | Trigger | Purpose |
|----------|---------|---------|
| `build.yml` | PRs to `main`, manual (`workflow_dispatch`) | JDK 17 + Android SDK setup, `testDebugUnitTest`, `assembleDebug`, `assembleRelease` (unsigned, no secrets), uploads APK artifacts (7-day debug, 30-day release retention) |
| `release.yml` | Manual (`workflow_dispatch`) only, environment `release` | Decodes `ANDROID_KEYSTORE_BASE64` into `$RUNNER_TEMP`, builds signed `assembleRelease` + `bundleRelease`, verifies the APK signature, uploads APK/AAB artifacts, deletes the keystore (`if: always()`). See `docs/SIGNING.md` |
| `claude-ci.yml` | Issues opened, PR opened/ready_for_review, manual dispatch | Claude triages issues, labels PRs (type + priority). Uses model `claude-sonnet-5` |
| `claude-fix-issue.yml` | `accepted` label set by a repository owner, manual dispatch by an owner | Checks that approval, then Claude fixes the approved issue on a branch and opens a PR |
| `claude-code-review.yml` | PR opened/synchronize/ready_for_review/review_requested, review comments, manual dispatch | Claude reviews PRs: dependency reviews for renovate/dependabot PRs, full code review with thread resolution otherwise. Skips re-review for agent-authored commits. Uses model `claude-sonnet-5` |
| `claude.yml` | Issue/PR comments containing `/claude` or `@claude` | Claude execution on-demand via comments. Resolves `.claude/commands/*.md` as slash commands |
| `auto-manage.yml` | Issues opened/reopened, PRs opened | Tags issues `needs-triage`, auto-assigns to `niklasschaeffer` |

**Claude Code**: Run via `anthropics/claude-code-action@v1` in CI, authenticated with the `CLAUDE_CODE_OAUTH_TOKEN` org secret. Commands in `.claude/commands/` (e.g., `triage-issue.md`, `review-pr.md`, `label-pr.md`, `dependency-review.md`, `fix-issue.md`), invoked as slash commands with the issue or PR number as `$ARGUMENTS`.

**Release Drafter** (`.github/release-drafter.yml`): Categorizes PRs by label — Features, Bug Fixes, Maintenance, Dependencies.

## Notes

- **Server URL**: Default `https://chronova.dev/`, configurable via SharedPreferences key `server_url`. `usesCleartextTraffic=true` allows HTTP for custom servers.
- **PRO status**: `MainPagerFragment` dynamically adjusts tab count based on PRO subscription (more tabs for PRO users).
- **WakaTime compatibility**: API models reference WakaTime-style responses; the Chronova server API mirrors WakaTime's structure.
- **Release signing**: no keystore or password lives in the repo. `app/build.gradle` reads `ANDROID_KEYSTORE_FILE`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` from the environment (or a git-ignored `keystore.properties`); without them release builds are unsigned. Signed releases come from the manual `release.yml` workflow. The old in-repo key (`chronova-release-key.keystore`) is burned — never reuse it. See `docs/SIGNING.md`.

## Structural code search (ast-grep)

Use `ast-grep` — not `grep`/`rg` — for anything **structural**: finding call
sites, function/class/composable shapes, or code matching a pattern rather than
a string. Use it for **every multi-file rewrite**. Text search also hits
comments, strings and unrelated identifiers; ast-grep matches AST nodes.

Fall back to `rg` only for literal text and non-code files (Markdown, Gradle
properties, XML resources — ast-grep does not parse those).

```bash
# Search — single-node patterns. Always single-quote: "$A" is shell-expanded.
ast-grep run -p 'Log.d($TAG, $MSG)' -l kotlin app/src/
ast-grep run -p 'runBlocking { $$$B }' -l kotlin --json app/src/ | jq -r '.[].file'

# Search — relational / composite queries
ast-grep scan --inline-rules 'id: suspend-io
language: Kotlin
rule:
  kind: function_declaration
  has:
    pattern: withContext($D) { $$$B }
    stopBy: end' app/src/

# Rewrite — prints a diff by default; -i reviews each edit, -U applies all
ast-grep run -p 'Log.d($TAG, $MSG)' -r 'Timber.d($MSG)' -l kotlin -i app/src/
```

Non-obvious rules, in the order they bite:

- Invoke it as `ast-grep`, never the `sg` alias — `sg` collides with
  shadow-utils' setgid tool on Linux.
- **Single-quote patterns.** `"$A && $A()"` reaches ast-grep as `" && ()"`
  after shell expansion.
- In relational rules (`has`, `inside`, `precedes`, `follows`) set
  `stopBy: end`, or the search stops at the first non-matching node.
- **Write inline rules in block YAML, not flow maps.** `has: { pattern: withContext($D) { $$$B }, stopBy: end }`
  fails to parse — the pattern's `}` closes the flow mapping. Indented keys
  always work.
- **Zero matches ≠ code absent.** Patterns match whole AST nodes, so
  `-p 'd($TAG, $MSG)'` does _not_ match `Log.d("TAG", "msg")`. Before
  concluding something isn't there, inspect the parse: `--debug-query=pattern`
  shows how ast-grep read your pattern, `--debug-query=ast` shows named nodes.
- `--inline-rules` works in any directory; bare `ast-grep scan` (project rule
  dirs) requires an `sgconfig.yml` at the repo root.
- Not on `PATH` — CI runners included: `bun add -g @ast-grep/cli`.

Full reference: <https://ast-grep.github.io/llms-full.txt>

When a query needs a real YAML rule rather than a one-line pattern, invoke the
`ast-grep:ast-grep` skill (rule syntax, relational/composite rules, debugging
checklist); `ast-grep:outline` gives a file's structure. Both ship with the
`ast-grep` plugin; when it isn't installed (CI runners), fall back to the
reference linked above rather than reconstructing rule syntax from memory.

## Claude Code CI automation

The `.github/workflows/claude-*.yml` workflows run Claude Code through
`anthropics/claude-code-action@v1` and invoke the project commands in
`.claude/commands/` as slash commands, e.g. `/review-pr 42`. `$ARGUMENTS` is
expanded by Claude Code itself.

Tool permissions for those runs are declared centrally per job via
`claude_args: --allowedTools ...` in the workflow — deliberately not in command
frontmatter, so there is one place to look.

Triage never starts a fix. `claude-fix-issue` starts when a repository owner
(admin or maintain rights) sets the `accepted` label or starts it by hand; its
`approval` job checks that account through the API and saves the issue text as
approved, and the fix works on that copy only. Triage has no shell and no
GitHub login: Claude returns a classification, and the job's steps apply it.

`gh label create` exits 422 when the label already exists. Always pass
`--force`: it upserts the label, updating colour and description in place,
and unlike `|| true` it still surfaces a real failure such as a bad token,
a rate limit, or the wrong repository.
