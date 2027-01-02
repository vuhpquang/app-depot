# App Depot

Installs and updates the owner's apps from the live catalog (`GET /api/depot/catalog`, served by the
portfolio). Phase 2 = Android app in `android/`; phase 3 = macOS app (SwiftUI).

- Specs/plans: `docs/superpowers/specs/2026-11-15-app-depot-design.md`, `docs/superpowers/plans/`.
- Design system: `DESIGN.md` (look, tokens, components, render recipe, known gaps). Read it before UI work.
- Gradle project in `android/`, module `:app`, package `com.vuhpquang.appdepot` (debug suffix `.dev`).
  Run Gradle there with `JAVA_HOME=/Users/quangvu/Library/Java/JavaVirtualMachines/corretto-17.0.13/Contents/Home`.
- Version = `android/VERSION`; `versionCode = a*10000 + b*100 + c` (in `app/build.gradle.kts` and
  `core/VersionCode.kt`; keep both in sync).
- Release key: `~/.config/app-depot-signing/` (`android/scripts/make-keystore.sh`). Never commit or print it.
- Design tokens: `ui/theme/Theme.kt` (depot green `#2E7D5B` / `#6FCF9F`). Material 3 Expressive since 2026-11-24
  (`MaterialExpressiveTheme`, Compose BOM `2026.11.01` = material3 1.5.0, which needs **compileSdk 37.2**:
  `sdkmanager "platforms;android-37.2"`). Wallpaper colours only with `appdepot.ui.dynamicColor` (Settings →
  Appearance, off by default). Pure Expressive layout logic: `ui/Stage.kt` (`StageTest`).
- Install notification: `android/DownloadNotifier.kt` follows `InstallCoordinator.progress` through
  `core/DownloadBatch` (`DownloadNoticeTest`); channel `installs`; Live Update (`setRequestPromotedOngoing`,
  API 36.1+, permission `POST_PROMOTED_NOTIFICATIONS`); Cancel goes to `CancelInstallsReceiver`.
- Tags `android-vX.Y.Z`, GitHub releases not marked Latest, asset `AppDepot-X.Y.Z-android.apk`.
- Author/About strings follow the hub's `.claude/rules/app-shell.md`.
- UI: `ui/` (Compose + navigation-compose; `AppDepotViewModel` is the one state holder). Card states are a
  pure mapping in `ui/HomeState.kt` (`cardModel`), tested in `HomeStateTest`. Settings prefs in `android/Settings.kt`.
- Wide windows (0.5.0): `ui/AppDepotRoot.kt` holds the only `NavHost` and puts the list beside it from 840 dp
  (`ui/Panes.kt`, `PanesTest`; layout table in `DESIGN.md` §6). Keep the `NavHost` at that one place and read
  the layout inside its graph through state objects: rebuilding the graph on a resize loses the open page.
  `HomePane` carries what the list keeps between panes and full window. MainActivity handles size, rotation
  and keyboard changes itself (`configChanges`) and sends shortcuts through `Shortcut`.
- Android's own screens (install confirmation, "Install unknown apps") open through
  `AppDepotApplication.openSystemScreen`, inside App Depot's task while it is visible, so finishing them comes
  back to App Depot. A new task landed on the browser's leftover settings page.
- An install's result is dropped when it is out of date, never by time (1.0.1): `core/InstallAttempt.kt` (`InstallAttemptTest`)
  says when a failure is over (that version or a newer one is installed, the app is uninstalled, the catalog offers another
  version, the user skips it); `InstallCoordinator.settle` applies it on every change of the shelf or the progress, and in
  `CheckWorker`. Packages installed or removed elsewhere reload the shelf (`packageChanges` in the view model).
- Android 15+ cuts a background app's network a few seconds after the user has left. So everything the user starts runs under one
  user-initiated data transfer job (1.0.2, `android/InstallJobService.kt`, id 3001): it only keeps the process alive and online
  while `worksAlone(progress)` (`InstallQueueTest`); the work stays in `InstallCoordinator`. Android takes the job only from a visible
  app, and shows its notification: the same id as `DownloadNotifier`, so there is one. Background runs stay in WorkManager.
