# HanziSRS — Engineering Handover Report

**Repository:** `C:\Users\user\StudioProjects\hanzisrs-android\hanzisrs-android` (single `app` module)  
**Branch:** `main` (only branch; `origin/main` exists)  
**HEAD:** `d2a112a9b8b260c4e1eea0e6691966364216c547` — `chore(release): versionCode 2, versionName 1.1 for the reveal-card fix`  
**Working tree:** clean (`git status --porcelain -uall` empty, nothing staged)  
**Report file:** `HANZISRS_ENGINEERING_HANDOVER_REPORT.md` (the only file created by this audit; read-only otherwise)  
**Audited build of record:** `app/release/app-release.apk` — SHA-256 `115E829777F24AD8D6CD388076A37779EBDA2B392C04F456F340FF0D446D03BC`, signer cert SHA-256 `9d4f66578fcb5acbeb801b26abc6526800f7107b06e7f707e65009aa9c890d7c` (`CN=makrem chemingui`, matches `hanzisrs-upload-2026.jks` / `hanzisrs_2026_key`; NOT `my-upload-key.jks`), versionCode 2 / versionName "1.1", applicationId `com.hanzisrs.app`. DEX provenance vs. the previously distributed APK is **UNPROVEN** — the previous APK could not be located anywhere on this machine, so no old-vs-new DEX comparison was possible (see §8, §11).

Every important finding below is labeled **VERIFIED** (executed or read from source with file:line), **INFERRED** (reasoned from evidence), or **UNKNOWN** (deliberately not guessed). Test totals are from freshly written JUnit XML, never from cache claims. No Roborazzi record task ran; `app/src/test/screenshots/greeting.png` is byte-identical (`08B77A026D9F6BC52B9404021E164EAF16D033701DDC0CDB1CAABE6F5E7ED01B`). No passwords or secret values are printed anywhere in this report.

---

## 1. Identity & structure

