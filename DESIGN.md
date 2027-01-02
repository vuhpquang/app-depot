---
name: App Depot
platform: macos+android
appearance: light+dark
tokens: macos/Sources/AppDepot/DesignSystem/Theme.swift; android/app/src/main/kotlin/com/vuhpquang/appdepot/ui/theme/Theme.kt
design_doc: docs/superpowers/specs/2026-11-15-app-depot-design.md
dials:
  variance: 4              # Mac: floating list panel + "Băng rộng" banner. Android: Material 3 Expressive "Update Stage"
  motion: 3                # Mac: rows leaving the updates card, selection, progress. Android: Expressive motion scheme, morphing buttons, wavy progress (~4)
  density: 5               # Mac: slim one-line rows beside a roomy detail. Android: rows with icon, chip and version line
fonts: system
accent: "#2E7D5B / #6FCF9F"
---

# App Depot design

## 1. The look

App Depot is the owner's own small app store, with **one look on the Mac and the tablet**: depot green on
green-tinted neutrals, the app shown in a wide banner, everything else quiet.

**The Mac window** ("Băng rộng", direction B round 2, 2027-01-02, canvas
https://claude.ai/artifact/4BQD6sx5jwjGGuYxSMziDb) has no title bar of its own. A **floating panel** on the left
carries the window buttons, Sort and ⋯, search, the filter, a **green card with every pending update**, and slim
rows of icon + name + version. On the right, a **banner** holds the app's icon on a soft burst, its name, state
and one split button; under it **three large tiles** say the versions and the size (the owner asked for these to
be big); then What's new, with this Mac's history beside it. The menu bar extra stays an ordinary menu, and
Settings, About and the updater stay app-shell's.

**Android is Material 3 Expressive** (2026-11-24, Compose Material3 1.5.0, direction "Update Stage",
spec `docs/superpowers/specs/2026-11-24-android-m3-expressive-design.md`): a large flexible app bar
that says the state ("2 updates · Ready to install"), connected toggle buttons for the platform
filter, a **stage** hero card (primaryContainer, 40 dp corners) holding every pending update and a
big shape-morphing Update all, then connected groups. Depot green by default with bolder containers;
wallpaper colours (Material You) only when Settings → Appearance → "Use wallpaper colours" is on
(`appdepot.ui.dynamicColor`, off by default).

Load-bearing ideas:

1. **The apps are the colour.** App icons carry the visual interest; App Depot has one green, strongest where
   there is something to do (the updates card, the Latest tile, the primary button).
2. **State is a word, not just a colour**: a row ends in a version when there is nothing to say and in a word
   otherwise (`DepotCore/HomeScreen.swift`, `CardModel.swift`, Android `ui/HomeState.kt`), tested as pure mappings.
3. **Colours resolve per appearance** (`Theme.Palette`), never a fixed white/grey in a view — except the QR
   tile, on purpose.
4. **Native where it counts**: a real `NSWindow` (drag, full screen, resize), real buttons, menus, focus and
   VoiceOver on the Mac; Material 3 components on Android.

## 2. Identity and references

- **Mac App Store / Google Play**: the idea of a catalog with Install/Update/Open and release notes.
  App Depot keeps its own name, green, icon (`assets/make-icon.swift`: a green depot box) and copy;
  nothing from either store's look.
- Family surfaces on the Mac (About, Updates, What's New, Settings shell) come from app-shell; the
  Android About follows `.claude/rules/app-shell.md` by hand.

## 3. Tokens

| Role | Value | Where |
|---|---|---|
| Accent | depot green `#2E7D5B` light / `#6FCF9F` dark (dynamic `NSColor`) | `Theme.accent` = `Palette.primary`; Android `GreenLight/GreenDark` |
| Mac window | background `#F7FAF8` / `#111513`, panel `#EDF2EE` / `#1A201D`, card `#EDF2EE` / `#1B211E`, well `#E1E8E3` / `#29302C`, line `#D5DDD7` / `#2B322E` | `Theme.Palette` |
| Mac text | text `#181D1A` / `#E3E8E4`, secondary `#4A544E` / `#A9B3AC` (at least 4.7:1 on every fill it stands on), primary as text `#256B4D` / `#6FCF9F`, danger `#A4262C` / `#FF9A92` | `Theme.Palette` |
| Mac greens | stage `#A6EFC8` / `#00512F` with `#00391F` / `#C2F5D8`; band `#CDEBD9` / `#1E3329`; burst `#8FE0B4` / `#0A6A43`; selection and tonal `#CDEBD9` / `#2F463A`; track `#B4D6C4` / `#37503F` | `Theme.Palette` |
| Increase Contrast | text, secondary, line and primary get stronger values; cards and buttons get an outline | `Theme.Palette` (`high:`), `surface(_:in:)`, `PillButtonStyle` |
| Android scheme | primaryContainer `#A6EFC8` / dark `#005234`, secondary `#4D6357`, tertiary `#8A5A00`, …; dynamic scheme when the setting is on | `ui/theme/Theme.kt` |
| Android shapes | Expressive scale 8/12/16/24/32; connected groups outer 28 / inner 6 / gap 2; stage 40; hero backdrop `MaterialShapes.SoftBurst` 148, About `Cookie9Sided` 112 | `DepotTokens`, `ui/components/Expressive.kt` |
| Spacing | xxs 2 · xs 4 · s 8 · m 12 · l 16 · xl 24 · xxl 32 | `Theme.Spacing` |
| Radii | joint 6 (where connected pieces meet), icon and row 12, grid tile 14, updates card and panel 18, tiles and cards 22, banner 26 | `Theme.Radius` |
| Sizes | icons 28 row · 46 grid · 90 banner (68 narrow) on a burst of 156 (116); panel 284, row 40, field 32, segment 30, buttons 26 / 34 / 38, banner 200, history 236, progress bar 10; window 1060 × 700, min 780 × 520 | `Theme.Size` |
| Fills | separator = `separatorColor`, QR tile white / ink black (sheets only) | `Theme.Fill` |
| Motion | standard 0.25 s smooth, quick 0.12 s | `Theme.Motion` |

## 4. Typography

Mac: system text styles; row names `.body` medium, versions `.callout` with tabular digits, card titles `.title2`
semibold. Four roles without a text style scale with the nearest one (`Theme.TextRole`): banner title 34 bold, **tile
value 28 bold**, reading text and large buttons 14. A long tile value shrinks (to 55 %) rather than being cut; release
notes never run wider than 620 pt. Android: Material 3 type scale.

## 5. Components

Mac (`macos/Sources/AppDepot/UI/`):

- `HomeView` — the window. `AppsPanel`: Sort and ⋯ in a glass capsule level with the window buttons, `SearchField`,
  `PlatformFilterBar` (two connected pills, ⌘1/⌘2), one-line notes (offline, what the last action came to), then
  `AppsList`: one focus stop, arrow keys through the card and both sections (`moveSelection`), Return = the row's button.
- `StageCard` — every pending update on green with Update all and its size ("Update · 13 MB" when only one,
  "Updating…" when nothing is left to start, `stageButton`). `stageSplit` keeps those apps out of the list below; while
  searching there is no card, and an update in the results keeps its Update button.
- `AppListRow` — icon, name, and what `rowEnd` says: version, state word, percentage or a red triangle. Under the pointer
  or the keyboard the end becomes a button (Open, Update, Send); Install is always there. `AppTile` is the same app in the
  three-column grid, with a mark on its icon when there is something to do.
- `ProductDetailView` — `DetailBanner` (`BurstShape`, badges, `StateChip`, `SplitButton` or `InstallProgressView` or the
  error in words with Try again), `DetailTiles` (`detailTiles`: Installed / Latest / Download with an update, Installed /
  Released / Size otherwise), `NotesCard`, `HistoryCard` (hidden when empty).
- `PillButtonStyle` — every button of the window: filled (the one thing to do), tonal (in a row), quiet (Open on the
  banner); three heights; `edge:` for the halves of a pair.
- `InfoButton` — the (i) beside a state: why App Depot leaves an app alone. The only explanation in the window.
- `SendToPhoneSheet` (QR + Copy link), `HistorySheet`, `MenuBarView`, Settings panes inside app-shell's `SettingsShell`.

Android (`android/app/.../ui/`), Material 3 Expressive:

- `UpdateStage` — hero card on Home with each pending update (icon, `0.9.2 → 0.9.3 · 57 MB`, its own
  wavy progress) and Update all ("Update · 57 MB" when only one); `stageSplit` (pure, `StageTest`) keeps
  those apps out of the list below. A row's rounded surface clips what is in it, so it reaches 8 dp past its text
  and progress bar: nothing may start at the edge of a rounded surface.
- `AppCard` (one link of a connected group, `groupPosition`), `AppGridCard` (extra-large tile),
  `ActionButton` (Expressive button shapes, cross-fades between Install/Update/Open), pill `StatusChip`.
- A name on Home is never cut. `AppCard` has its button beside the name while the widest word of any name in the list fits
  there (a name may wrap between words); with a large font all buttons of the section move below the text, to the end of
  the status line (chip and version then wrap to two lines beside it), or under it when even the chip leaves no room
  (`buttonPlace`, `CardFitTest`; measured by `rememberCardFit`).
  Gallery tiles get wider, so fewer columns. The tagline is what gives way: two lines, then "…".
- `DepotProgress` — `LinearWavyProgressIndicator`, determinate while downloading. Cancel (X icon button) sits at the
  end of its row until Android has the file; "Waiting for a connection…" keeps the bar where it was.
- Platform filter — connected toggle buttons, equal halves while both labels fit; with a large font the longer label gets
  the room it needs (`connectedWidths`, `StageTest`), then both wrap before the count ("This phone / · 5"). Never cut.
- Detail: soft-burst hero, `SplitButtonLayout` (Update / Install / Open + menu: Skip, Uninstall, Share,
  Release page), facts row (Installed · Latest · Download), What's New card, history as a connected list.
- History grouped by day (`historyDays`, `dayLabel`), Settings sections as connected groups with
  check-icon switches; `MediumFlexibleTopAppBar` on both.
- Install notification (`android/DownloadNotifier.kt`, model `core/DownloadNotice.kt`, `DownloadNoticeTest`):
  one per batch; Android 16+ = segmented `ProgressStyle` (a segment per app, the app's icon as the
  tracker) promoted as a Live Update with a "42%" chip; older = classic progress bar. Channel `installs`
  (default importance, silent). One action, Cancel ("Cancel all" for several). An app that waits for Android's
  confirmation leaves it and has its own "Finish installing X"; a failure nobody saw has "Couldn't install X".

## 6. Layout and density

Mac: the panel is 284 pt wide, 8 pt from the window's edges and from the detail; window 1060 × 700, at least 780 × 520.
Rows are 40 pt, the grid has three columns. Updates first, then "On this Mac", then "Other platforms". The detail
scrolls as one page whose last cards reach the bottom of the window. From 640 pt of detail width the history stands
beside What's new; narrower, it drops below and the banner's icon gets smaller.

Android lays out by **window width**, never by device (`ui/Panes.kt`, `PanesTest`), like the Mac app once
there is room:

| Window | Layout |
|---|---|
| under 600 dp | one pane, single-column list or grid, top app bar with search (every phone held upright) |
| 600–839 dp | the same pages, content centred: list ≤ 720 dp (`ListMax`), detail, Settings and History ≤ 640 dp (`ContentMax`) |
| from 840 dp | list pane 400–440 dp + detail pane, one hairline between them; Settings and History open in the detail pane |

- In panes the app shown is marked in the list (`secondaryContainer` card; `surface` in the stage), and its
  chip and buttons switch to fills that stay visible on it (`onTint`). Before a pick, the detail pane shows
  the first app of the list and keeps it. The app page has no back arrow there; Back leaves App Depot.
- One `NavHost` at one place in the tree serves every width (`ui/AppDepotRoot.kt`), so resizing, rotating
  and splitting keep the page, both scroll positions, the open search and running downloads.
- Wording follows the display: "This tablet · N", "On this tablet", "Not on this tablet" from sw 600 dp.
- Keyboard and mouse: Ctrl+F, Ctrl+R / F5, Ctrl+1 / Ctrl+2, Ctrl+, and Esc; a 3 dp primary ring on the
  focused card (`focusRing`); "Check for updates" in ⋮ from 600 dp, where pull-to-refresh needs a finger.

## 7. Depth, materials, glass

Mac: flat fills, no shadows. Glass in one place, the capsule with Sort and ⋯ on the panel. Corners are continuous and
concentric (updates card 18 = row 12 + 6). Android: see section 1.

## 8. Motion

Mac: an updated app leaves the card for the list, the selection moves, the progress bar fills, the banner swaps its
button for the bar. All of it goes through `.motion(_:)` (`Theme.Motion`), which is off with Reduce Motion. Nothing loops.

Android: `MotionScheme.expressive()` springs — button corners morph on press, list items animate in
and out (`animateItem`: an updated app leaves the stage), the stage resizes, the split button's chevron
turns, wavy progress. All motion carries meaning; nothing loops for decoration. Compose honours the
system "Remove animations" setting (animator duration scale), the single switch.

## 9. States

- Per app: Update available, Up to date, Skipped, Updates itself (Wisp), No release yet (DevKit),
  Not for Mac / Not on this phone (tablet), installing (progress), "Updating N other apps first" (self-update
  waits — App Depot always updates itself last).
- Offline: the cached list with one line under the filter; no list at all: the reason and Try again in the detail.
- Empty search: "No apps match “…”", with Search all apps when the filter hides some.
- Failed install: red triangle in the row, the reason and Try again in the banner.
- Unsafe install: "This app can't be installed safely yet."

## 10. Do's and don'ts

- Do keep every state as a tested pure mapping (`CardModel`, `HomeState`) and show it as a word.
- Do keep App Depot's own update last in every new install path (hub rule `app-depot.md`).
- Do load catalog icons from `.task` through `IconCache`, never in `body`.
- Don't add colour of its own beyond depot green; let app icons be the colour.
- Don't explain on screen: a sentence about why goes behind `InfoButton`.
- Don't write a hex value or an opacity in a Mac view; add a `Theme.Palette` token for both appearances.

**Allowed exceptions:**

- *`Color.white` / `Color.black`* for the QR code tile and modules (`Theme.Fill.qrTile/qrInk`):
  scanners need dark modules on a light ground in both appearances.

## 11. Render recipe

```bash
cd macos && swift build
APPDEPOT_SNAPSHOT=<dir> .build/debug/AppDepot
```

Renders every screen, light and dark, from a fixture catalog with made-up installed versions and history; installs,
launches and quits nothing. `APPDEPOT_SNAPSHOT_ONLY=home-busy,menubar` renders only names starting with one of these.
Files, each `-light/-dark`: `home-{updates,busy,failed,quiet,self,self-waiting,skipped,local-build,not-installed}`,
`home-{phone,grid,grid-marks,search,search-empty,offline-no-release,empty}`, `rows` (every way a row can
end), the smallest window
`home-{updates,busy,failed,phone}-min`, a large one `home-updates-wide`, Increase Contrast `home-updates-contrast`, `history`, `menubar`, `send-to-phone`,
`settings-{general,updates,about}`.

Android: build the debug APK in `android/` (Corretto 17), install the `.dev` build on the emulator
(`emulator-5554`), `adb shell cmd uimode night no|yes`, `adb exec-out screencap -p > <file>.png`.
Tablet: AVD `Tab_S10FE` (2304 × 1440). Widths by density: `wm density 360|320|288|240` = 1024, 1152, 1280,
1536 dp; upright `cmd window user-rotation lock 1`; split `wm shell splitscreen moveToSideStage <task> 1`,
then drag the divider; phone `wm size 1080x2400; wm density 420` (compare with the previous release: the
phone must not change).

## 12. Known gaps

- Android renders verified on the API 37.1 emulator on 2026-11-24 (Home list/grid, detail, Settings,
  History, light/dark, dynamic colour, the Live Update notification). The status-bar "42%" chip itself
  was not captured.
- Android wide windows verified on 2026-12-29 on that AVD (API 36): light, dark, 850–1536 dp, upright, split at
  a third, half and two thirds. Samsung's own One UI and DeX windows were not available to test.
- Mac snapshots are windows of an app that isn't active: the window buttons are grey and hover can't be shown
  (`rows` has the buttons of a hovered row). Increase Contrast is rendered with its outlines but not its stronger colours.
- Release notes that were wrapped by hand in plain paragraphs (Wisp's "Install") keep their line breaks (`parseReleaseNotes`,
  the same on Android and the website).