- What the user asked for is kept in `noBackupFilesDir/pending-installs.txt` (`core/PendingInstalls.kt`) until it is done, failed or
  cancelled: a new process (the job started again, or App Depot opened after "Stop" in Android's list of active apps) goes on with it in
  `AppDepotApplication.resumeInstalls`. App Depot's own install leaves the list just before Android gets it.
- Downloads go on from the partial file (`ApkDownloader`, rules in `core/Transfer.kt`): always through the catalog's address, because
  GitHub's signed one expires; 5 waits (1 to 15 s) without a new byte, then the error. No network isn't a failed try: the card and the
  notification say "Waiting for a connection…" (`NetworkGate.kt`). The file name holds the version and the hash; sha256 is checked on the
  whole file each time, also after a resume.
- Android drops the install confirmation without an error while App Depot is in the background (`BAL_BLOCK` in logcat), so that install is
  **parked**: session given up, file kept, `NeedsUserAction`, a "Finish installing X" notification (id 1003), and the queue goes on with
  the next app. On the way back the file is verified again and the confirmation opens. One opened but unanswered is abandoned after
  5 minutes and closed (`closeExpiredConfirmation`). A background run that needs the user leaves no progress behind
  (`outcomeProgress` = null), or the app would have no button and App Depot's own update would wait forever.
- Cancel: X on the card (`canCancel`, until Android has the file), "Cancel" / "Cancel all" in the progress notification. An install that
  fails while App Depot isn't on screen says so in a notification of its own.
- Test servers: a debug build takes cleartext http (`src/debug/AndroidManifest.xml`), so Settings → Server can be `http://10.0.2.2:PORT`.
  `files/pretend.txt` only changes what the list shows; the coordinator sees the real version and finishes at once, so a real
  Update all needs a test catalog with higher versions. Play Protect may ask about an app it doesn't know, over any screen.
- The catalog and the installed versions are one state (`core/Shelf.kt`, `ShelfTest`): never publish a catalog before its
  installed versions are read, or every card says "Install" for a moment (fixed in 1.0.0). The Mac reads both in one go.
- Home list logic is pure in `ui/HomeList.kt` (`HomeListTest`): sort (`SortOrder`), layout (`HomeLayout`), sizes,
  release-page URL (private repos served via `vuhpquang.com/api/depot/download/` → `vuhpquang.com/apps`),
  uninstall eligibility (installed, never App Depot itself), card "⋮" menu. Search folding (accent-insensitive,
  Vietnamese đ) in `core/Search.kt`.
- Android prefs added in 0.2.0: `appdepot.ui.layout` (`list`|`grid`), `appdepot.ui.sort` (`updates`|`name`|`recent`),
  `appdepot.skipped` (`slug=version` lines). A skipped version plans as `AppState.Skipped` (chip "Skipped"):
  no badge, not in Update all or background notify/install, until a newer version is published.
- Full catalog (0.3.0): `CatalogRepository` fetches `/api/depot/catalog` with no `platform` query and caches every
  platform in `catalog.json`. `core/Products.kt` groups entries by `projectSlug` (else `slug`) into products and
  `localApps` keeps the `android` ones: install, open, uninstall, Update all, `reloadInstalled` and `CheckWorker`
  only ever use those (app ids collide across platforms: `app-depot-macos` is also `com.vuhpquang.appdepot`).
  Home list = `ui/ProductList.kt` (`ProductListTest`): filter `appdepot.ui.platformFilter` (`device` default | `all`)
  with counts, this phone's products first then "Other platforms"; non-Android products get "Not on this phone",
  no Install, "Open on the web" (`vuhpquang.com/projects/<projectSlug>`) and "Share link". Platform badges show
  on cards when the filter is All and always in the detail page ("Also on macOS · X" for products on both).
- Uninstall: `Intent.ACTION_DELETE` (`REQUEST_DELETE_PACKAGES`); the `uninstall` history row is local-only
  (`LOCAL_ONLY_EVENT_TYPES` in `core/DepotEvent.kt` keeps it out of the outbox: the server's event types are closed).
- Icons: catalog `iconUrl`, cached on disk in `cacheDir/icons/<sha256(url)>.png` (refetched after 7 days),
  letter tile only while loading or on failure. About shows App Depot's own launcher icon.
- Usage analytics (Pulse, hub rule `pulse.md`): `core/Pulse.kt` (pure client: validation, queue ≤ 1000, 500/day,
  batches ≤ 100, once a minute at most, 2xx/4xx/retry with 1 min → 6 h backoff; `PulseTest`) + `android/PulseReporter.kt`
  (queue `files/pulse/queue.jsonl`, prefs `appdepot.pulse`: random-UUID `installId`, `lastVersion`). Source
  `app-depot-android`. Events: `app_launched` (first MainActivity per process; background work doesn't count),
  `app_updated` {from,to}, `feature_opened` {feature} (ids in `ui/AppDepotViewModel.kt` `Features`), `app_install`
  {app,version,kind} / `app_install_failed` {app,version,reason} from `InstallCoordinator` (`InstallOutcome.Failed.reason`
  codes). Sends 10 s after start, hourly, and when the app goes to the background. Switch `appdepot.privacy.shareUsage`
  (Settings → Updates, on by default; off clears the queue). This is separate from the catalog's device events
  (`EventUploader`, paired devices only). Debug builds queue but send only with `files/pulse-send`:
  `adb shell "run-as com.vuhpquang.appdepot.dev touch files/pulse-send"`.
- Debug-only update testing: `adb shell "run-as com.vuhpquang.appdepot.dev sh -c 'echo zentask-android=0.0.1 > files/pretend.txt'"`
  makes an installed app look outdated (`slug=version` lines; ignored in release builds). Remove the file afterwards.

## Android: commands, release, testing

```bash
cd android && export JAVA_HOME=/Users/quangvu/Library/Java/JavaVirtualMachines/corretto-17.0.13/Contents/Home
./gradlew :app:testDebugUnitTest :app:assembleDebug     # tests + debug APK (.dev)
android/scripts/release.sh X.Y.Z notes.md               # tests, signed APK, signer check, tag android-vX.Y.Z, GitHub release (not Latest)
# release.sh runs on `main` or on a branch whose HEAD equals origin/main (worktrees), pushing HEAD:main
PUBLISH=0 android/scripts/release.sh X.Y.Z notes.md     # office: commit + tag locally only
# once published, both release scripts (Android, macOS) delete their build folders; not with PUBLISH=0
scripts/depot-publish.sh app-depot-android              # from the hub, after the release: puts it in the catalog
```

- Signing key: `~/.config/app-depot-signing/app-depot-release.jks` + `keystore.properties`; the expected
  signer fingerprint is committed in `android/scripts/release-signer.sha256` and checked by `release.sh`.
  Lose the keystore and installed copies can never update (a new key = reinstall everywhere), so keep
  a backup of that folder (password manager or encrypted disk), outside the repo.
- Emulator (`emulator-5554`): install the debug build (`.dev`) next to the release one. The debug build
  has a **Server** field in Settings (debuggable builds only; blank = vuhpquang.com) to point at a
  preview catalog. To fake an outdated app write `slug=version` into `files/pretend.txt` (see above) and
  remove it afterwards.
- Other apps hand over updates to App Depot: ZenTask Android checks whether `com.vuhpquang.appdepot`
  is installed and, if so, shows "Updates are managed by App Depot" instead of its own updater.
  Personal Wiki Android publishes itself to the catalog from its CI (see the hub rule `app-depot.md`).

## macOS: commands, release, testing

Swift Package in `macos/` (macOS 26+, Swift 6): `DepotCore` (pure rules ported from Android `core/`, with its
test cases) + `AppDepot` (SwiftUI/AppKit). app-shell is a submodule at `macos/Vendor/app-shell` (About,
Settings shell, What's New, self-update from the catalog entry `app-depot-macos` via `CatalogTransport`).

```bash
cd macos && git submodule update --init --recursive
swift build && swift test
SIGN_IDENTITY=- ./build.sh                                  # dev build, ad-hoc (release.sh refuses these)
APPDEPOT_SNAPSHOT=/tmp/shots .build/debug/AppDepot          # every screen → PNG, light + dark (fixture catalog)
APPDEPOT_SNAPSHOT_ONLY=home-busy,rows APPDEPOT_SNAPSHOT=/tmp/shots .build/debug/AppDepot   # only names starting with these
APPDEPOT_INSTALL_ROOT=/tmp/root .build/debug/AppDepot --install-slug padlet   # DEBUG: real verified install into /tmp/root
DRY_RUN=1 INSTALL=1 macos/scripts/release.sh X.Y.Z docs/release-notes/macos-X.Y.Z.md  # preview in /Applications, nothing released
INSTALL=1 macos/scripts/release.sh X.Y.Z docs/release-notes/macos-X.Y.Z.md    # tag macos-vX.Y.Z, release (not Latest), install
scripts/depot-publish.sh app-depot-macos                    # from the hub, after the release
```

- Version = `macos/VERSION` (build number `a*10000+b*100+c`, written into Info.plist by build.sh/release.sh).
  Asset `AppDepot-X.Y.Z-macos.zip`. Icon: `macos/scripts/make-icon.swift` renders `assets/make-icon.swift`.
- Signing: "App Depot Self-Signed" (`macos/scripts/make-signing-identity.sh`, backup `~/.config/app-depot-macos-signing/`,
  never committed or printed). Its designated requirement is pinned in `macos/scripts/release-requirement.txt`
  (= the catalog `signer` of `app-depot-macos`); release.sh refuses any other signer.
- release.sh runs on `main` or on a branch whose HEAD equals `origin/main` (worktrees), pushing `HEAD:main`.
- Install path (`Install/MacInstaller.swift`): size + SHA-256 → app-shell `ExternalInstaller.stage` (bundle id,
  `codesign --strict`) → requirement = installed copy's designated requirement, else catalog `signer`, else
  refused ("This app can't be installed safely yet.") → `replace` quits only the running copy at that exact path.
  `ReplaceGuard` (DepotCore) is the gate: Wisp (`selfUpdates`), DevKit (`none`), local builds, skipped and
  up-to-date apps never reach the installer. App Depot itself goes through app-shell's `Updater`, last.
- Results out of date are dropped as on Android (`attemptIsOver` in `DepotCore/InstallQueue.swift`, `InstallAttemptTests`):
  `InstallCoordinator.settle` runs at the end of every `DepotModel.rescanInstalled()` and also drops finished installs, which
  counted as busy and kept an app out of background updates.
- `APPDEPOT_INSTALL_ROOT` confines every lookup and install to that folder (tests, dev). Tests use fakes
  (`AppProcessControlling`) and ad-hoc bundles built in temp folders; they never touch `/Applications`.
- Background (`Background/`): 10 s after launch, then every 6 h while auto-check is on; auto-install (off by
  default) only updates managed apps that aren't running; running ones are announced. Settings keys:
  `appShell.updates.autoCheck/autoInstall`, `appdepot.ui.layout|sort|selection`, `appdepot.skipped`, `appdepot.background.*`.
  Debug runs use the `com.vuhpquang.appdepot.debug` defaults domain and support folder; DEBUG
  `APPDEPOT_PRETEND=slug=version,…` fakes installed versions.
- Main window (1.1.0, look in `DESIGN.md`): `UI/HomeView.swift` (the panel: tools, search, filter, updates card, list),
  `UI/AppRow.swift` (row, grid tile, context menus), `UI/AppDetailView.swift` (banner, tiles, What's new, history),
  `UI/Components.swift` (buttons, badges, progress), `UI/WindowChrome.swift` (no title bar of its own; an empty unified
  toolbar makes room for the window buttons on the panel and is hidden in full screen). Colours only from `Theme.Palette`,
  movement only through `.motion(_:)`.
- What the window shows is decided in `DepotCore/HomeScreen.swift` (`HomeScreenTests`): `stageSplit` (updates card vs list),
  `stageButton`, `rowEnd` (version, word or button at the end of a row), `detailTiles`, `stateNote` (the (i)), `notesBody`,
  `moveSelection` (arrow keys). `versionLine` (CardModel.swift) is the sentence VoiceOver and the grid's tooltip use.
- Everything the window does is in the menus too: View (⌘1/⌘2, list/grid, sort), Apps (Update All ⇧⌘U, History ⌘Y),
  Edit → Find ⌘F, Check for Updates… ⌘R.
- Keyboard focus: the list is one focus stop and gets the focus from `.task`; `defaultFocus` sent ⌘F back to the list. In a
  snapshot run `DepotModel`'s actions do nothing (`inert`): its rows are the real apps of this Mac.
- Icons: `iconSource` picks the installed app's own icon (`IconCache.installedIcon`: its large version at every size, the
  small one puts older icons on a grey plate), else the catalog `iconUrl` via `IconCache` (loaded from `.task`, never in `body`).
- Data: SQLite history (2000) + outbox (1000) in Application Support; pairing token in the Keychain
  (`com.vuhpquang.appdepot.pairing`; debug builds keep it in their defaults domain).
- Full catalog (0.2.0): `DepotAPI.catalogURL` has no `platform` query; `DepotModel.allApps` is every platform and
  `apps` = `localApps` (the `macos` ones). Rows, install, open, skip, uninstall, Update all, the menu bar extra and
  `BackgroundRun` only use those; `ReplaceGuard.canInstall` also refuses any non-`macos` entry (bundle ids collide:
  `app-depot-android` is `com.vuhpquang.appdepot` too). Products = `DepotCore/Products.swift` (`ProductTests`):
  grouped by `projectSlug` (else `slug`), filter `appdepot.ui.platformFilter` (`device` default | `all`, two
  connected pills "This Mac · N" / "All · M", ⌘1/⌘2), this Mac's products first then "Other platforms".
  Android-only products: "Not for Mac", no Install, "Send to phone" (`UI/SendToPhoneSheet.swift`: CoreImage QR
  of the Android `downloadUrl`, nearest-neighbour, black on a white tile; Copy link; Esc/⌘W/Done close) and
  "Open on the web" (`vuhpquang.com/projects/<projectSlug>`). Platform badges show in the detail ("Also on Android · X"). Selection is the product key.
- App Depot updates itself last (`InstallQueue.swift`: `planSelfUpdate`, `selfMayStart`, `selfWaitingLine`):
  Update on App Depot first queues the other available (not skipped) updates, then `InstallCoordinator.requestSelfUpdate`
  waits until no other slug is busy (an install started meanwhile goes first) before app-shell's `Updater`; its row
  shows "Updating N other apps first". `BackgroundRun` defers the self-update while anything else is busy.