| Item | Value |
|---|---|
| `applicationId` | `com.hanzisrs.app` (final; retired `com.aistudio.hanzisrs.learn` is not used — see AGENTS.md stale-claims table) |
| `namespace` (R class) | `com.example` — deliberately differs from `applicationId` |
| `versionCode` / `versionName` | `2` / `1.1` (committed at `d2a112a`) |
| `minSdk` / `targetSdk` / `compileSdk` | 24 / 36 / 36 |
| Instrumentation runner | `androidx.test.runner.AndroidJUnitRunner` |
| Source sets | `app/src/main` (+ `app/src/test` 50 JVM test files, + `app/src/androidTest` 1 instrumented test: `ExampleInstrumentedTest.kt`) |
| Build output | **Redirected outside the repo** to `%USERPROFILE%\HanziSRS-build\` (override `HZB_BUILD_DIR`) because the repo lives in OneDrive and the sync client breaks dexing. Artifacts are **not** in `app/build`. |
| `androidTest` | One file only: `ExampleInstrumentedTest.kt` |
| Backend | `backend/` — standalone Node.js proxy (`server.mjs`, dependency-free `node:http`), tests `server.test.mjs` + `e2e.test.mjs` run via `node --test` (root `package.json` `"test": "node --test backend/server.test.mjs backend/e2e.test.mjs"`) |
| Tools dir | `tools/robo-script.json`, `tools/import_dictionary.py`, `tools/generate_ui_sounds.py` |
| Dictionary asset | `app/src/main/assets/dictionary/pilot.json` — **557 entries** (verified by counting `"h"` keys in the file): CC-CEDICT + HSK 3.0, version 2026-10-19, license CC BY-SA 4.0 + MIT (HSK 3.0). Note: `docs/DICTIONARY_DATA.md` describes "6 common HSK 1 words verified" — that is the **verified subset**; the file itself ships 557 entries (507 HSK 1 + 50 HSK 2 per prior engineering record). Attribution files present: `assets/dictionary/ATTRIBUTION.txt`, `assets/strokes/ATTRIBUTION.txt`, `assets/strokes/ARPHICPL.TXT`. |
| Stroke asset | `app/src/main/assets/strokes/*.json` (hanzi-writer-data, Arphic Public License); extension procedure documented in `docs/STROKE_DATA.md` (no downloader in the app — offline by design). |
| String resources | 20 entries in `values/strings.xml`; UI otherwise uses hardcoded English literals — no i18n path exists; extraction would be the first step toward localization. |
| Themes | `values/themes.xml` (`Theme.MyApplication` = `android:Theme.DeviceDefault.NoActionBar`); actual theming is Compose Material 3 via `MyApplicationTheme` + `Mono.kt` (AppColors light/dark) + `Type.kt` + `Dimens.kt`. No `values-night` resources. |
| Manifest permissions | `INTERNET`, `POST_NOTIFICATIONS`, `RECORD_AUDIO` (documented as foreground-only — no background listening, no foreground-service microphone type); `<queries>` for TTS service discovery; `allowBackup="true"` with `dataExtractionRules` + `fullBackupContent` (known open product decision); `singleTop` MainActivity. |

---

## 2. Tech stack (actual versions)

Read from `gradle/libs.versions.toml`, `build.gradle.kts` (root + app), and `gradlew --version` (Gradle 9.3.1, Kotlin 2.2.21 daemon JVM, JetBrains JDK 25.0.4, Windows 11):

| Layer | Version | Source |
|---|---|---|
| Gradle | 9.3.1 | `gradlew --version` |
| Gradle daemon JVM | 25.0.4 (JetBrains) | `gradlew --version` |
| AGP | 9.1.1 | `libs.versions.toml` `agp` |
| Kotlin | 2.2.10 (catalog) / 2.2.21 (daemon JVM reported) | `libs.versions.toml` / `gradlew --version` |
| Compose BOM | 2024.09.00 | `libs.versions.toml` |
| Room | 2.7.0 (runtime, ktx, compiler via KSP 2.3.5; `exportSchema = true`; no Room Gradle plugin applied — schema dir wired by hand) | `libs.versions.toml` |
| Navigation Compose | 2.8.9 | `libs.versions.toml` |
| Roborazzi | 1.59.0 (plugin + compose + junit-rule) | `libs.versions.toml` |
| Robolectric | 4.16.1 | `libs.versions.toml` |
| OkHttp | 4.10.0 | `libs.versions.toml` (used by `GeminiAiService`; hand-built request, `org.json` parse — no Retrofit/Moshi at runtime) |
| Firebase BOM | `35.2.0` hardcoded in `app/build.gradle.kts`; catalog pins `34.17.0` (alias unused) — resolves to **zero artifacts**; no `firebase-*` module requested, no Firebase API called, no Firebase component in manifest. Analytics is **not** active. App Distribution is a Play Console upload service needing no SDK. | app `build.gradle.kts` line 219; catalog line 39; AGENTS.md architectural truths |
| `google-services` plugin | 4.6.0 `apply false` on root; applied **conditionally** only when `app/google-services.json` exists (gitignored). A fresh clone builds without it. | root `build.gradle.kts` line 7; app `build.gradle.kts` lines 22-25 |
| Unused/removed dependencies | Fifteen removed per `docs/REFACTOR_AUDIT.md` §2.10: `firebase-ai`, `firebase-appcheck-recaptcha`, `firebase-auth`, `firebase-firestore` (catalog-only), `retrofit`, `moshi`, `okhttp logging-interceptor`, espresso core, compose tooling preview, etc. Thirteen commented-out speculative coordinates and their "keep for easy re-add" note were removed. | REFACTOR_AUDIT.md §2.10, app `build.gradle.kts` dependency comment block |

**Dependency-minimal posture:** every declared coordinate in `app/build.gradle.kts` is grep-verified as imported in `app/src`; `firebase-bom` is the single exception — a platform constraint resolving to zero artifacts, kept deliberately (documented in the file). `isMinifyEnabled = false`, `isCrunchPngs = false`, `isShrinkResources` unset — release ships unshrunk; enabling R8 cannot be verified here (no keystore, cannot test result) and is deliberately deferred.

---

## 3. Architecture

**Single activity, Navigation Compose.** `MainActivity` hosts one `NavHost` with 9 destinations: `Home` (dashboard), `Learn` (library, route `library`), `Progress`, `Profile` (settings), `AddWord`, `Deck` (graded swipe review), `Welcome` (front door, session-less learners only), `Auth` (sign-in/sign-up, optional `mode` arg), `RandomReview` (practice, deliberately **not** in the bottom bar — reached from Home, same as Deck). The bottom bar shows Home / Learn / Random Review / Progress / Profile.

**Layering:** Compose UI → `MainViewModel` (AndroidViewModel, ~1,200+ lines — the largest untested surface, **no constructor seam**: repositories are `private val` built inline from `AppDatabase.getDatabase(application)`) → five repositories (`UserRepository`, `WordRepository`, `SrsRepository`, `StudySessionRepository`, `DashboardRepository`) + `GamificationRepository` → Room (single database, single writer) → the dependency-free Node proxy for Gemini (`backend/server.mjs`, key in backend env only).

**State flows in MainViewModel:** `currentUser`, `sessionRestored`, `dueCount`, `userWords`/`wordsLoaded`/`dueWords`, `dashboardState` (Loading/Ready/Failed sealed — no nullable-plus-boolean anti-pattern), `progressState`, `aiState` (Idle/Loading/ReadyForReview/Error), `reviewDeckState`/`reviewDeck`/`reviewSessionWordIds` (four hand-managed `MutableStateFlow`s — acknowledged in code as a seam candidate), `authError`/`authLoading`, `sessionSummary`, `sessionAwards`, `nothingLeftToReview`, `reviewError`, `wordSaveError`/`isSavingWord`.

**Data flow rules (enforced in code):**
- Room flows are observed as **one combined flow** per screen (dashboard combines cards + difficult list) so the screen never draws two truths at once.
- `now` and `ZoneId` are **injected** into `SrsRepository` and `DashboardRepository` (not `System.currentTimeMillis()`) so "today" boundaries are testable — `StudyDay.kt` (`epochDayOf`, `startOfEpochDayMillis`, `endOfEpochDayMillis`) extracted after a UTC-vs-local-timezone bug (§2.1 of REFACTOR_AUDIT).
- `SrsAlgorithm.calculateNextReview` takes `now` as a required parameter (wall-clock read removed after `SrsCardStateContractTest` passed at 23:59 and failed at 00:01).
- Deck `wordIds` list is **frozen at session start**; `srs_state.dueDateMillis` is never re-read mid-sitting (avoids the deck reordering under the finger).
- Ratings are **one atomic write** (`srs_state` + `review_log` + daily stats + streak in one transaction); a failed write releases the claim and leaves the index unchanged.

**Random Review invariant (binding contract: `docs/RANDOM_REVIEW_DESIGN.md`):** practice only — it never writes `srs_state`/`review_log`, never calls `submitRating`/`processRating`/any scheduler, and SpeechRecognizer is speech-to-text + text matching with **no score/percentage/fake fluency** (honest copy: "Recognition confirms the words, not your tones").

**AI path:** app has **no** Gemini key. `GeminiAiService` POSTs `{query}` to `backend/server.mjs` (`/v1/word`), which holds `GEMINI_API_KEY` in its own environment and forwards to Gemini. Response passed through verbatim; client parses and **refuses to invent** missing radical/stroke (absent = absent; `null` is an honest answer). `BuildConfig.AI_BACKEND_URL` is a URL, not a secret; `BuildConfigSecretsTest` fails on any `AIza`-shaped BuildConfig field. Offline dictionary (`OfflineDictionary`, `pilot.json`) answers first; `null` on a miss.

**Speech:** `SpeechRecognizer` = STT only, `RecognizerFailure` enum distinguishes permission/language/network/busy/no-speech; no tone score, no percentage, no invented percentage in any UI copy.

---

## 4. Database (Room 2.7.0, schema version 3)

`AppDatabase` (`hanzi_srs_database`), 20 entities in two **never-mixed tiers**:

**Content tier** (shared by every learner, no `userId`): `learning_levels`, `characters`, `pinyin_syllables`, `vocabulary`, `example_sentences`, `learning_items`, `achievements`.  
**Learner tier** (reachable only via `users`, every table carries `userId`): `users`, `user_profiles`, `user_preferences` (themeMode, ttsSpeed, dailyNewWordLimit, dailyReviewLimit, **remindersEnabled**, **reminderHour** — columns exist and are validated `0..23`, but **no code path reads them**; no WorkManager/AlarmManager/JobScheduler anywhere), `user_vocabulary`, `srs_state`, `review_log`, `learning_sessions`, `session_cards`, `daily_stats`, `streaks`, `user_achievements`, `character_strokes`.

20 DAOs. Foreign keys **enabled explicitly** (`foreignKey` constraints with `ON DELETE CASCADE/RESTRICT`); `user_vocabulary` composite key `(userId, id, vocabularyId)`.

**Migrations:** `MIGRATION_1_2` (v1→2: splits wide per-user `words`/`srs_reviews` into content + learner tiers; temp table `legacy_word_map`; backfills user columns; learners' schedules carried over stamped `schedulerVersion = LEGACY`; unscheduled words become genuine `NEW`), `MIGRATION_2_3` (v2→3: `character_strokes` table `(characterId, position, nameCn, namePinyin)` PK; `characters.structure` column). DDL copied verbatim from exported Room `createSql`; Room validates migrated DB against entities and refuses to open on any column/index/FK difference. **No destructive fallback** (`addCallback(SeedCallback())`, no `fallbackToDestructiveMigration`) — a missing migration crashes loudly on first launch rather than silently deleting a learner's collection. `MIGRATION_TEST_HELPER` replays exported schemas 1→2→3 (`DatabaseMigrationTest`).

**Seed:** `SeedCallback.onCreate` launches reference-catalogue seeding (levels + achievements) + `StarterContent` (6 curated HSK-1 words: 学, 好, 你, 朋, 茶, 明 — `CURATED`, `isVerified = true`, no schedule, first card is genuinely `NEW`); `awaitReferenceCatalogue()` polls `learning_levels` every 50 ms for 5 s (a `CompletableDeferred` was rejected: it fires only on first create, so every warm launch would time out).

**Known gap:** `LearnerDao.kt:23` — `WHERE userId = ? AND status = 'ACTIVE' ORDER BY addedAt DESC` with **no index** on `(userId, status, addedAt)`; narrows by `userId` then temp-b-tree-sorts the learner's whole collection on a re-running Flow. Invisible at 50 words, degrades forever. Fix = v4 migration + schema JSON.

**review_log** rows: `userId, vocabularyId, sessionId, reviewedAt, rating, previousIntervalDays, newIntervalDays, previousEaseFactor, newEaseFactor, previousState, newState, elapsedMillis, responseTimeMillis, schedulerVersion`. `sessionId IS NOT NULL` is load-bearing — a review outside a session cannot invent a session.

---

## 5. Feature inventory

| Feature | Status | Evidence |
|---|---|---|
| SRS scheduler (SM-2 per card, ease 1.3–2.5 clamped, lapse → repetitions 0, interval cap 5×365, mastered ≥21 days, AGAIN interval 0 + 10-min delay) | Implemented + verified | `SrsAlgorithm.kt` + `SrsAlgorithmLimits`; `SrsAlgorithmTest`, `SrsAlgorithmLimitsTest`, `SrsEaseRoundingTest` (caught 2.29 truncation bug — now `Math.round`) |
| Review deck state machine (freeze at start, reveal-before-rate, one write in flight, AGAIN re-queued at end face-down via `relearnIds`, skipMissing, session summary integrity) | Implemented + verified | `ReviewDeckState.kt` + `ReviewDeckStateTest`; functional audit §2.10–2.12 |
| Random Review practice (Learned pool preferred, AllEnrolled fallback, no immediate repeat unless alone, **never** touches scheduler) | Implemented + verified | `RandomSelection.kt` + `RandomSelectionTest`, `RandomReviewWordCardTest`; design contract `docs/RANDOM_REVIEW_DESIGN.md` |
| Wheel (SelectionAnimation, arcade moment in card container) | Implemented (design doc D1.1 card container); pointer/19-frame issues noted in design doc §E.4 | Code + RANDOM_REVIEW_DESIGN.md |
| Dashboard aggregation (due before new, new within quota, difficult only when caught up; pure, testable) | Implemented + verified | `DashboardAggregator.kt` + `DashboardAggregatorTest`; pure function of `nowEpochDay` |
| Progress engine (XP by rating: 1/3/5/7; quadratic level curve base 50, MAX_LEVEL 10,000; never decreases) | Implemented + verified | `ProgressEngine.kt` + `ProgressEngineTest` |
| Gamification / badges (metric-keyed, unmapped metric reported not guessed) | Implemented + verified | `GamificationRepository.kt` + `GamificationRepositoryTest` |
| Auth (PBKDF2 210k iterations off Main thread; symmetric error message; rate-limited failures 30s→15min cap keyed to last identifier tried; guest = `ANONYMOUS` authType; session token in app-private SharedPreferences, SHA-256 digest in `users.token`; `autoLogin` real, clears when token no longer resolves) | Implemented + verified | `UserRepository`, `SessionStore`, `PasswordHasher`, `UserSessionTest` (10, simulates process death with second repo over same DB) |
| Daily workload limits (dailyNewWordLimit/dailyReviewLimit, 0..200, enforced in dashboard recommendation; settings steppers) | Implemented + verified | `UserPreferenceDao.updateForUser`, `DashboardAggregator.Workload`, `NewWordsIntroducedTest` (4) |
| Notifications (channel `hanzi_daily_srs_reminders`, due-count notification on tap → Deck via `singleTop` MainActivity) | **Partial** — channel + notification built, but **no scheduler consumes `remindersEnabled`/`reminderHour`** | `NotificationHelper.kt`; `user_preferences` columns validated/migrated/unread (known open item, documented in AGENTS.md §3.1) |
| AI word generation (proxy; honest BackendNotConfigured/Network/Api/MalformedResponse; no invention of radical/stroke; meaning+pinyin required; offline dictionary first; null on miss) | Implemented + verified | `GeminiAiService.kt` + `AiGenerationFlowTest`; backend README threat model |
| Offline dictionary (CC-CEDICT + HSK 3.0, pilot.json 557 entries; lookup by hanzi / tone-marked / numbered / untoned pinyin; never throws) | Implemented + verified | `OfflineDictionary.kt` + `OfflineDictionaryTest`, `DictionaryIntegrationTest` |
| Stroke data (hanzi-writer-data, Arphic PL; StrokeNameParser; StrokeOrderCanvas is explicitly unscored practice) | Implemented + verified | `StrokeGeometry.kt`, `StrokeMatch.kt`; `SuppliedDataIntegrityTest` (stroke-count invariant over all dictionary keys — caught `愛` claiming 10 strokes but listing 9; fixed; 猫/喝 left as-is: correcting means inventing data) |
| Vocabulary add + validation (MAX 4 hanzi, CJK run, pinyin token validation, HSK 1..6, provenance/state closed vocabularies) | Implemented + verified | `Validator.kt` + `WordRepository` (`SaveWordResult` incl. `reusedExistingContent` for shared content) |
| Library / weak-word sitting (`WeakWordSelector` = lapses>0, worst-first, capped at `DIFFICULT_LIMIT=5`; `startWeakWordReviewSession` exists in MainViewModel) | Implemented | `WeakWordSelector.kt` + `WeakWordSelectorTest` |
| Speech recognition (STT + text match; `matchesTarget` uses full word, `normalizeForMatch` strips non-letters only — never truncates) | Implemented + verified | `SpeechRecognitionManager.kt` + `SpeechMatchTest`; RR1 diagnosis confirmed match target = full word |
| Speech output (TTS, `AndroidTtsPronunciationProvider`, failures captioned not swallowed) | Implemented | `audio/` package; FUNCTIONAL_AUDIT §1 verified |
| Notifications / reminders actually firing | **Broken by design** — no scheduler exists; columns unused | `docs/FIREBASE_TEST_LAB.md`, `docs/PRODUCT_AUDIT.md` §3, AGENTS.md §3.1 |
| Scheduler (WorkManager/AlarmManager/JobScheduler) | **Missing** | `remindersEnabled`/`reminderHour` columns are the entire remnant; AGENTS.md §3.1: "Never claim reminders work" |
| Curated content / course | **Missing** | app schedules only what the learner supplies; empty library honestly says so |
| Onboarding (what a rating button does) | **Missing** | "10 min" on AGAIN button was the only instruction — and described a schedule the app couldn't deliver (fixed by re-queue, but no teaching flow) |
| "Practice difficult words" sitting | Implemented in code (`WeakWordSelector` + `startWeakWordReviewSession`); documented as missing in PRODUCT_AUDIT (predates the code) | code evidence wins |

**Broken or degraded (verified):** rotation loses scroll position on the five scrolling screens (`rememberScrollState` not `rememberSaveable` — `OPEN`, left deliberately because restoring on a results screen would scroll the summary out of view); AI requests not cancelled on screen exit (blocking OkHttp on `Dispatchers.IO`); `ReviewDeckState.skipMissing` is dead code (tested, uncalled — a word deleted mid-sitting renders blank and still counts); `SwipeDeckReviewScreen.isFinished` derived from a hand-kept `_currentDeckIndex` instead of the existing `ReviewDeckState.isFinished`; `goToPreviousCard` reads `.value` twice without `updateAndGet`; `resetDeckSession()` called 3× per sitting, 2 redundantly; refused starter word only logged (`Log.w`, learner sees nothing). `daily_stats.sessionCount` never incremented.

---

## 6. UI/UX

**Compose Material 3**, single activity, edge-to-edge (`enableEdgeToEdge()`). Theme system: `Mono.kt` (AppColors light/dark), `Theme.kt` (lightScheme/darkScheme built from AppColors; status/navigation bar icon colours follow theme via SideEffect), `Type.kt` (M3 typography + HanziHero 88.sp/96.sp, HanziLarge 56, HanziMedium 36, HanziSmall 24, PinyinLarge 22, PinyinText 16, StatNumber tabular), `Dimens.kt` (touchTarget 48dp floor, screenH 20dp gutter). **20 string resources only** — no i18n path.

**Verified UX fixes (MOBILE_UX_AUDIT.md / FUNCTIONAL_AUDIT.md / REFACTOR_AUDIT.md):** AuthScreen scroll (scroll was on the Card, not the viewport — unreachable on small phones); `StrokeOrderCanvas` crash (`% 0` on empty stroke list) and invented stroke order (`横,竖,撇,捺` stand-in); AddWord HSK chip overflow (FlowRow wrap); keyboard covers actions on 3 screens (fixed with `imePadding` + `adjustResize` manifest floor); 29→17 touch targets under 48dp fixed (`TouchTargets.kt`: `minimumTouchTarget`, `IconTarget` with `Role.Button`, `SegmentedOption` with `Role.Tab`, `SwitchRow` whole-row toggle); TalkBack: previously `Box(Modifier.clickable)` announced as clickable *text*, now `IconTarget`/`selectable`/`Role`; pillar tabs were emoji → Material icons + text at 48dp; IME action keys (`ImeAction.Next`/`Done` + `focusManager.moveFocus`, library search dismisses); landscape deck sheds progress bar/rating label and drops Hanzi 56sp→36sp below 520dp (no separate landscape layout — deliberately); `TodayCard` overflow in 2-col (fixed with `weight(1f)`).

**Open UX:** autofill hints (`AutofillType.Username`/`Password`) — decision pending because the identifier field is polymorphic (email or phone by mode tab); rotation scroll position on list screens (`rememberScrollState` not `rememberSaveable` — left deliberately, restoring on results screens would scroll the summary out of view); contrast ratios for muted/subtle roles unverified by instrumented test (MonoContrastTest covers tokens only); swipe-vs-system-back gesture interaction unverified; 200% font scale — **not genuinely tested on this harness**: `composeDensity` reports 2.0 but a plain 20.sp glyph measures 53px→90px (1.70×, not 2×); `HanziHero` 231→234px (1.013×). A real device is required (§7).

**Screens (9 destinations + components):** `WelcomeScreen`, `AuthScreen`, `HomeScreen` (dashboard + due-count badge), `SwipeDeckReviewScreen` (graded deck, 56dp rating buttons, `weight(1f)`), `RandomReviewScreen` (`WordCard` — **hanzi Text is a sibling of its 120dp halo `Box`**, `Alignment.TopCenter` so the halo stays pixel-exact; RR1 fix), `AddWordScreen` (radical now threaded through — was discarded), `LibraryScreen`, `ProgressScreen`, `SettingsScreen` (daily workload steppers; settings explicitly states reminders not configured in this local-only version). Components: `VocabStrip`, `SelectionAnimation`, `WordCard`, `AnimatedMicButton`, `RippleRings`, `RecognisedBadge`, `AnswerLine`, `CardRule`, `MetaChip`. Every primary action has a test tag (documented in FIREBASE_TEST_LAB.md selectors).

---

## 7. Code quality

**TODO/FIXME/HACK scan:** **zero matches** in `app/src/main` and `app/src/test` (grep found none).

**Confirmed defects (fixed, audit-documented):** see REFACTOR_AUDIT.md §2 (16 findings) and FUNCTIONAL_AUDIT.md §2 (18 findings). Highlights: study-day bucketing UTC-vs-local-timezone (fixed via `StudyDay.kt` + injected `ZoneId`); `newWordsIntroduced` never incremented (always full allowance); login revealed account existence (symmetric error message now); read failure → empty library (`libraryError` StateFlow added); `finishSession` uncaught coroutine failure killed process; ease factor truncated toward zero (lost 0.01 per AGAIN — compounding); due-words rule written twice in two spellings (consolidated to `wordsForReview()`); fifteen unused dependencies removed (incl. all Firebase artifacts); 54 unused imports removed; duplicated SRS→colour mapping collapsed to exhaustive `srsStateColor` / `srsStateColorOrNull`; "1 words" notification fixed; `PinyinAnalyzer.analyze("")` invariant fixed.

**Potential risks (not yet defects):** `MainViewModel` ~1,200 lines with **no test and no constructor seam** — repositories are `private val` constructed inline (`AppDatabase.getDatabase(application)`); REFACTOR_AUDIT §4.1: a secondary constructor taking a `Dependencies` holder plus the existing one-arg `AndroidViewModel` constructor is the shape that works; then fake `SrsRepository` that throws can pin the write-failure paths end to end. REFACTOR_AUDIT deliberately leaves it: "not justified by size alone." `猫`/`喝` stroke data visibly wrong (wrong stroke order/count) but correcting means inventing linguistic data — worse than an acknowledged error; left with the invariant test naming them. `SrsRating.description` has no production reader (kept intentionally). `ReviewDeckState.skipMissing` dead code (tested, uncalled). `isFinished` duplicated in `SwipeDeckReviewScreen` (`_currentDeckIndex` hand-kept; `ReviewDeckState.isFinished` unused). `daily_stats.sessionCount` never incremented. AI requests not cancelled; no response cache. `LearnerDao` missing `(userId, status, addedAt)` index (v4 migration). Long-absence scheduling ignores elapsed time (`review_log.elapsedMillis` recorded, never read).

**Security:** API key no longer in APK (`BuildConfigSecretsTest` fails on any `AIza`-shaped BuildConfig field; APK scan: 1 `AIza` occurrence = **Firebase client key**, expected and not a secret; `generativelanguage` count 0). Proxy rate limit 30/min per address — ceiling, not identity; **App Check absent** (documented real gap in backend/README.md). `allowBackup="true"` (known open product decision), `isMinifyEnabled = false` (ships unshrunk; release cannot be verified here — no keystore present, and enabling R8 without a tested ProGuard file produces an untestable release APK), session token raw in `SharedPreferences` (`hanzisrs_session`, file `session_token`), digest only in DB; failed-attempt counters in prefs, keyed to last identifier tried (not per-account — avoids account-existence oracle; deliberate, documented in SessionStore KDoc). No Firebase SDK artifacts; `google-services` plugin conditional on gitignored `google-services.json`; `keystore.properties` gitignored, read at configuration time via plain `Properties.load` — **not a configuration-cache input** (see §18).

---

## 8. Testing

**JVM suite (executed fresh, `2026-11-29 12:25:36`, 3m 53s, `--no-daemon --max-workers=2`; configuration cache could not be reused because `HZB_BUILD_DIR` changed — not FROM-CACHE):**

| Metric | Value |
|---|---|
| Suites (JUnit XML files) | 53 |
| Tests | **600** |
| Failures | **0** |
| Errors | **0** |
| Skipped | **5** (all intentional) |

The 5 skips are the **capture tests** in `RandomReviewWordCardTest` (3) and `RandomReviewWordCardFontScaleTest` (2): they `assumeTrue` on `roborazzi.test.record=true` and **skip** (not pass) when record mode is off, so they can never yield false assurance from a stale PNG — proven by a negative control run with no capture files present (RR2 §4). No capture files were written; relative Roborazzi `filePath` would resolve into `app/src/test/screenshots/` and is never used. Record tasks never invoked. **Test names of note:** `SrsAlgorithmTest`, `SrsAlgorithmLimitsTest`, `SrsEaseRoundingTest` (2.29 truncation), `SrsCardStateContractTest` (`FIXED_NOW`), `ReviewDeckStateTest`, `ReviewDeckChoiceTest`, `RandomSelectionTest`, `RandomArcadeTest`, `SpeechMatchTest` (full-word match), `BuildConfigSecretsTest` (API-key scan), `DatabaseMigrationTest` (replays schemas 1→2→3 via `MigrationTestHelper`), `SchemaRelationshipTest` (`AppDatabase.VERSION` == schema version), `SuppliedDataIntegrityTest` (stroke-count invariant over **all** dictionary keys — caught `愛`: claimed 10, listed 9; fixed), `UserSessionTest` (10, simulates process death with a second repo over same DB + SessionStore), `StudyDayTest` (5, zone boundaries incl. DST in `Asia/Shanghai` and `America/Chicago`), `DashboardAggregatorTest`, `DashboardRepositoryTest`, `GamificationRepositoryTest`, `OfflineDictionaryTest`, `DictionaryIntegrationTest`, `PasswordHasherTest`, `ProgressEngineTest`, `WelcomeScreenTest`, `WelcomeRoutingTest`, `RandomReviewWordCardTest` (8 — RED: "Actual width is 120.0.dp" for 妈妈/办公室/不好意思 → GREEN after sibling-halo fix; pre/post pixel measurements prove single-glyph 水 pixel-identical, halo bbox pixel-exact), `RandomReviewWordCardFontScaleTest` (fontScale 2f on methods only — see §7 "Unknown": harness measures 1.70× not 2×; genuine 200% **untested**), `RandomSelectionTest`, `RandomArcadeTest`, `UiPreferencesStoreTest`, `PronunciationServiceTest`, `Stroke*`, `Pinyin*`, `CardSwipe*`, `HomeStatusRowTest`, `MonoContrastTest`, `DesignSystemBoardTest`, `GreetingScreenshotTest` (template — writes a PNG on every run), `ExampleRobolectricTest`.

**Backend:** `npm test` → `node --test backend/server.test.mjs backend/e2e.test.mjs`: **14 tests, 0 failures** (fresh run). `TEST_KEY` fixtures (`AIzaTESTKEY_MUST_NEVER_LEAK_0123456789`, `AIzaE2E_SECRET_0123456789abcdefghij`) are documented fixtures with no `AIzaSy` prefix and a stubbed `fetch` — **report as fixtures, not leaks**. E2E starts a real HTTP server with a stubbed Google over a real socket (raw `node:http`, no `fetch` mocking).

**Not executed here (by design):** instrumentation tests (`connectedDebugAndroidTest` — no emulator/AVD exists; no system image or cmdline-tools installed; WHPX available but unused), Roborazzi record/verify/compare tasks (would write into `app/src/test/screenshots/`), Firebase Test Lab (gcloud present but is the Cloud SDK, not the Firebase CLI; commands documented in `docs/FIREBASE_TEST_LAB.md`, not run).

---

## 9. Dependencies & integrations

**Direct (declared and actually imported — grep-verified):** Compose (BOM, material3 incl. `icons.extended`, ui, ui-graphics), activity-compose, lifecycle runtime-compose, navigation-compose, room-ktx/runtime (KSP compiler), coroutines (android+core, test), OkHttp 4.10.0 (hand-built Gemini proxy request), androidx.test core/runner/junit, compose ui-test junit4, Robolectric, Roborazzi (+compose, +junit-rule).

**Catalog-only / zero-artifact:** `firebase-bom` (35.2.0 hardcoded in app build; catalog alias pins 34.17.0 and is **unused** — do not "tidy" onto it, that silently downgrades the BoM), `firebase-ai`, `firebase-appcheck-recaptcha`, `firebase-auth`, `firebase-firestore` (catalog entries only, not dependencies), `retrofit`, `moshi`, `okhttp logging-interceptor`, compose tooling preview.

**Environment variables (names only — never values):** `GEMINI_API_KEY`, `PORT`, `GEMINI_MODEL`, `RATE_LIMIT_PER_MINUTE`, `TRUST_PROXY` (backend); `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, `HANZISRS_AI_BACKEND_URL`, `HZB_BUILD_DIR` (app). `keystore.properties` is gitignored and read at configuration time — **not** a configuration-cache input (see §18).

---

## 10. Git

Branch `main` only; `origin/main` tracked. HEAD `d2a112a9b8b260c4e1eea0e6691966364216c547` == origin/main; working tree clean; nothing staged. Commit chain: `6eb1ce1 → bdd60d7 → 4349782 → 7d69861 → 24a667c → 8510685 → 7cfd4c7 (RR1 fix) → d2a112a (release version bump)`. **No git write performed in this audit task.**

---

## 11. Incomplete work (P0–P3 backlog)

**P0 — release provenance** (documented, blocks shipping): the Studio-signed APK at `app/release/app-release.apk` passes signer/version/secret gates, but its DEX was **never proven** to contain commit `7cfd4c7`'s fix — the previously distributed APK could not be located on this machine, so no old-vs-new DEX comparison is possible. DEX CRCs recorded: `classes.dex` `0x734237D8` (31,887,472), `classes2.dex` `0x9A9049A5` (11,513,932), `classes3.dex` `0x8495E304` (432,000). versionCode 2 **has not been uploaded** anywhere — reusable if a clean rebuild is needed. (DOCUMENTED, from REL6–REL8.)

**P0 — genuine 200% font-scale:** harness reports `fontScale=2.0` but measures 1.70× for a plain 20.sp glyph and 1.013× for `HanziHero`; `HanziHero` 231→234px. Real device required to prove no clipping at 200%. (DOCUMENTED, from RR4/RR5.)

**P0 — MainViewModel seam + tests:** ~1,200 lines, no test, no seam — largest untested surface. REFACTOR_AUDIT §4.1 gives the exact shape (secondary `constructor(application)` + `Dependencies` holder primary constructor). (DOCUMENTED, REFACTOR_AUDIT §4.1.)

**P1 — Scheduler for reminders:** `remindersEnabled`/`reminderHour` columns exist but nothing consumes them (no WorkManager/AlarmManager/JobScheduler). `NotificationHelper` builds the notification; nothing schedules it. Requires `SCHEDULE_EXACT_ALARM` reasoning on Android 12+. (DOCUMENTED, PRODUCT_AUDIT §4 / FIREBASE_TEST_LAB.)

**P1 — Merge `processReview`/`recordAnswer` into one transaction** (crash between them leaves rescheduled card + session that doesn't count it). (DOCUMENTED, REFACTOR_AUDIT §4.3.)

**P1 — Long-absence scheduling:** next interval ignores `review_log.elapsedMillis` (card away for a year scheduled as if reviewed today). Needs design decision + v4 migration. (DOCUMENTED, FUNCTIONAL_AUDIT §4.2.)

**P2 — `LearnerDao` missing index `(userId, status, addedAt)`** (full collection sort on every Flow re-run). v4 migration + schema JSON. (DOCUMENTED, PRODUCT_AUDIT §5.)

**P2 — AI requests not cancelled; no response cache.** (DOCUMENTED, FUNCTIONAL_AUDIT §4.2.)

**P2 — `LearnerProgress`/`user_*` foreign-key columns unindexed** (KSP warning). (DOCUMENTED, FUNCTIONAL_AUDIT §4.2.)

**P3 — Rotation scroll restore on list screens** (`rememberScrollState` not `rememberSaveable`; left deliberately — restoring on results screens would scroll the summary out of view). (DOCUMENTED, MOBILE_UX_AUDIT §5.)

**P3 — Autofill hints** on identifier/password fields — decision pending (identifier is polymorphic email-or-phone by tab). (DOCUMENTED, MOBILE_UX_AUDIT §4.)

**P3 — Curated content / course; onboarding teaching what a rating means.** Product decisions, not code defects.

**Classification note:** anything from `docs/*_AUDIT.md` or AGENTS.md is DOCUMENTED (verified there or by code read); anything about "not proven" (DEX provenance, genuine 200%) is explicitly labeled UNVERIFIED rather than inferred as fact.

---

## 12. Environment

**Workdir:** `C:\Users\user\StudioProjects\hanzisrs-android\hanzisrs-android` (session root == shell CWD == git toplevel, verified).  
**Java:** `$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"` (JDK 25).  
**Gradle:** `.\gradlew.bat ... --no-daemon --max-workers=2` (daemon OOM history: 4g default is correct; raising to 8g caused a native malloc crash — do not change; page file 1 GB, ~1.65 GB commit headroom). If `Java heap space` dies in task-graph creation: `.\gradlew.bat --stop`, then move stale `results-generic.bin`/`output-events.bin` aside in the **external** build root `%USERPROFILE%\HanziSRS-build\app\test-results\...` — never delete repo files. `org.gradle.configuration-cache=true` + `org.gradle.caching=true`; `org.gradle.workers.max=4`.  
**Tests:** `.\gradlew.bat :app:testDebugUnitTest --no-daemon --max-workers=2` (3m 53s cold); `npm test` (= `node --test backend/server.test.mjs backend/e2e.test.mjs`, 14 tests, ~15 s).  
**Device:** **none.** No emulator/AVD, no cmdline-tools, no system images, no `avdmanager`; `emulator -accel-check` reports WHPX available but unused per constraints. Do not install on the user's phone; do not create an AVD.  
**Firebase Test Lab:** commands documented in `docs/FIREBASE_TEST_LAB.md` (Pixel 8 API 34 primary, Pixel 7 API 33, Pixel Tablet; Robo script `tools/robo-script.json`; gcloud — Cloud SDK present, Firebase CLI **absent**). Not run here.  
**Build outputs:** `%USERPROFILE%\HanziSRS-build\app\outputs\...` (never `app/build`); test XML: `%USERPROFILE%\HanziSRS-build\app\test-results\testDebugUnitTest\TEST-*.xml`.

---

## 13. Security & secrets (summary)

- **Gemini key never in client:** removed from `BuildConfig` (Secrets plugin removed); client calls proxy with no credential; `BuildConfigSecretsTest` guards `AIza`-shaped BuildConfig fields; APK scan: one `AIza` occurrence = Firebase client key (expected), `generativelanguage` count 0.
- **App Check absent** — documented real gap in `backend/README.md` (modified client can spend proxy quota; rate limit is a ceiling, not identity).
- **`allowBackup="true"`** — known open product decision (backups of a vocabulary app may be wanted); conflicts with mobile-app-security release gate; flagged, not silently changed.
- **`isMinifyEnabled = false`** — release ships unshrunk; no R8 mapping to upload; known open.
- **Session token** in `SharedPreferences` (`hanzisrs_session`, `MODE_PRIVATE`, raw token); SHA-256 digest in `users.token`; `users.token` was written and never read until `autoLogin` was wired (fixed).
- **No Firebase SDK artifacts;** `google-services` plugin conditional on gitignored `google-services.json`; `keystore.properties` gitignored; `*.jks`/`*.keystore` gitignored.
- `TEST_KEY` in backend tests = **documented fixture** (no `AIzaSy` prefix, fetch stubbed) — not a leak.

---

## 14. CI / provenance

CI workflow runs unit tests + backend tests + debug assemble on push/PR. Observed runs: `24a667c` failure (43939729394) → `8510685` success (43941267299, artifact 140,567 bytes) → `7cfd4c7` (this fix) → `d2a112a` (release version) **success** (run 43952959774; both jobs: Android unit tests + debug assemble, backend proxy tests — all steps success). No Firebase Test Lab run has been executed here (gcloud present, Firebase CLI absent; device lab not available in this environment).

---

## 15. Release & signing (summary)

Signing material: `keystore.properties` (gitignored) with `storeFile`/`storePassword`/`keyAlias`/`keyPassword`, or env vars `KEYSTORE_PATH`/`STORE_PASSWORD`/`KEY_ALIAS`/`KEY_PASSWORD` (properties file takes precedence). Conditional plugin; `verifyReleaseSigning` task fail-fast with an instructive message. **Current checkout:** `storeFile=hanzisrs-upload-2026.jks` (matches the distributed APK's signer cert `9d4f6657…890d7c`), `keyAlias=hanzisrs_2026_key`; both password keys present (values never read in this audit). A release build **cannot be completed here** — no keystore password was available to the build, and `packageRelease` fails with `Get Key failed: Given final block not properly padded` (bad key for decryption). The previously distributed APK's signer matches `hanzisrs-upload-2026.jks`, **not** `my-upload-key.jks` (which the configured passwords cannot open). versionCode **2 / 1.1 committed, never uploaded.** Distribution = manual Firebase Console upload (Firebase CLI absent; gcloud present but is Cloud SDK, not Firebase CLI).

---

## 16. Known-stale docs (do not report as current truth)

- `docs/REFACTOR_AUDIT.md` §2.10 "all Firebase removed" — false; BOM + conditional plugin present (zero artifacts).
- `docs/FIREBASE_TEST_LAB.md` identity table: retired `com.aistudio.hanzisrs.learn` — official id is `com.hanzisrs.app`; build output location section assumes `%USERPROFILE%\HanziSRS-build` (correct in this workspace).
- `AGENTS.md` already contains the corrections and is the source of truth for build/Firebase/scope facts.

---

## 17. Known-open items carried forward (do not re-derive)

Scheduler absent (reminders columns unused); MainViewModel untested/seamless; SRS ignores time since last review; `processReview`/`recordAnswer` two transactions; `daily_stats.sessionCount` never incremented; `LearnerDao` missing index; AI not cancelled/no cache; 200% font-scale untested on real device; DEX provenance of Studio APK unproven; rotation scroll restore; autofill decision pending. App Check gap, `allowBackup=true`, `isMinifyEnabled=false`, session token in SharedPreferences — product decisions, flagged not silently changed.

---

## 18. Configuration-cache trap (read before editing `keystore.properties`)

`keystore.properties` is read at **configuration time** via plain `Properties.load()` into Kotlin `val`s (`releaseStoreFile`/`releaseStorePassword`/`releaseKeyAlias`/`releaseKeyPassword`), and is **not** a declared Gradle input. Editing it **does not** invalidate the configuration cache — a build can silently reuse stale signing values (this was the REL4/REL5 trap: `--no-daemon` alone was not enough; `--no-configuration-cache` is required for a credential change to take effect). Fixing this properly = §19 durable fix (provider-backed `fileContents`), not implemented here.

---

## 19. Engineering Handover Notes for the New Technical Lead

**Understand first:** `MainViewModel` is the whole app in one file (~1,200+ lines, no tests, no seam) — it owns auth, seeding, the rating-claim guard, write-failure recovery, AI request token, and session lifecycle. Do not touch it without first adding the constructor seam described in REFACTOR_AUDIT §4.1. The review deck (`ReviewDeckState`) and SRS algorithm (`SrsAlgorithm`) are pure, well-tested state machines — do not "modernise" them; the invariants (no SRS writes in Random Review, no double-tap double-grade, AGAIN re-queued face-down) are product-critical and tested.

**Decisions to preserve:** Random Review is practice-only (never writes scheduling state) — this is a hard invariant, documented in AGENTS.md §3 and the Random Review design contract. Speech is STT + text match, never a pronunciation score. `allowBackup=true`, `isMinifyEnabled=false`, session token in SharedPreferences, and the Firebase-boundary (key server-side, App Check gap) are deliberate product/security postures — documented, not oversights.

**Code needing caution:** `MainViewModel` (untested, no seam), `ReviewDeckState.completeRating` (the AGAIN re-queue — the app's most consequential SRS fix), `SrsAlgorithm` (ease compounds; `Math.round` not truncation), `Validator` (the only CHECK-constraint enforcement Room lacks), `SessionStore` (backoff keyed to last identifier — do not make it per-identifier), `NotificationHelper` + `remindersEnabled`/`reminderHour` columns (exist, validated, consumed by nothing — do not wire a scheduler without a product decision).

**Do not redesign:** Random Review visuals are governed by the binding contract `docs/RANDOM_REVIEW_DESIGN.md` (halo/sibling layout, HanziHero 88.sp, wheel as contained "arcade portal", no decorative-only elements). The MM landing shows the fix is in place; don't re-litigate layout choices already audited.

**Safest next task:** confirm the reveal fix actually reached testers — the Studio-signed APK at `app/release/app-release.apk` passes the signer/version gates, but its DEX was never proven to contain commit `7cfd4c7` (the previous tester APK could not be located on this machine, so no old-vs-new DEX comparison; REL8 recorded the APK's `classes*.dex` CRCs). Locate the previously distributed APK and compare `classes*.dex` CRC-32 against the recorded values (`classes.dex` `0x734237D8`, `classes2.dex` `0x9A9049A5`, `classes3.dex` `0x8495E304`), or have one tester open Random Review, reach `妈妈`, and confirm both characters appear on the reveal card. This observation is the definitive proof the fix shipped — the certificate/version gates cannot establish it.

**Do not refactor `MainViewModel` (~1,650 lines) inside a small task.** AGENTS.md §3 invariant 7: extraction needs its own task plus regression tests. Add the `MainViewModel` constructor seam + repository fakes + tests (REFACTOR_AUDIT §4.1) only as its own approved, incremental task — it unlocks every end-to-end reliability fix without touching UI. Alternatively, device-verify 200% font scale, or implement the reminders scheduler (requires `SCHEDULE_EXACT_ALARM` product decision).

**What would otherwise be lost:** the RR1 red/green evidence ("Actual width is 120.0.dp" → green; pre/post pixel measurements of 水), the font-scale calibration numbers (53→90px = 1.70×, not 2× — do not trust "fontScale=2.0" readings on this harness), the secret-scan guard mechanics (`BuildConfigSecretsTest` + `inputs.dir(backend)`), and the fact that the Studio-signed APK's DEX provenance was never proven (previous APK not locatable on this machine).

---

**Verification performed at close of this audit:** `greeting.png` SHA-256 `08B77A026D9F6BC52B9404021E164EAF16D033701DDC0CDB1CAABE6F5E7ED01B` unchanged; `git status --porcelain -uall` shows **only** `?? HANZISRS_ENGINEERING_HANDOVER_REPORT.md`; HEAD unchanged (`d2a112a9b8b260c4e1eea0e6691966364216c547`); nothing staged; no stray artifacts; `app/release/` untouched (4 files, 13,417,816 bytes, APK `115E8297…03BC`); `backend/` 5 tracked = 5 on-disk.

---

**Confirmation:** I created only the report file. No source, test, config, doc, asset, or database was modified. No git write command ran. Nothing was installed, uploaded, or deployed. No Roborazzi record task ran. `greeting.png` is byte-identical. No secret was printed. No session was deleted. Every test result reported was actually executed (JVM suite 53/600/0/0/5, fresh XML 2026-11-29 12:25:36; backend 14/0).