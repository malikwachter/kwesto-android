# Development

Kotlin, Jetpack Compose for the native screens, a WebView for the game. No server code here:
the app talks to a Kwesto server like the browser does.

## Build it locally

You need JDK 21 and the Android SDK (Android Studio brings both).

```bash
./gradlew assembleDebug           # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest       # unit tests
./gradlew lintDebug               # Android lint
./gradlew connectedDebugAndroidTest   # device tests, with an emulator running (see "Device tests")
```

Or open the folder in Android Studio and press Run.

The debug build is called "Kwesto" too, but has its own app id (`de.kwesto.debug`): it installs
next to the release app. It also accepts plain HTTP, for a local test server:

```bash
# in the server's folder
KW_PASSWORD=test KW_COOKIE_SECURE=0 python3 app/server.py
```

In the Android emulator the computer is `http://10.0.2.2:8080`; on a phone in the same network,
use the computer's address. Release builds only accept HTTPS.

## How it fits together

In short:

```
Native login ──POST /api/login──► Kwesto server
     │ cookie into the WebView's cookie store
     ▼
WebView ──► the server's page (the whole game)
     └─ small bridge: logged out, page color, file export ──► the app
```

And the app's own parts:

```
GameActivity ──► AppViewModel ──► Screen.Login ──► LoginScreen (Compose)
                     │                              │ KwestoServer: /api/logged-in, /api/login
                     │                              ▼
                     └──────────► Screen.Game ──► GameScreen (WebView with the server's page)
                                                    └ PAGE_SCRIPT ⇄ bridge "KwestoApp"
```

The login is the server's own cookie (`kw_session`, HttpOnly, Secure). The native login gets it
with `POST /api/login` and puts it into the WebView's cookie store; from then on the page uses it
like in a browser. The app stores the server's address and the name, never the password. Several
accounts: see "Several accounts" below.

Native login and WebView send the same User-Agent (the WebView's, plus `KwestoAndroid/<version> (<model>)`, built by `appAgentMark()` in `data/KwestoServer.kt`),
so the server lists them as one device in ⚙, named after the model ("Kwesto App · Pixel 8"; older servers: "Kwesto App · Android").

## Files

| File | What's inside | Change it for … |
|---|---|---|
| `app/src/main/kotlin/de/kwesto/GameActivity.kt` | the one activity, picks the screen | – |
| `…/AppViewModel.kt` | state of the app: starting, login (two steps), game; logging in and out | login flow |
| `…/data/ServerAddress.kt` | turns a typed address into an origin, finds the login cookie | address rules |
| `…/data/KwestoServer.kt` | the server calls the app makes itself: check, login, sign-up, reminders | new native calls |
| `…/data/Settings.kt` | what the app remembers for this phone, whoever plays (list of accounts, app lock, icon), in DataStore; the active account's `AccountSettings` | new settings of the phone |
| `…/data/AccountSettings.kt` | what it remembers for one account, one file each (reminders, waiting ticks and taps, backup folder, scheme) | new things that belong to an account |
| `…/data/Accounts.kt`, `TakeOver.kt` | the list of accounts and its rules; the one account of an app before v0.9 moves into its own file | – |
| `…/data/AccountPicture.kt` | the page's account picture, worked out from the name like its `account.js` | the server changes its pictures |
| `…/ui/accounts/` | the account switcher, the picture and the animation while switching | – |
| `…/ui/web/WebProfiles.kt` | each account's own storage in the WebView | – |
| `…/ui/theme/Theme.kt` | the server's colors per scheme (`SchemeColors`, values from `style.css`), each with its shape (`SchemeShape`: standard, Rubin, Verlies, Arcade, Handheld, Siegel, Kohle) and fonts | look |
| `…/data/Scheme.kt` | the scheme ids and the fallback (Glut) | look |
| `…/ui/theme/Pixel.kt` | pixel parts: card (`pixelFrame`) and button drawn in the scheme's shape like the page's `html[data-theme]` rules, link, hero, eye; pixel art in four tones for Handheld (`toTones`, like `sprites.js`) | new pixel parts |
| `…/ui/start/StartHero.kt`, `…/data/StartScreen.kt` | the start screen: the hopping hero, the start theme per scheme; its steps and times | how it hops |
| `res/values/start.xml`, `res/drawable/ic_start_hero*.xml`, `start_window.xml` | Android's own part of the start: colors, themes, the hero standing still; the first two made by `tools/icon.py` | – |
| `…/ui/login/LoginScreen.kt` | the native login | login look |
| `…/ui/login/LoginHero.kt` | the hero above it: walks while waiting, shakes after a no, hops after a yes (steps in `StartScreen.kt`) | how it moves |
| `…/data/AppLock.kt` | app lock rules: the "lock again after" choices, when it locks again, what the page gets | the choices, default time |
| `…/ui/lock/AppLockGate.kt` | app lock while the app runs: locked or not, the page's switch, Android's unlock dialog (`Unlocker`) | – |
| `…/ui/lock/LockScreen.kt` | the lock screen over the game | lock screen look |
| `…/ui/web/GameScreen.kt` | the WebView: settings, links, file picker, export, back button | browser behavior |
| `…/ui/web/Bridge.kt` | the page's messages to the app (one `when` over `type`, table below) and what they may change on the screen (`BridgeHost`) | a new bridge message |
| `…/ui/web/Reconnect.kt` | pull to refresh around the WebView, finding the server again while offline | when the page reloads |
| `…/ui/web/PetRefresh.kt`, `…/data/PullPet.kt` | the pet that hangs from the upper edge while pulling and loading; its steps, faces and pictures | how it moves |
| `…/ui/web/PageScript.kt` | the script put into the page and what it reports to the app | new bridge messages |
| `…/data/Offline.kt` | offline: whether an answer is Kwesto's own or a proxy's (`noServer`), the page's "reach" message, how often to ask the server again (`OfflineRetries`), the bar's "as of" time | retry timing, what counts as "no server" |
| `…/ui/web/OfflineBar.kt` | the slim bars above the game: offline (red), back online (turns green), pause day (gold) | look of the bars |
| `…/data/CheckQueue.kt` | offline ticks: which game day it is offline (the app counts the day change on), when a tick may wait, which days the server doesn't take yet, the queue as text, the page's answer | the waiting rules |
| `…/reminders/CheckQueueing.kt` | offline ticks and habit taps: keeping, sending (WorkManager once there is a network), the answers for the page | – |
| `…/data/FolderBackup.kt` | folder backup rules: file name per game day, which of the app's own files go (7 newest stay), reading the export answer, what the page gets | the backup rules |
| `…/backup/FolderBackups.kt` | folder backup: the picked folder (SAF, lasting permission), one backup (export, write, clean up), once a day (WorkManager) | – |
| `…/data/AppChangelog.kt` | the release notes in the APK, which ones are new, `globalThis.kwestoApp` | – |
| `…/LocalNetwork.kt` | Android 17's local network permission | – |
| `…/CrashCatcher.kt` | catches crashes (app and WebView), writes the report | – |
| `…/data/CrashReport.kt` | what a crash report says, the file it is kept in, the WebView's restart limit | report content |
| `…/ui/crash/CrashDialog.kt` | "Kwesto crashed": show or share the report | – |
| `…/data/KeepAwake.kt` | how long the screen stays on during a battle | the time |
| `…/data/Jump.kt` | shortcuts and shared text as a jump into the page (`/#go=…`) | how shared text is split |
| `…/data/Capabilities.kt` | the answer to the page's `capabilities` (permissions, widgets), when "Change" shows Android's dialog | what ⚙ "App" gets |
| `…/AppCapabilities.kt` | reads the permissions and placed widgets, asks the launcher to pin a widget | a new widget |
| `…/AppShortcuts.kt` | the icon's shortcuts, the share target and the tile on/off, which intent asks for which jump | new shortcuts |
| `…/NewQuestTile.kt` | the Quick Settings tile "New quest" | – |
| `…/AppIcon.kt` | the app icon in the scheme's color: one launcher entry per icon, which one is on | a new scheme |
| `…/data/Signup.kt` | the server's rules for a new account | if the server's rules change |
| `…/ui/web/SessionCookie.kt` | the login cookie in the WebView's store, the User-Agent | – |
| `…/data/Reminders.kt` | reminders: reading the server's answer, the next alarm, what to show when it goes off, "later" | when a reminder shows |
| `…/data/Sticky.kt` | the lasting list "right now" (`Sticky`, `StickyItem`, `DayDone`): reading it, `viewOf`, its wake-ups, the day bar | what the lasting display shows when |
| `…/data/Reports.kt` | battle report and week review: what the app reads from `last_auto_battle.report` and from a review's `info` | a new number in either |
| `…/data/Time.kt` | `MINUTE_MS`, `HOUR_MS`, `DAY_MS`: lengths of time in one place | never write them out again |
| `…/reminders/Reminding.kt` | reminders: asking every few hours (WorkManager), the one alarm, start and stop | timing |
| `…/reminders/Notifications.kt` | reminders: channels in groups, showing a reminder with its buttons, lock screen version, Android's settings | new kinds |
| `…/reminders/ReminderTexts.kt` | the words of each reminder kind (`ReminderTexts`) and the calendar's names | wording order |
| `…/reminders/Notices.kt` | one-off notices: new badges, goal reward, encounter (with the encounters' names) | a new notice |
| `…/reminders/StickyNotification.kt` | the lasting display "right now": its lines, celebration, day bar (Android 16) or list, status bar chip | wording, colors of the bar |
| `…/reminders/ReminderWorker.kt`, `ReminderReceiver.kt` | reminders: the background job, the alarm, the "done" button and the phone's restart | – |
| `…/data/RightNow.kt` | the window "right now": when it opens, groups, row times and stripes, the XP badge | what a row shows |
| `…/reminders/RightNowActivity.kt` | the window "right now": list to check off, celebration | look of the window |
| `…/data/HomeWidget.kt` | the home screen widget "right now": what it shows (`homeState`), its lines, the header's count | when it shows what |
| `…/widget/RightNowWidget.kt` | the home screen widget (Glance): list to check off, celebration, its receiver and tap actions | look of the widget |
| `res/xml/right_now_widget.xml` | the widget's size and description for the launcher | first size |
| `…/widget/WidgetLook.kt` | what the widgets share: the window in the scheme's shape, text style, "open the game", bars, pixel pictures, the logged-out state | – |
| `…/data/HeroWidget.kt` | the home screen widget "hero": reading `hero`, which look for which size, its setting, bars | sizes (`HERO_*`) |
| `…/widget/HeroWidget.kt` | the widget "hero" (Glance): its three looks, pixel pictures as bitmaps, its receiver | look of the widget |
| `…/widget/HeroWidgetSettings.kt` | the widget "hero"'s settings when placing or holding it: pet or hero | – |
| `res/xml/hero_widget.xml` | the widget "hero"'s size, settings window and description for the launcher | first size |
| `…/ui/theme/Sprites.kt` | pixel pictures copied from the server's `sprites.js` (hero, egg, bowl, items), which picture has which colors (`spritePalette`), colors of a sad pet | – |
| `…/ui/theme/Creatures.kt` | the pets (awake, lonely `_low`, overjoyed `_joy`, closed eyes; each also as a baby and as an old master) and the bosses (with what they leave lying around), each with its own colors, copied from the server's `creatures.js` | a new pet or boss |
| `…/ui/theme/GameSprites.kt` | the encounters, copied from `sprites.js`, with the visiting people's colors | a new encounter |
| `…/data/PetWidget.kt` | the widget "pet": its mood by the clock and the XP, when it changes, how it moves (`petMotion`) | sleeping hours, how long it is pleased |
| `…/ui/theme/PetScene.kt` | the widget "pet"'s pictures: meadow, hearts, "z z", rain cloud | how much room is around the pet (`PET_*`) |
| `…/widget/PetWidget.kt` | the widget "pet" (Glance): drawing, the hop, its receiver, the redraw by the clock | look of the widget |
| `res/xml/pet_widget.xml`, `res/layout/pet_*.xml` | the widget "pet"'s size and description; the ViewFlipper with its moving picture | first size |
| `…/data/StageWidget.kt` | the widget "Pet & boss": what the stage shows (`stageNow`), where the border, the pet and the sun stand, its sizes | measures (`STAGE_*`) |
| `…/ui/theme/StageScene.kt` | the stage as a picture, like `stage.js` on the server: colors by care and season, plants, special days, the writing | a change of the page's stage |
| `…/ui/theme/ArenaScene.kt` | the box in the widget "Boss & Begegnung", from the stage's parts: the boss's night, your land, the waving flag | look of that box |
| `…/ui/theme/StageSprites.kt` | the stage's pixel pictures, copied from `sprites.js` (`st_…`) | – |
| `…/widget/StageWidget.kt` | the widget "Pet & boss" (Glance): the picture, the moving pet on it, the three places to tap, its receiver | – |
| `res/xml/stage_widget.xml` | the widget "Pet & boss"'s size and description for the launcher | first size |
| `…/data/BossWidget.kt` | the widget "Boss & Begegnung": reading `boss`, its pictures, the countdown, days until the encounter leaves | – |
| `…/widget/BossWidget.kt` | the widget "Boss & Begegnung" (Glance): its three looks, its receiver | look of the widget |
| `res/xml/boss_widget.xml` | the widget "Boss & Begegnung"'s size and description for the launcher | first size |
| `…/data/StreakWidget.kt` | the tile "Streak": reading `streak`, what it shows (`streakNow`), when the flame flares up | from when on it has words (`STREAK_WIDE_MIN_WIDTH`) |
| `…/widget/StreakWidget.kt` | the tile "Streak" (Glance): drawing, the flare, its receiver | look of the tile |
| `res/xml/streak_widget.xml` | the tile "Streak"'s size and description for the launcher | first size |
| `…/data/ProjectWidget.kt` | the widget "Project": reading `projects`, which one shows (`projectOf`), the days left (`projectShown`), where each brick and today's arrow stand (`wallOf`) | when it gets narrow (`PROJECT_WIDE_MIN_WIDTH`) |
| `…/ui/theme/WallScene.kt` | that wall as a picture, like `siege.js` on the server | a change of the page's wall |
| `…/widget/ProjectWidget.kt` | the widget "Project" (Glance): drawing, the tap with the hammer, its receiver | look of the widget |
| `…/widget/ProjectWidgetSettings.kt` | its choice of a project when placing or holding it | – |
| `res/xml/project_widget.xml` | the widget "Project"'s size, choice window and description for the launcher | first size |
| `…/data/HabitWidget.kt` | the habit widgets: reading `habits`, the week line, which habits a widget shows, a tap's badge, the waiting taps, a refused tap's note, a replaced game | – |
| `…/widget/HabitWidget.kt` | the widgets "habits" (list) and "one habit" (one button), Glance: drawing, receivers | look of the widgets |
| `…/widget/HabitTaps.kt` | what both habit widgets share: one tap and its ↶, the marks kept for a moment, the two button actions | how long ↶ stays (`UNDO_MS`) |
| `…/widget/HabitWidgetSettings.kt` | a habit widget's choice of habits when placing or holding it | – |
| `res/xml/habit_list_widget.xml`, `habit_button_widget.xml` | the habit widgets' sizes, choice window and description for the launcher | first size |
| `…/ui/theme/Seals.kt` | the badges' wax seals copied from `sprites.js` (frame, crown, ribbons, tier colors, a symbol per badge) | a new badge |
| `…/ui/theme/PixelBitmap.kt` | a pixel picture painted into a bitmap (widget, notification, shared picture) | – |
| `…/data/BadgeNews.kt` | new badges not heard of yet: reading `badges`, the seal a summary shows | – |
| `…/data/GoalReward.kt` | the reward saved for: reading `goal`, when "enough gold" is told | when it is told again |
| `…/data/Encounter.kt` | the waiting random encounter: reading `encounter`, when it is told and removed | when it is told |
| `…/data/PauseDay.kt` | is today a pause day: the gold bar and the hero widget's tag | – |
| `…/data/Phase.kt` | rest or boost time: reading `phase`, the days left | – |
| `…/data/Calendar.kt` | today's calendar: reading `calendar`, what the morning notification names | which calendar words show |
| `…/share/BadgeShare.kt` | a badge as a picture: its name, the seal, the card to share (always Glut), Android's share sheet | look of the card, a new badge's name |
| `…/share/TextShare.kt` | text from the page (a project's tasks) into Android's share sheet | – |
| `res/xml/share_paths.xml` | the only folder the `FileProvider` hands to other apps (the shared picture in the cache) | – |
| `…/reminders/LaterActivity.kt` | reminders: the "later" button's small window | the choices (`LATER_MINUTES` in `data/Reminders.kt`) |
| `…/ui/web/ExactAlarmDialog.kt` | reminders: asks once for "Alarms & reminders" (exact alarms) | – |
| `app/src/main/res/values*/strings.xml` | **all visible texts**, English and German | wording, new languages |
| `app/src/androidTest/` | device tests: `DeviceTest.kt` (what all of them need), `WidgetHostTest.kt` (the same for widgets), `PracticeServer.kt` (the stand-in server), one file per topic | a screen, notification or widget changes |
| `tools/icon.py` | makes from the pixel hero: the launcher icon (usual and one per scheme), the small symbols (notifications, the tile "New quest"), the start screen's hero and its themes (colors read from `Theme.kt`) | change one of them, or a scheme's background |
| `docs/img/` | the README's pictures: one per key feature, and `screens.png`, three phones side by side. For now only its middle phone is a screenshot (the demo game); the home screen and the notifications are drawn after the app, with its own texts and colors. Three real screenshots in `fastlane/…/phoneScreenshots/` replace it, with the same command. Made by the server repository's `tools/readme_images.js`, because the sprites live there. Run in the server's folder: `deno run --allow-read --allow-write tools/readme_images.js --app ../kwesto-android` | never by hand |
| `README.md`, `docs/features.md` | the README is the short front page (six key features, install); every feature has its line in `docs/features.md` | a new feature: `docs/features.md`; the README only if it changes one of the six |
| `gradle/libs.versions.toml` | all versions of libraries and plugins | updates |
| `.github/workflows/` | tests on every push, release on every version tag or by hand | CI and releases |

## Device tests

`app/src/androidTest/` presses the real buttons of the debug app on an emulator and reads its real
screen: the login and "back", the app lock, notifications (daily, battle report, week review) and the
widgets, with the habit taps that wait for a server. A small server inside the test (`PracticeServer.kt`) answers the app, so no Kwesto server is needed.

- **Emulator only.** The tests log the debug app out, change its settings, and the app lock test sets
  the screen lock PIN 1234 and removes it again. On a phone they stop before touching anything.
- The widget tests play the launcher themselves (Android's `AppWidgetHost`), your home screen stays as it is.
- The test libraries (AndroidX Test, UI Automator) are only in the test APK, never in the app.
- The workflow on GitHub only builds the device tests, so they keep compiling; it does not run them.

## The bridge between page and app

`PAGE_SCRIPT` is put into the server's page after it loaded. It only watches and reports; it
changes nothing in the game. It talks to the app through `KwestoApp`
(`WebViewCompat.addWebMessageListener`), which only the server's own origin can reach:

| Message | When | The app … |
|---|---|---|
| `logged-out` | the page's own login form shows, or its "Log out" found no server | clears the cookie, forgets the account's things on the phone (reminders, waiting ticks, newest game day, the page's stored state), shows the native login. A login still good is ended at the server too (`POST /api/logout`, best effort, nothing waits for it). The account stays in the switcher, which opens if there are others. Another name typed at that login takes its place |
| `app-accounts` | ⚙ "App" → "Accounts" (server 0.15+) | opens the app's account switcher |
| `theme-color` | the page's color scheme changes | colors the area behind the system bars |
| `scheme` | the page shows or changes its color scheme (`html[data-theme]`, e.g. `glut`; also on older servers, nothing without the attribute) | colors its own screens in it and keeps it for the screens before the sign-in (`Settings.saveScheme`); unknown ids become Glut (`schemeOrDefault`) |
| `download` | the page saves a file (the game export) | asks where to save it |
| `app-news-seen` | the page's "New in …" popup with the app's news was closed | remembers them as seen |
| `app-about` | "About the app" was tapped in ⚙, next to the app's version | shows the About screen |
| `keep-awake` | a battle opened or a turn was played (`on: true`), the battle closed (`on: false`) | keeps the screen on for 2 minutes after the last one (`data/KeepAwake.kt`), only while the app is in front |
| `battle` | a fight begins (`on: true`), or is over with its result card closed (`on: false`; server 0.15+), only changes | hides the status and navigation bar meanwhile; a swipe from the edge shows them for a moment. A new page never says that no fight runs, so every page load counts as `on: false`. Not under the app lock or the error card |
| `jumps` | the page loaded: its `globalThis.kwestoJumps`, an empty list for an older server | offers the shortcuts and the share targets "Kwesto" (`new`) and "Kwesto idea" (`idea`, server 0.15+) for those only |
| `changed` | the page saved something (a successful POST to `/api/…`; the script wraps `fetch`, at most one message per 2 s) | asks for the reminders again soon |
| `app-notifications` | "Advanced" in ⚙'s notifications was tapped (only shown with `reminders: true`) | opens Android's notification settings for Kwesto (permission, every channel) |
| `capabilities` | the page loads or becomes visible (server 0.9+) | answers with `globalThis.kwestoAppCapabilities?.({notify, exact, widgets, backup, lock, icon})` (`data/Capabilities.kt`); also unasked on `ON_RESUME` and when a widget is placed or removed (the widgets' receivers, `AppCapabilities.widgetsChanged`) |
| `app-permission` | "Change" in ⚙ "App": `which` = `notify` or `exact` | `notify`: Android's dialog while it may still show (never asked, or refused once), else Android's notification settings (also to turn it off); `exact`: Android's page "Alarms & reminders" |
| `app-widget` | "Add" under a widget in ⚙ "App": `key` = `right_now`, `hero`, `boss`, `habits`, `habit`, `pet`, `stage`, `streak` or `project` | asks the launcher to pin it (`requestPinAppWidget`); unknown keys do nothing |
| `app-backup` | ⚙ "App" → "Backup to folder" (server 0.11+): `do` = `folder` ("Choose folder", "Change") or `off` | `folder`: Android's folder picker, then the first backup at once; `off`: no more backups, the permission is given back, the files stay. Both answer with new capabilities |
| `app-lock` | ⚙ "App" → "App lock" (server 0.12+): `on` = true/false, or `after` = seconds (0, 60, 300, 1800) | on: Android's unlock dialog once, only then on (cancelled: stays off); off: at once. Answers with new capabilities |
| `app-icon` | ⚙ "App" → "Icon in your colors" (server 0.14+): `on` = true/false | keeps it on this phone, answers with new capabilities; the icon changes when the app is left (`AppIcon.kt`) |
| `reach` | a call to `/api/…` failed without an answer, or got one the service worker kept (server 0.10+, header `X-Kwesto-Stored`), or one a proxy gave in Kwesto's place (see below) (`ok: false`, `since` = last answer or when it was stored), or got one again (`ok: true`); only changes | shows the offline bar, asks the server again (3 s, doubling, at most every minute, only in front); once it answers, reloads the page, or with a popup open only lets the page ask again (`globalThis.__kwestoCovered()`). Pulling down or "Try again" while offline asks the server first, never reloads into an error page. A page that didn't load, or loaded (service worker) but never got an answer, is hidden behind the card with "Try again" and "Log out" (forgets the login, the waiting ticks, the newest game day seen and the page's stored game state, no server needed). With the stored state (server 0.10+) a cold start without network shows the last game, ticks wait. Such a start can fail once (WebView's error page) before the service worker brings the page: any `reach` message clears that failed load |
| `no-game` | the page at `/` has neither `#app` nor `#login` (every server version has both): a proxy's error page, also one an older service worker kept. The rest of the script doesn't run there | like a page that didn't load: the card, and asking the server again |
| `pull` | at each touch: may pulling down reload the page here (`ok`; not in a popup, menu, the battle or a scrolled box) | lets the pull-to-refresh (`SwipeRefreshLayout` around the WebView) start or not |
| `pet` | at a touch: `hero` = what `globalThis.kwestoPet()` returns (server 0.16+), `pet` and `egg` as in `/api/widget`'s `hero`; only changes | the pet that hangs from the edge while pulling. An older server: the pet of the last answer for a widget, else a paw |
| `queue-check` | a tick in the page found no server (server 0.10+, only with `offline_queue: true`): `id`, `day` = the page's game day | keeps it if `day` is the game day now (`data/CheckQueue.kt`) and not before the newest game day seen (the server's, a waiting tick's, or one the app counted on to itself at an alarm, a page load or a tick: `Settings.countDayNow`; a live answer's day always replaces it, also a later one: the server's clock may have been ahead; a guard against a clock set back by mistake, the server takes late ticks up to 3 days, for an outage day 7) and sends it later with `"queued": true` (WorkManager once there is a network, and at once whenever the page or the reminders reach the server again); answers `globalThis.kwestoQueueDone({id, day, ok, error, params})` once sent, or at once if it can't wait; after every page load it hands today's ticks still waiting to `globalThis.kwestoQueueWaiting([{id, day}])` (server 4d2249d), so their marks survive a reopen |
| `open` | a popup, the ☰ menu or the battle is open or not (server 0.10+, with `globalThis.kwestoBack`), or ⚙ can go one step back (server 0.13+, `kwestoCanGoBack()`, asked again at the page's event `kwestoback`) | back calls `kwestoBack()` first (closes the topmost, or one step back in ⚙), with nothing open Android's own back with its preview |
| `shown` | the page has drawn the game for the first time (its frame `#app` starts hidden, in every server version) | the start screen goes (`ui/start/StartHero.kt`) |
| `share-badge` | "Share" under a badge in the hero's page (only shown with `share_badge: true`): `key`, `step`, `tier`, `day` | draws the card and opens Android's share sheet (`share/BadgeShare.kt`) |
| `share-text` | "Share" at a project's tasks as text (server 0.15+, only shown with `share_text: true`): `title`, `text` (under 100,000 characters) | opens Android's share sheet with it (`share/TextShare.kt`) |

The other way round, before the page's scripts run, the app puts `globalThis.kwestoApp` into the
page (`addDocumentStartJavaScript`): its version, the release notes not seen on this phone yet
(`news`) and all of them (`changes`). A server that knows the app shows them in its own popup.
`vibrate: true` says the app has the `VIBRATE` permission: the page's own `navigator.vibrate()`
then works in the WebView (patterns for boss hit, critical hit and level-up, a switch in the
page's ⚙). The patterns and the switch are the server's; an older server just doesn't use them.
`reminders: true` says the app sends reminders: the page then shows "Advanced" in its ⚙.
`promote: true` (Android 16+ only) shows the switch "highlight in the status bar" there.
`share_badge: true` shows "Share" under a badge (server 0.9+).
`share_text: true` shows "Share" at a project's tasks as text (server 0.15+).
`offline_queue: true` lets the page hand ticks without network to the app (`queue-check`, server 0.10+).

**A proxy in Kwesto's place:** while Kwesto restarts (an update), the reverse proxy in front of it goes on answering:
502, 503, 504, or a 404 page of its own. That counts as "no server": offline bar or card instead of the proxy's page,
ticks and taps wait. The rule is `noServer` in `data/Offline.kt`, once more in `PAGE_SCRIPT` for the page's calls: a 200
without JSON, or a 404 or 5xx without Kwesto's error key (`{"error": "error.…"}`), didn't come from Kwesto. It needs
nothing new from the server, so it works with every version. Other refusals (a proxy's 401 or 413) are none of that.
At the login a 5xx says "can't be reached (HTTP 502)", not "no Kwesto server at this address".

**A server that can't save** (its disk is full, 0.16+) answers every POST with 500 `error.disk_full` or `error.cant_save`,
while everything can still be read. That is Kwesto's own answer, so no offline bar. Nothing of the call was saved: ticks and
taps from the widgets and notifications wait like without a server (`cantSave` in `data/KwestoServer.kt`).

**A slow server:** from 0.16 on a starting page gets its stored copy after 5 seconds without an answer, which counts as
offline. The app then finds the server and loads the page again. `OfflineRetries` keeps counting if that didn't last a
minute, so a slow server doesn't reload the page every few seconds.

**A bad certificate** (run out while playing, for example) looks like "offline" to the page. Pulling down or "Try again"
asks the server itself and then shows the login's text about it (`CertificateDialog` in `ui/web/Reconnect.kt`); the tries
in the background stay silent. `badCertificate` in `data/KwestoServer.kt` tells it from a connection that only broke off,
also at the login.

New app features that show in the page should go the same way: the page asks what the app can do
and draws its own parts, the app answers through the bridge.

## Several accounts

Up to 6 accounts (`ACCOUNTS_MAX`) on any mix of servers, also several on one server. One is active: the game, widgets, reminders, offline ticks and the backup are its. The others wait with everything they have; a waiting tick is sent when its account plays again (the server takes it up to 3 days later).

- **On the phone:** `settings` holds what belongs to the phone and the list (`accounts`), `account-<id>` what belongs to one account. Ids are never given out twice. Whoever starts something for an account gets its `AccountSettings` once (`Settings.active()`) and keeps it to the end, so a job that is overtaken by a switch still writes to the right file. What it wants to show goes through `Reminding.ifActive`, which takes turns with `Reminding.switchTo`. Rows of the widgets and buttons of the notifications carry their account's id; a tap that comes after the switch does nothing. A damaged file starts empty (`startEmpty` in `data/Settings.kt`) instead of crashing the app at every start: without the phone's file the app asks for the login again, without an account's file its waiting ticks and its backup folder are gone.
- **In the WebView:** a profile per account (`WebProfiles.kt`, androidx.webkit `MULTI_PROFILE`): own cookies, own page storage, own offline copy. Nothing is swapped or cleared when switching. The first account uses the default profile. A WebView without profiles: no `accounts` in the capabilities, so no row in ⚙, and there is one account as before. Profiles of removed accounts are emptied at once and deleted at the next start (one in use can't be deleted).
- **The way there:** the app sends `"accounts": {"count", "max"}` in the capabilities; the page shows a row and sends `app-accounts`. The page never gets the other accounts' names or servers.
- **Logging out** keeps the account in the list ("Log in again"), its waiting ticks go. Removing (long press) deletes everything of it on this phone; its login is ended at the server too. Without a network it stays in the server's device list until it runs out.
- **Update from before v0.9:** `takeOver()` copies the old values into `account-1`, writes the list last and deletes the old values at the next start. Interrupted, it starts again.
- The app lock also covers the login as soon as there are other accounts behind it.

## Start screen

One picture in two parts (draft S1, decided 2026-12-23), so nothing jumps between them:

- **Android's part**, before the app runs: the hero standing still, 6 dp per pixel, in the middle. From
  Android 12 on it is the system's start screen on the scheme's background: the app hands over a theme of
  `res/values/start.xml` (`useStartScheme`), Android remembers it for the next start. Up to Android 11 it is
  the window's background (`start_window.xml`), always Glut: there is no way to change it before the app runs.
  It stays until the saved scheme has been read (`GameActivity.waitForScheme`), some milliseconds.
- **The app's part** (`StartHero`) draws the same at the same place and lets the hero hop after 0.4 s, until
  the page says `shown`, the server can't be reached or the page didn't load. It never makes the start longer.
  A page that loads but never says `shown` gets 5 s. With Android's animations off the hero stands still.
  Under the app lock the lock screen shows instead.

**Right after a login** the hero is already there: it hops twice where it stood above the card (`ArrivedHero`), and
again after a rest, until the page says `shown`. If a keyboard had pushed it out of sight, the start screen shows as always.

After a change of a scheme's `night` or of the hero: `python3 tools/icon.py` (`StartHeroTest` notices a
forgotten color).

## Pull to refresh and waiting at the login

Drafts P2 and W2, decided 2026-12-26. Both move in visible steps of 90 ms and stand still with Android's animations off.

- **Pull to refresh:** `PetRefreshLayout` is Android's `SwipeRefreshLayout`. Its round circle can't be exchanged, so it stays
  and does the work, but nobody sees it (`alpha` 0): the pet is drawn as far out as the circle has come. Its happy face says
  "let go now". A lonely or sad pet has none. Without a pet the egg hangs there, before the first one the paw.
- **Waiting at the login:** the hero walks on the spot, the ground moves along. The card keeps its height. TalkBack hears of
  it as of a progress bar (`progressSemantics`). Any error after waiting makes the hero shake, a yes makes it hop.

## App icon in the scheme's color (switch needs a server from v0.14)

Off at first (draft I2 with W3, decided 2026-12-23): the switch "Icon in your colors" in the page's ⚙ → App sends `app-icon`.

- **How:** an icon can't be repainted. The manifest has 13 launcher entries (`activity-alias` of `GameActivity`),
  the usual one and one per scheme, and exactly one is on (`AppIcon.show`). It is switched when the app is
  left, not under the player's fingers, and `DONT_KILL_APP` keeps the running game.
- **Names are forever:** the usual entry is called `.MainActivity`, as before v0.8, so an update leaves the
  icon on the home screen alone. An entry renamed or removed would leave whoever has it switched on without any icon.
- **Launchers** may drop or move the icon when it changes, that is why there is a switch.
- **Shortcuts** hang on the entry: they are made anew after a change, with the new icon.
- Its colors are the scheme's `panelLight`, for Handheld `night`: `python3 tools/icon.py` after a change
  (`AppIconTest` notices a forgotten one). A new scheme needs its entry in the manifest and in `SCHEME_ICONS`.

## Shortcuts and sharing (needs a server from v0.8)

The page knows jumps behind the `#` of its address: `/#go=new&title=…&note=…` opens the quest
form filled in, `/#go=idea&title=…&note=…` the same for an idea (server 0.15+), `/#go=today` the quest list, `/#go=battle` the battle. The `#` part never goes to
the server, so shared text isn't in its log. The app:

- makes dynamic shortcuts on the icon (long press) for the jumps the page reported (`jumps`). An
  older server reports none: no shortcuts, and the share target (`.ShareTarget`, an
  `activity-alias` of `GameActivity`, off in the manifest) stays off.
- offers a Quick Settings tile "New quest" (`NewQuestTile.kt`, a `TileService`, off in the manifest
  like the share target and switched with it): a tap opens `/#go=new`, on the lock screen only after
  unlocking. Android 14+ needs a `PendingIntent` for that. Its icon is a scroll with a plus (`ic_new_quest`).
- turns text shared from another app (`ACTION_SEND`, `text/plain`) into a new quest: the subject
  is the title and the text the note; without a subject the first line is the title
  (`data/Jump.kt`). Only filled in: the player taps "Create", or closes the form (it asks first).
- the same with "Kwesto idea" in the share sheet (`.IdeaTarget`, a second alias, on once the page lists `idea`): the
  intent keeps the name that was picked (`AppShortcuts.jumpOf`), and the text goes to `#go=idea`.
- keeps the jump through the login (`AppViewModel.jump`). A running page gets it as a new
  `location.hash` (no reload, nothing typed is lost); `GameActivity` is `singleTask`, so a share
  comes to the running app (`onNewIntent`) instead of starting a second one.

## Reminders (needs a server from v0.8)

Without Google: no push. The app asks the server itself and plans on the phone. The server works out
every time (`GET /api/widget`, `game.reminders()` there: day change, battle deadline, pause days,
the switches per kind in its ⚙); the app knows no game rule.

- **Asking:** WorkManager every 3 hours, only with a network, also when the app is closed
  (`Reminding.start`, when the game shows), and once soon whenever the page saved something
  (bridge message `changed`) or the player leaves or opens the app (`Reminding.soon`: a daily's
  new time counts at once). The answer is kept in DataStore
  (`Settings.saveReminders`): only on the phone, `allowBackup` is off.
- **One alarm** for the next time (`nextAlarm`). With "Alarms & reminders" allowed
  (`SCHEDULE_EXACT_ALARM`, Android 12+; before that every app may) an exact one
  (`setExactAndAllowWhileIdle`), on time even in deep sleep. Without it `setWindow` with 10 minutes,
  which deep sleep may delay. Not `setAndAllowWhileIdle`: inexact alarms may wait up to 3/4 of the
  time until them, hours for a reminder planned in the morning.
  Each entry's time is "when the answer came + `in`", so the phone's time zone and the server's
  time travel (dev mode) don't matter.
- **When it goes off** (`ReminderReceiver`, `Reminding.alarm`): ask again (6 s at most) and show only
  what the new answer still has (`dueNow`): the server keeps times of the last 15 minutes for that.
  A quest done meanwhile reminds no more. Offline the kept answer counts; older than 15 minutes
  nothing shows. "Battle result" shows only for a new auto battle of that day (the app remembers the
  newest event id; the first answer ever only remembers it).
  With `last_auto_battle.report` (`data/Reports.kt`) it tells damage, loot, level-up or what a
  death cost, with the boss or the fallen hero as its picture; without one (older server) one line.
  With `report.lucky` (servers from 0.14 on) the title is "Lucky Day!" and the first line says that the
  pet won: nothing was done that day, and it beat the boss alone. The pet's name stays out, the text is
  on the lock screen too.
- **Restart and update:** Android forgets alarms; `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` set it
  again from the kept answer and ask once soon. So does allowing exact alarms
  (`SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`).
- **Channels** per kind, in groups like the page's switches (Day plan, Battle, Deadlines and goals).
  Sound and importance are the player's, in Android. The lock screen shows numbers only
  (`setPublicVersion`), quest titles only unlocked. Tapping opens `#go=battle` or `#go=today`.
- **Buttons** (`Notifications.buttons`, rules in `data/Reminders.kt`): "Done" when the server names
  one quest in `check` (a daily or to-do alone), else "Fight" (battle) or "Open", both like tapping.
  "Done" asks to unlock first (`setAuthenticationRequired`), then `ReminderReceiver` posts
  `{"done": true, "day": …}` to `/api/quests/<id>/check` (`KwestoServer.checkOff`): only ever checks
  off, refused after the notification's game day. Done: the notification goes, the plan is asked
  again; else it says so (`showFailed`). "Later" opens `LaterActivity` (a see-through activity with a
  Compose dialog): 15 min, 1 h, 3 h, only those before the entry's `until` (`laterChoices`; none for
  a battle result or a server without `until`). Put-off reminders are kept on the phone
  (`Settings.editLater`), share the one alarm (`nextAlarm`) and come once more as they are
  (`laterDue`), unless their end has passed.
- **Permission** (Android 13+): asked once, when the game shows and the server has reminders. After
  a "no" only through ⚙ → "Advanced" (Android's settings). With notifications allowed, the app asks
  once more for exact alarms (`ExactAlarmDialog`: Android has no dialog for it, only a settings page).
- **Logged out (401 `error.login_required`)** or a server without reminders (404 `error.not_found`): nothing kept,
  no alarm, no asking until the next login. Only the server's own JSON counts: a 404 or 401 from a proxy
  in front of it (while the server restarts) is "failed", the plan stays and is tried again later.
- **"Your pet misses you"** (`lonely`, servers from 0.14 on, channel in the group "Battle"): the server sends it on
  the morning after the pet got lonely and once more 10 days later. The name (`info.name`, null = none) only
  shows unlocked: it is the player's own word.
- Shown in this version: `daily`, `evening`, `battle`, `result`, `hp`, `lonely`, `due`, `milestone`, `overdue`,
  `week_goal`, `morning` (quests, deadlines, battle waiting: only the parts there are), `review`
  (the finished week: done %, quests, bosses, streak, the week before; from an older server the
  running week: done %, streak, boss HP; no "later", it is news).
  Kinds the server may add later are left out.
- **Lasting display "right now"** (`sticky`, channel quiet, `IMPORTANCE_LOW`): an ongoing notification
  with what to do next today. The server picks and orders the quests (`sticky.items`, groups and places),
  the app only reads them (`Sticky`, `StickyItem`, `DayDone` in `data/Sticky.kt`) and decides the
  mood at the moment (`stickyView`, also offline from the kept answer): **open** (the first line as
  title, the second and "and 3 more" below, "Next: 21:15 …" when nothing presses), **celebrate** (only
  when `done.quests == done.of > 0`: quests, XP and gold, good deeds, streak, boss tomorrow),
  **closed** (closed with quests left, plain), **empty** ("nothing open today", also 0 of 0) and
  **paused** ("paused today", `sticky.pause` from server 0.9 on; only with a battle waiting, else no
  notification, and on the home screen widget always). A
  waiting battle is the first line, with a "Fight" button. Quest titles only unlocked (public version
  with numbers). Within the hour of the next time (quest or battle) it counts down (chronometer,
  `StickyView.countdown`). Texts and look in `reminders/StickyNotification.kt`.
- **Day bar** (Android 16+, `ProgressStyle`, `dayBar`): the game day as a time axis from day change to
  day change, filled up to now, points at the shown quests' times (red = missed, gold = to come), the
  pointer an emerald pixel diamond (`ic_day_tracker`), all done: full and green with a pixel star
  (`ic_day_star`). Older Android: a list (`InboxStyle`, up to 9 lines, the count on top).
- **The battle's end** (`battleEnd`, also in the window and the widget): "until 12:00", with the weekday in front once it is
  a day or more away ("until Sun 12:00"). So long it only waits after an outage of the server (0.16+).
- **Wake-ups** (`stickyWakeUps`, part of `nextAlarm`): the day change, every shown time and an hour
  before (countdown), the next daily entering the server's 3-hour window, the battle's deadline and an
  hour before. Each alarm asks the server again, so the list changes as the day goes on. Offline past
  the day change the list is unknown and the notification goes. Old servers without `items`: only the
  count, gone at 0, as before.
- **Live update** (Android 16+): the page shows the switch "highlight in the status bar" only if the
  app says `kwestoApp.promote` (`pageInfo`). The account's choice comes back as `sticky.promote`; then
  `setRequestPromotedOngoing` and a short chip text ("4 open", "Battle"), not for celebrate, closed or
  empty. Permission `POST_PROMOTED_NOTIFICATIONS` (normal, the player can still turn it off in Android).
- Android 14+ lets the player swipe even an ongoing notification away: its delete intent
  (`ReminderReceiver.ACTION_STICKY_GONE`) shows it again at once from the kept answer
  (`Reminding.stickyAgain`). It goes only with its switch in ⚙.
- **Window "right now"** (`reminders/RightNowActivity.kt`, rules in `data/RightNow.kt`): tapping the
  lasting notification opens it when there is a list or the celebration (`windowOpens`), else the game
  at today (old servers, closed, empty). One list in one card: the server's groups under a tiny dotted
  separator (`groupRuns`), a stripe like the game's cards (`rowStripe`: red striped = overdue, gold =
  due today), the time on the right (`rowTime`: "since 14:00", "2 d.", "in 20 min", "22:00"; a missed
  daily to catch up on, `reason: "catch_up"` from server 0.13 on, reads like a late to-do:
  `StickyItem.daysOver`), the battle as its own line above, "+ n more in the game" below. A box checks a daily or to-do off
  (`Reminding.checkFromWindow`, the same `POST …/check` as "Done", with `sticky.day`, so a window left
  open over the day change can't check off the new day's daily); then the server is asked again, the
  row shows "+12 XP" (`earnedXp`: quest and streak bonus) and the next one moves up. Nothing to check
  (`check: null`, projects, milestones): ▶ opens the game. Only ever checks off, taking it back is the
  game's. All done: the celebration with the notification's numbers and "Close the day" (`#go=close`,
  `INNER_JUMPS` in `data/Jump.kt`, never a shortcut; `AppShortcuts.innerJumpIntent` carries a random
  proof only the app's own process knows, so another app can't start it), after closing only "Close".
- `LaterActivity` and `RightNowActivity` read the kept scheme (`Settings.loadScheme`) before they draw, so they look like the game.

## Logged out: all widgets

With no login (no server chosen or no session cookie, `loggedOut` in `widget/WidgetLook.kt`) every
widget shows "Not logged in" and a button "Log in" that opens the app's login (draft L1,
decided 2026-12-20), not the empty "Open the game" frame. Checked at each drawing; Reminding redraws all
widgets after logging in and out.

## TalkBack in the native parts

The page brings its own labels; the app labels only what it draws itself.

- **Widgets:** symbols and pictures get words (`say` in `widget/WidgetLook.kt`): ↻ is "Refresh" (`ReloadButton`), a habit's + / − / ↶ is "Count: Water" / "Undo: Water", the thin bars of the small looks "HP 37/50", the pet by its name, an encounter's picture "Robber is waiting", the rest/boost icon its name. A "right now" row is read as one: "Check off: Water plants, 18:00". Pictures with their words beside them stay silent.
- **Screens:** buttons have `Role.Button`, choices `Role.RadioButton` / `Role.Checkbox`, the password eye "Show password". Symbols that only repeat the row (▶) are cleared (`clearAndSetSemantics`); a habit's + / − in the choice says "Good habit" / "Bad habit".
- **New native part:** no symbol or picture without words, unless the words stand right beside it.
- **Tap areas** (decided 2026-12-20): ↻ in the widgets taps 36 dp around the same small button; the "right now" window's rows are at least 44 dp; text links (`PixelLink`) about 48 dp tall with the same text; the habit list's + / − / ↶ 48 dp wide at the row's 28 dp.

## Home screen widget "right now" (needs a server from v0.9)

The window "right now" on the home screen, also for players without the lasting notification.
Written with Jetpack Glance (`widget/RightNowWidget.kt`, rules in `data/HomeWidget.kt`).

- **Its list:** while a widget is placed (`RightNowWidget.placed`), `Reminding` asks
  `GET /api/widget?home=1`; the server adds `home`, shaped like `sticky` but longer (up to its
  `STICKY_HOME_MAX`) and whatever the notification's switch says. A bigger widget shows more, the
  list scrolls. Older servers send no `home`: the widget only offers "Open the game"
  (`WidgetMood.OPEN_GAME`, also logged out and after the day change until the new list came).
  The one quest with `wish: true` (servers from 0.14 on) has a gold paw before its time, here and in the window: the
  pet wishes for it (draft P1, decided 2026-12-24).
  Placing the first widget asks the server soon (`RightNowWidgetReceiver.onEnabled`).
- **Redrawing:** inside `provideContent` the widget collects `Settings.remindersFlow()` and
  `schemeFlow()`, so a new answer or another scheme redraws it. Times passing (a quest turning
  overdue, the day change) don't change the data: `nextAlarm` includes `stickyWakeUps(home)`, and
  the alarm calls `RightNowWidget.redraw`. No `updatePeriodMillis`. Rows show clock times, never a
  countdown (`rowTime(…, countdown = false)`), so they stay true without redrawing every minute.
- **Checking off:** a tap runs `CheckQuestAction` (Glance's own, not exported receiver):
  `Reminding.checkFromWindow(…, refresh = false)` with `home.day`, the badge "+12 XP" for 1.5 s,
  then the row is hidden (`WidgetMarks.gone`) and WorkManager asks for the next list
  (`Reminding.soon`). It runs inside a short broadcast: the quick timeouts (4 s + 4 s) and the badge fit.
  Failed or day over: a red line under the list. `WidgetMarks` live in memory only.
- **Look:** the scheme's colors (`SchemeColors`) and shape from boxes on top of each other (a widget
  draws no real shadows or dotted lines): thick frame, Siegel's double line, thin lines for Kohle,
  Arcade, Verlies. Launchers round widgets off, so `Frame` cuts the corners itself in pixel steps
  (`CORNER_STEPS`), just inside a 16 dp rounding, and has no hard shadow. Header "RIGHT NOW · 9" opens the game, ↻ asks the server now.

## Home screen widget "hero" (needs a server from v0.9)

Level, HP, XP, gold and the pet, only to read (`widget/HeroWidget.kt`, rules in `data/HeroWidget.kt`).

- **Its values:** while a widget "hero" is placed (`HeroWidget.placed`), `Reminding` asks
  `GET /api/widget?hero=1` (with the widget "right now" too: `?home=1&hero=1`, `widgetQuery`); the
  server adds `hero`. So the values are as fresh as the last answer: after every change in the game
  (the bridge's "changed"), every few hours, at the alarms. Older servers, logged out: "Open the game".
- **Its looks** follow the size Glance reports (`SizeMode.Exact`, `heroLayout`): tall enough = hero and
  pet on a stage with HP, XP and gold; low = one line; low and narrow = a tile with thin bars.
- **Its setting** (`HeroWidgetSettingsActivity`): which picture the small looks show, pet or hero.
  The launcher opens it when placing the widget and, from Android 12, when it is held
  (`widgetFeatures="reconfigurable"`). Kept per widget in Glance's state, not at the account: two
  widgets may differ. Backing out keeps the pet. The activity is exported (the launcher starts it) but
  only works for our own widgets "hero".
- **Pixel pictures:** a widget can't draw on a Canvas, so `pixelBitmap` paints the grid from
  `ui/theme/Sprites.kt` and `Creatures.kt` into a bitmap, whole screen pixels per pixel, as near to *dot* dp
  as that allows, so the launcher never stretches (blurs) it. Pets are drawn finer than the hero (1.8 dp to his 3),
  about as in the page's battle. A pet the app doesn't know yet shows the egg, before the first win a pale paw (see the widget "pet").
  Sad pet: grey like the page's `.sad-image`, in Handheld one tone darker (`toTones(…, darker)`). Lonely or
  overjoyed (`pet.mood`, servers from 0.14 on): a picture of its own in full color (`petLook`), without the
  cloud and the hearts, like the page's pet card.

## Home screen widget "pet" (needs a server from v0.9)

The pet alone on a small meadow (`widget/PetWidget.kt`, rules in `data/PetWidget.kt`, pictures in
`ui/theme/PetScene.kt`). Look: draft P3 with M1 and T2, decided 2026-12-22.

- **Its values** are the hero's: while one is placed, `Reminding` asks with `hero=1`.
- **Age** (`pet.age`, `PetAge`; servers from 0.14 on): baby, grown or old, a picture of its own for each. Never worked out
  from the level: the pet grows in a short scene on the quest page, and the server changes `age` only then. Without the
  value, or with one the app doesn't know, it is grown. A baby is drawn with the same pixels, so it is smaller.
- **Mood** (`petMood`), the first that fits: asleep on a pause day, all day and without a blanket (as on the page and in
  "Pet & boss", decided 2026-12-25), lonely (the server's `mood`), sad (its `sad`, which is true for a
  lonely pet too), pleased for 30 minutes after the hero gained XP, asleep from 22:00 to 6:00 on the phone's
  clock under a blanket (as in "Pet & boss", see there), overjoyed (`mood`), else happy. Overjoyed ends after its last day (`until`) also offline (`heroNow`);
  lonely has no end the app could know. Looks like on the page's stage: closed eyes under a rain cloud on the
  grey meadow, beaming with two hearts. A server before 0.14 sends no `mood`: as before. XP gained = more than in the
  last answer (`xpRose`, `Settings.savePetPleased`): a finished quest, wherever it was ticked, but also a boss
  beaten by the auto battle; the app can't tell them apart. With a pet the app
  doesn't know yet, or while the egg waits to be opened (`pet` null, `egg` true): the egg, no moods. Before the first
  boss dropped it (`egg` false, servers from 0.14 on): a pale paw and "No pet yet", like on the hero page (draft P1,
  decided 2026-12-24). An older server sends no `egg`: the egg from the start.
- **Food** (`pet.food` = how many, `pet.feed` = can it eat now; servers from 0.14 on): while there is some, a small bowl
  stands beside the pet (`petBowl`, draft N1, decided 2026-12-24), grey while it can't eat, not on a pause day. A tap
  opens the quest page, where it is fed (draft A): food is rare, a tap by mistake must not use it up. Offline over the
  day change a full pet is hungry again (`heroNow`), if its care allows it (`pet.feed_care`, the percent it eats from; 75 if the server doesn't say).
- **Wish** (`pet.wish` = `id`, `title`, `done`, or null; servers from 0.14 on): about twice a week the pet wishes for one of
  the day's quests. While it is open, a thought bubble with a paw stands at its ear (`petThinks`, `petThought`, draft W1,
  decided 2026-12-24), not while it sleeps, is lonely or on a pause day. Without the quest's title, which others could read
  on the home screen; TalkBack says it. A tap opens the quest page. When the next answer says `done` for the same quest
  (`wishCameTrue`), the pet hops once with hearts in this widget and in "Pet & boss" (`Reminding.petThanks`, M1). The
  widgets show no hearts or friendship level: decided against, they change too rarely.
- **Redrawing:** with every new answer, and when the mood changes by the clock: `PetMoodWorker`
  (WorkManager, asks no server, may be some minutes late), not the one exact alarm.
- **Moving:** Glance has no animation, but a widget may hold a `ViewFlipper` (`res/layout/pet_flipper.xml`,
  through `AndroidRemoteViews`): the launcher turns the pictures of `petMotion` over by itself, only
  while the home screen shows, without the app running. A launcher that doesn't: the pet stands still. With
  Android's animations off (`calm`) the app sends only one picture; a tap then shows just the hearts.
- **Taps:** the pet hops with hearts (a sad or lonely one only stirs, the egg wobbles), its name opens the game.
  Hearts only come with a tap; being pleased shows no standing ones, it only keeps the pet awake at night.
  Only an overjoyed pet has two standing ones, and doesn't blink: its happy eyes are closed.
- **⚙ "App" in the page** gets it as `pet`; a page that doesn't know the key leaves it out.

## Home screen widget "Pet & boss" (needs a server from v0.14)

The stage of the quest page, pixel for pixel (`widget/StageWidget.kt`, rules in `data/StageWidget.kt`, picture in
`ui/theme/StageScene.kt`). Look: drafts G1, F1, T2 and M2, decided 2026-12-24.

- **What it means:** the border is the boss's HP, the sky the pet's care, the ground the season; special days
  decorate the land. The pet stands at the flag, with its thought bubble above it while it has a wish (`stageThoughtAt`,
  see the widget "pet"); in a low widget the bubble touches its ears.
- **Its values:** while one is placed, `Reminding` asks with `hero=1&boss=1`: `boss.hp`, `hp_max`, `days_left`,
  `hero.pet` with `care` and `birthday`, `calendar.season` and `events`, `paused`. Without `days_left` or `care`
  (a server before 0.14), logged out: "Open the game". `hero.egg`: the first boss's egg lies
  where he stood, a tap opens the game; `pet` null without it: nobody. `boss` null, although the app asked for it
  (`KeptReminders.bossGone`, `landIsYours`): just beaten, or a new game's first day (`first_day`, with words of its
  own). All the land is yours until the next boss comes, at the latest at the day change: then the app has to ask
  first. Not asked, `boss` is null as well, so the app keeps whether it did. Offline over the day change the days
  count down and the decorations go; the care stays, only the server knows it.
- **No alarm of its own:** the boss's countdown wakes the phone only for the widget "Boss & Begegnung"
  (`nextAlarm(…, countdown)`).
- **At night** (22:00 to 6:00 as `PET_NIGHT` on the page, but on the phone's own clock) the pet sleeps under a blanket
  (`petNight`, `stageInBed`, `blanketRows`), an overjoyed one too, without its hearts. A lonely or sad one stays awake, so its trouble is
  seen, and the boss never sleeps then. `bedLift` lays it so high that the blanket ends below its face. `StageNightWorker`
  (WorkManager, asks no server, may be some minutes late) draws again at both times. It doesn't breathe as on the page:
  that would turn pictures over all night.
- **The picture** is painted small first, one pixel per page pixel (`stagePixels`, plain numbers without Android, so
  the unit tests look at real pixels), then enlarged with hard edges to the screen; only the writing is drawn at
  full size. Its corners are see-through, so it needs 4 bytes per pixel: it is kept below a third of the
  screen's pixels, because Android limits what a widget may send, and Glance sends it for upright and sideways.
- **Sizes** (`stageLayout`): the card keeps the page's size, a higher widget gets more sky. Too low for the
  page's picture (106) above the numbers: flat, without them; the sign then hangs beside the boss, without his name. Narrower than land and night need: everything shrinks.
- **Left out:** snow, leaves and rain (a widget only turns over finished pictures), the pet's bubble, the border's
  jump after a battle.
- **Taps:** the pet hops (asleep it wakes up for it), the boss's night opens the battle, the land the quest page. TalkBack
  reads each of the three.
- **⚙ "App" in the page** gets it as `stage`; a page that doesn't know the key leaves it out.
- **The pet's bowl** (`stageBowlAt`, `bowlBitmap`) is a picture of its own in front of the pet, like the page's button:
  "Feed", or grey with the reason ("full", the care it needs like "75 %", "lonely"). A tap opens the quest page, as in the widget "pet".
- **When the page's stage changes** (`stage.js`, `.stage…` in `style.css`, `st_…` in `sprites.js`), change it here too.
- **When a pet or boss is new or redrawn** (`creatures.js`): `ui/theme/Creatures.kt`; the closed eyes (`blink`, `babyBlink`) are
  drawn here, the page works out its own (`closeEyes()`). A boss also needs `BOSS_IMAGES`, `BOSS_NAMES` and its name in both `strings.xml`.

## Home screen widget "Boss & Begegnung" (needs a server from v0.10)

Today's boss, the hits tonight's battle would bring, the time to it and the waiting encounter, only to
read (`widget/BossWidget.kt`, rules in `data/BossWidget.kt`). Look: draft B1 "Arena",
without the moon (decided 2026-12-20); the land behind the boss and after a win: drafts V2, E2, T1 and M2 (decided
2026-12-24).

- **Its values:** while one is placed (`BossWidget.placed`), `Reminding` adds `boss=1` (`widgetQuery`);
  the server adds `boss` (`key`, `hp`, `hp_max`, `threatened_hits`, `battle_until`). The encounter is the
  answer's `encounter` (always sent). Older servers without a boss, logged out: "Open the game",
  with the encounter if one waits.
- **Whose land** (`ui/theme/ArenaScene.kt`, places in `data/BossWidget.kt`): behind the boss his night from the quest
  page, with what he leaves lying around. While there is no boss (`landIsYours`, servers from 0.14 on) your land in its
  season, with your flag and "All yours!", on a new game's first day "No battle today. A boss comes tomorrow." A waiting
  encounter then stands on the land. The flag waves three times every 4 seconds (a `ViewFlipper` like the pet's), not
  with Android's animations off. The box's height is an estimate: the picture stands on its lower edge, above it is
  more sky.
- **The day change** wakes the app while there is no boss (`nextBossWake`): it brings the next one.
- **Its looks** use the sizes of the widget "hero" (`heroLayout`): tall = the boss's name with ↻, the
  boss on a stage, HP, "3 hits threaten" (red) or "No hits" (green) with "in 4 h" on the right, and the
  waiting encounter as a strip below ("Robber is waiting", "2 more days"); low = one line with the
  encounter as a small picture; small = a tile with the encounter in the corner.
- **No battle tonight** (a pause day, or today closed): `battle_until` is null, the line is grey. On a
  pause day (`paused: true`) it says "Paused today" like the widget "right now", once today is closed
  "No battle tonight". A server without `paused` gets "No battle tonight" for both.
- **The countdown** ("in 4 h", whole hours rounded down, "in 40 min" below an hour) is worked out at each
  redraw from the kept answer; the widget redraws with every new answer (background check, alarms, ↻)
  and at its own wake-ups (`bossWakeUps`, part of `nextAlarm`): every whole hour before the battle, half
  an hour before and at it. Without them "in 4 h" stayed up to 3 hours (the background check) too long.
- **Taps:** the widget opens the battle (`#go=battle`), without a boss the quest page (`#go=today`), the encounter part its card (`#go=encounter`).
- **Pictures:** `ui/theme/Creatures.kt` and `GameSprites.kt`. A boss the app doesn't know yet gets the slime and the name
  "Boss"; an unknown encounter shows only "Someone is waiting".
- **⚙ "App" in the page** lists it as `boss` (`Capabilities.widgets`); a page that doesn't know the key
  leaves it out.

## Home screen tile "Streak" (needs a server from v0.15)

A flame, the days and one brick for each quest today needs (`widget/StreakWidget.kt`, rules in `data/StreakWidget.kt`;
draft T3, decided 2026-12-26). From 140 dp on with words. A tap opens the quest page.

- **Its values:** while one is placed, `Reminding` adds `streak=1`; the server adds `streak` (`days`, `done`, `needed`,
  `met`, `counted`, `closed`). Shown is `days`, plus 1 if `met` and not `counted`: today joins the streak in the battle.
  `met` is the server's word, never worked out from `done` and `needed`: a win counts below the share, a death never.
  `closed` without `met`: the day was closed without enough, no tick helps any more. Then only the number, grey.
- **The flame** burns when today counts, on a pause day, on an outage day (then without words: something may well be due,
  it just can't break anything) and when nothing is due; else it is grey. More than 6 quests
  (`STREAK_BRICKS_MAX`): only the words count them.
- **After the day change** without an answer only the number is left, grey: what the battle did only the server knows.
  The new day itself is asked for by the alarm at the day change (`dayChangeWake`).
- **The flare:** between two answers of the same game today started to count (`streakLit`): three pictures, once.

## Home screen widget "Project" (needs a server from v0.15)

One project's wall as on the quest page (`widget/ProjectWidget.kt`, rules in `data/ProjectWidget.kt`, picture in
`ui/theme/WallScene.kt`; draft P1, decided 2026-12-26). Only to look at, nothing can be ticked.

- **Its values:** while one is placed, `Reminding` adds `projects=1`; the server adds `projects`, open ones only (`id`,
  `title`, `done`, `total`, `start`, `deadline`, `plan`, `behind_days`, `asked`, `checks`, `working`, and from 0.16 on `follows`: the finished parts of its series before it).
- **The choice:** each widget keeps its own project for each account (Glance state `project-<account>`), chosen in
  `ProjectWidgetSettingsActivity`. Finished or deleted: the server lists it no more, the widget offers to choose again.
- **A series goes on:** once the chosen project is finished, the widget shows the open one whose `follows` names it
  (`projectOf`), also if that is only created later. It remembers its way ("4,9", `moveOn`): the first of them that is open
  counts, so a project unticked on the same day comes back, and a finished part can be deleted without the widget losing its place.
  A replaced game or a removed account takes the choice away, as with the habits.
- **The wall:** a block per check, equally wide; gold = to do, green floor = done, red stripes = the open ones among
  the first `asked`; the next check has a frame, the arrow is today. A missed
  check whose tasks are due later now (the deadline was moved) is a thin red post, its open tasks stand in the later block. The server sends no stars, so all bricks are equally
  high. No deadline or no tasks: a plain bar.
- **After the day change** without an answer the days go on, but "on track" goes: only the server knows it.
- **A tap** opens the quest page. With a task in progress its hammer strikes twice first (`ProjectTapAction`, about half a
  second): Android lets the app open its screen for a few seconds after a tap from the visible launcher. With
  Android's animations switched off the tap opens the game at once.

## Home screen widgets "habits" and "one habit" (need a server from v0.12)

Tap habits without opening the game (`widget/HabitWidget.kt`, rules in `data/HabitWidget.kt`). Two
kinds: "habits" is a list (draft L1), "one habit" one big button for a 1×1 spot (draft L3).

- **Its values:** while one is placed (`HabitWidgets.placed`), `Reminding` adds `habits=1`; the server
  adds `habits` (`closed`, `items` with `id`, `title`, `bad`, `taps` today, `week`, `goal`). An older
  server sends none: "Needs a newer server".
- **The choice:** each widget keeps its own habits (Glance state `habits`, ids as "12,7"), chosen in
  `HabitWidgetSettingsActivity` when placing or holding it (the list any number, the button one). Shown
  in the game's order; a habit deleted in the game is gone. Nothing chosen: tapping the widget opens
  the choice.
- **A row:** stripe green (good) or red (bad), title, the week ("2/3 d" days of the goal, "1/3 free"
  taps left of the limit), today's taps, + or −.
- **A tap** sends `POST /api/quests/<id>/tap` with an id of its own (`tap`, server 0.16+, older ones ignore it): if
  the answer gets lost, the tap waits under the same id and doesn't count twice. The answer's `habit` replaces the row at once, its
  messages give the badge ("+12 XP", "free 0/3", "attack"). Badge and ↶ stay 5 s (`UNDO_MS`); ↶ sends
  `{"undo": true}`. The 5 s run outside the tap's broadcast: Android hands the app one at a time, so waiting
  inside it would hold up ↶ and the reminders' alarm. A pause day or a closed day greys the rows and blocks taps.
- **Offline:** the tap waits (`CheckQueueing.addTap`, only for the game day it is now, like a tick) and
  counts for its own day once sent (`"queued": true`, `day`, `tap` id, the server takes up to 3 days
  back, see "Outage days"). The row counts it already, marked "waiting"; ↶ on a waiting tap takes it out unsent. A bad
  tap sent after that day's battle counts in the limit but attacks no more.
- **A waiting tap the server refuses** (pause day, day closed meanwhile, too old, habit deleted) is
  kept as a note (`RefusedTap`, `Settings.tapRefusedFlow`): the widget with that habit says "A waiting
  tap did not count" for the rest of that game day or until the next tap.
- **The one-button widget** has no room for a line: one word below the button says why a tap doesn't
  or didn't count ("failed", "paused", "closed", "not counted").
- **A replaced game** (an import, also of the own backup, or a new game): every quest gets a new id.
  `/api/widget` carries the game's id as `game` (server 0.12+); when it differs from the last one
  (`gameReplaced`, `Reminding.gameSeen`), the widgets' choices, the waiting ticks and the waiting taps
  go, and the widgets ask to choose again. An older server sends none: nothing happens. The id is
  read before anything waiting is sent (`Reminding.fetch`), and every waiting tick and tap carries the
  id of the game it was made in (`"game"`); a server that has another game by now refuses it with
  `error.other_game`, and the app then forgets the same things (`Reminding.forgetGame`). That covers
  the sends that ask no `/api/widget` first (WorkManager, the page's "server is back").
- **⚙ "App" in the page** lists them as `habits` and `habit`; a page that doesn't know the keys leaves
  them out.

## New badges and sharing (needs a server from v0.9)

The server keeps a marker per account: which badges the player has heard of. Each new badge comes
**once, on one device**, also one from the day change without a battle:

- **Game in front** (`Reminding.gameInFront`, set by `GameScreen` on resume/pause): the page shows a
  toast with the seal and tells the server "seen" itself. The app stays quiet.
- **Otherwise** `badges` in `/api/widget` (only with the account's switch "new badge") brings the
  newest five (`data/BadgeNews.kt`). After every answer (`Reminding.refresh` and `alarm`) the app
  shows the notification (channel "New badge" in the group "Battle"), then `POST /api/badges/seen`
  with `steps`. Without the permission nothing is shown and nothing marked: the page shows them later.
  "seen" not reached: the next answer brings them again, the same notification is renewed quietly.
- **One badge:** its seal small, opened up big (`BigPictureStyle`), and "Share". **Several:** one
  notification with their names and the highest seal (`topBadge`), no "Share". Tapping opens the
  hero's page (`#go=hero`, an inner jump only the app's own intents may start).
- **Sharing** (the button above, or "Share" under a badge in the page): `share/BadgeShare.kt` draws
  the card (seal, name, date, "KWESTO", always Glut), saves it as PNG in the cache's `share/` folder
  (one file per badge, a week at most) and opens Android's share sheet. The `FileProvider`
  (`${applicationId}.share`) gives the chosen app read access to that one file only. Sharing gives
  nothing in the game.
- The seals and names are copies (`ui/theme/Seals.kt`, `badge_*` in `strings.xml`): a newer server's
  badge shows a plain seal of the right color and "A new badge" until the app copies it too.

## Enough gold for the goal reward (needs a server from v0.10)

`goal` in `/api/widget` is the reward the player saves for ("Save for this" in the shop), null
without one. After every answer (`Reminding.refresh` and `alarm`) `goalStep` (`data/GoalReward.kt`)
decides: gold at or above the price and not told for this goal yet → a notification (channel
"Reward affordable" in the group "Deadlines and goals"), the goal's id is kept (`goal_notified`).
Gold below the price again, no goal or another goal → the kept id goes, so it is told again the next
time. Without the permission nothing is kept. Tapping opens the shop (`#go=shop`, an inner jump; an
older page ignores it and just opens). The hero widget shows nothing of the goal (decided 2026-12-20).
While the game is in front (its shop shows the gold) it counts as told without a notification, like
new badges. The page's switch "Savings goal reached" (`remind_goal`) off: the server sends no `goal`.
Logging out forgets the kept id.

## A random encounter waits (needs a server from v0.10)

`encounter` in `/api/widget` is the random encounter waiting for an answer (`id`, `key`, `kind`,
`until`), null when nobody waits. After every answer `encounterStep` (`data/Encounter.kt`) decides: a
new id → a notification "<name> is waiting" (channel "Random encounter" in the group "Battle"), the id
is kept (`encounter_notified`); the same id → nothing; none → the notification goes and the kept id
too. Told once only, no second warning before it moves on (decided 2026-12-20). The names are the
page's `encounter.<key>` texts, copied into `strings.xml` (`encounter_<key>`); a key the app doesn't
know yet says "Someone is waiting". Tapping opens its card (`#go=encounter`, an inner jump; the quest
list if it is gone). Without the permission nothing is kept. Logging out removes it and the kept id.
While the game is in front (the page shows it) a new one counts as told without a notification. The
page's switch "Encounter waiting" (`remind_encounter`) comes as `encounter_notify` (missing: on); off,
the encounter still comes for the boss widget, but is never told and a shown one goes. The notification
also goes by itself at `until` (`setTimeoutAfter`), so without a network it never points at someone who left.

## Pause day (best with a server from v0.10)

On a pause day a slim gold bar "PAUSED TODAY · no battle" shows above the game (draft P1),
below the offline bar if both show; the hero
widget shows a grey "PAUSE" tag (draft H1: next to ↻, in the small looks instead of the gold), the boss
widget "Paused today". `pausedNow` (`data/PauseDay.kt`) reads the kept answer: top-level `paused`
(always sent by servers from v0.10), else `sticky`, `home` or `boss` if one of them came. Only for the
answer's game day: at its end (`pauseEnds`) the bar goes by itself, before any new answer. Its end is also an alarm (`dayChangeWake` in `nextAlarm`), so the hero widget's tag goes on time.

## Outage days (needs a server from v0.16)

A day on which nobody could reach the server for 12 hours or more. The server decides it, `/api/widget` says it as `outage`
(always sent). It is no pause day (`paused` is false): there is no battle, but ticks and taps count, so nothing is
locked and no bar shows.

- **Reminders:** the server leaves out the ones that would only press (evening, battle, result, low HP, overdue, weekly
  goal). What comes on the next day is in the list already, so the app drops no kind itself.
- **Widgets:** the boss says "No battle tonight", the streak burns without words, the lists stay full. The day change is an
  alarm (`dayChangeWake`), then there is a battle again.
- **Late ticks and taps:** the server takes them up to 7 days back for an outage day. A day can also be marked by the admin
  later; while that is possible, the refusal carries `"again": true` and the tick stays in the queue (`QueueSend.NotYet`). It
  is sent again along with later answers, but its day asks only once an hour (`NotYetDays`): the ticks are sent before each
  answer, and an alarm has only seconds for both. Not known to the page: its waiting mark is only for today's ticks.

## Rest time and boost time (needs a server from v0.11)

`phase` in `/api/widget` (`kind` "rest" or "boost", `until` its last game day, inclusive) is there only
while one runs; the game effects are the server's. The app only shows it (`data/Phase.kt`): days left
count today in (`until` − today + 1, the last day says 1), today counted on from the answer's game day,
so the number drops at the day change before the next answer. The hero widget shows the page header's
chip (shield on the scheme's green, bolt on its gold, then "5 d"; sprites `PHASE_SPRITES` in
`ui/theme/Sprites.kt`): next to ↻ in the big look, in the small looks in the gold's place unless it is
a pause day. The lasting notification only adds words to its header, "3 open · Rest time 5 d". While a
phase runs, and always while the hero widget is placed (a phase started after closing the day begins
tomorrow), the day change is an alarm (`dayChangeWake`), so both refresh on time. Unknown kinds are left out.

## Calendar in the morning notification (needs a server from v0.10)

`calendar` in `/api/widget` is today's calendar (`day`, `moon`, `events`, `season`). The server sends
`moon` only on days it changes the game ("full", "new"), so the app never decides that. The morning
notification adds one line of short names, e.g. "Full moon · Weekend market" (`calendarLine` in
`data/Calendar.kt`, words `cal_*` in `strings.xml`), only when the calendar's `day` is the morning's day
and something is on. The season is never shown: it is there every day and changes nothing by itself
(decided 2026-12-20). Unknown keys are left out. The line holds nothing private, so the lock screen shows it too.

## Backup to a folder (switch needs a server from v0.11)

Once a day the app saves the game with its settings (`POST /api/export` with `"settings": true`, the "all" kind) into a folder the player picks in ⚙ "App", e.g. one Syncthing shares. Android's folder picker (Storage Access Framework) gives a lasting permission for that one folder; the app needs no storage permission.

- One file per game day, `kwesto-<day>-auto.json`; a second run on the same day writes over it. The 7 newest of these stay, older ones are deleted. Any other file in the folder (a manual export) is never touched. A file that couldn't be written to its end (the storage is full) is taken away again (`writeWhole`): half a backup would count as the newest and can't be loaded.
- WorkManager, every 24 hours, only with a network. No answer from the server or logged out: nothing happens, no problem shown. An answer without a usable file, or writing fails: `problem: "failed"`. Folder deleted or permission gone: `problem: "folder_gone"`.
- What the page gets in `capabilities`: `backup: {folder, last, problem}`. `folder` null = off, `last` = the game day of the newest file written.
- A new game (dev-mode reset, an import: the server's `game` in the export answer changes, servers from v0.11) must not push the old game's backups out: before its first backup, the old auto files are renamed to `kwesto-<day>-earlier-game.json` (a second one that day `-earlier-game-2.json`), which the cleanup never touches. A folder app that can't rename: nothing is written, `problem: "failed"`. The last backup's `game` is kept in the settings with its folder (also after "off"): a folder whose game the app doesn't know but which already holds auto files counts as a new game too (`isNewGame`). No `game` (older server): as before.
- A game whose clock runs ahead (`account.time_offset` ≠ 0 in the file, dev mode time travel) gets no backup, `problem: "test_time"`: its future days in the names would count as the newest and push the real ones out.
- The folder belongs to the account that chose it. A log out or a login that ran out only pauses it (no cookie, nothing happens), the next login carries on. Only the active account is backed up; coming back to one makes today's backup if it is missing (`FolderBackups.onSwitch`). Another account can't choose the same folder: both would write the same file names. Removing the account turns it off, the files stay.
- The export can be large: its own limit `EXPORT_MAX` (10 million characters: the server takes up to 5 MB on import, and in the JSON answer every quote of the file is escaped) instead of the 100 000 of all other answers. The answer is read into a text that grows as it comes and parsed only where it is used. The daily work waits 24 hours before its first run: choosing a folder makes the first backup itself.

## App lock (switch needs a server from v0.12)

Optional: opening the game asks for the fingerprint, the face or the phone's PIN (`ui/lock/`, rules in `data/AppLock.kt`). Kept on the phone only (`lock_on`, `lock_after`): it guards this phone, not the account.

- **Unlocking:** Android's own dialog, no extra library. Android 10+: the platform's `BiometricPrompt`, with the phone's PIN, pattern or password always allowed too (`BIOMETRIC_WEAK | DEVICE_CREDENTIAL`, on Android 10 `setDeviceCredentialAllowed`), so nobody is locked out. Below Android 10: the phone's PIN screen (`createConfirmDeviceCredentialIntent`). Permission `USE_BIOMETRIC` (normal, at install).
- **When:** a new start of the app is locked; back from the background after "lock again after" (immediately, 1, 5, 30 min, default 1 min) too. Turning the phone or the unlock dialog itself is no leaving. A screen the app opens itself (file picker for the import, export, folder picker, share sheet; `AppLockGate.openingOwnScreen`) counts as away only after 2 minutes (`OWN_SCREEN_GRACE`), so "immediately" doesn't ask twice for one import. The settings are read once per process (`AppLockGate.load`), so coming back decides before the game's first frame; until known, the screen stays blank.
- **The screen** (`LockScreen`, draft A "like the login"): hero, title, card "Locked" with UNLOCK over the game, which rests below as in the background (`GameScreen`, `covered`): the WebView is paused (the page sees itself hidden, its battle sound stops), takes no keys and is hidden from TalkBack; taps don't reach it. The app's own dialogs (About, exact alarms, crash note) are windows of their own and wait until it is unlocked. The dialog comes up by itself; cancelled, UNLOCK asks again; back leaves the app. The login screen has no lock.
- **Recent apps:** with the lock on, a blank card (`setRecentsScreenshotEnabled(false)`, Android 13+); screenshots in the app still work. Below Android 13 `FLAG_SECURE` blanks the card, which also blocks screenshots while the lock is on.
- **No screen lock on the phone:** the page gets `can: false` and greys the switch; a screen lock removed later opens the app (nothing could unlock it).
- **Widgets and notifications** stay as they are: the phone's own lock screen guards them. Opening the game from them asks to unlock.
- **⚙ "App" in the page:** `capabilities` carries `lock: {can, on, after, choices}` (`choices`: the "lock again after" seconds, so the page draws the app's list); a page before 0.12 shows no row.

Unlocked, the hero hops twice at the same place (`UnlockedHero`, half a second), then the game shows. It loads its
news meanwhile. With Android's animations switched off it shows at once.

## Sign-up (needs a server that offers it)

If the server's admin lets anybody create an account, step 2 of the login shows two tabs,
"Log in" and "New account". The app is ready for it; the server side follows these rules, the same
as when an admin creates an account (`accounts.create`):

| | |
|---|---|
| Offered? | `GET /api/logged-in` answers `"signup": true`. Missing or `false` (every server before it): no tab. |
| Create | `POST /api/signup` with `{"name": …, "password": …}`, JSON, no Origin header (like the login). |
| Success | `200 {"ok": true}` and the new account's login cookie (`Set-Cookie: kw_session=…`), role "user": the app goes straight into the game. |
| Name | `[A-Za-z0-9_.-]{1,30}`, else `400 error.bad_account_name`; taken: `400 error.account_exists` |
| Password | at least 8, at most 256 characters: `400 error.password_too_short {min}` / `error.password_too_long {max}` |
| Switched off | `403 error.signup_closed` (a server without it: `404 error.not_found`, treated the same) |
| Too many | `429 error.too_many_signups {minutes}`, counted per client address |

The app checks name and password against the same rules before sending (`data/Signup.kt`) and asks
for the password twice. `KwestoServerTest` plays these answers through against a stand-in server.

## Two-factor login

An account can have two-factor login switched on (in ⚙ on the page, it is the server's feature).
The native login then has a third step, after the password:

| | |
|---|---|
| Password alone | `POST /api/login` answers `401 error.code_required` (and sets no cookie): the app shows the code field |
| With the code | the same request again, with `"code": …` next to name and password: the 6 digits, or a recovery code |
| Success | `200 {"ok": true}` and the cookie; after a recovery code also `"recovery_left": n` (the app shows it) |
| Wrong code | `401 error.wrong_code`; a code works only once. Wrong codes count like wrong passwords (`429 error.too_many_logins`). |

The app keeps the password only in memory, for this one extra request, like while it is typed.
A server without two-factor login never answers `error.code_required`, so nothing changes there.

## Crash reports

No crash reporting service, nothing is sent. A crash stays on the phone:

- `CrashCatcher` becomes Android's handler for uncaught exceptions (first thing in `GameActivity`),
  writes the report to `noBackupFilesDir/crash-report.txt` and hands the crash on, so the app
  closes as before. Only the last report is kept, at most 20 000 characters.
- The report has the app version, the phone (maker, model, Android, WebView version) and the
  exceptions with their code lines. **No exception messages**: they can hold the player's text,
  the server's address or a typed password. Nothing about the account, no cookie.
- The WebView's page process can die on its own (`onRenderProcessGone`). Only a real crash
  (`didCrash()`) writes a report (no stack trace exists, just that it happened); being ended to
  free memory doesn't. Either way a new WebView loads the page, but after the third death within
  a minute the app stops and shows the error card with "Try again".
- At the next start a dialog asks once: show the report, share it (Android's share menu, plain
  text) or close. Afterwards the report is deleted.

## License notices

The app is GPL-3.0-or-later; the GPL wants its license, the missing warranty and the way to the
source code reachable in the app. The About screen (`ui/about/About.kt`) has them, opened from the
version line on the login screen and from "About the app" in the page's ⚙.

- The source link is `kwesto.sourceUrl` in `gradle.properties` (becomes `BuildConfig.SOURCE_URL`).
- The license texts are in the APK: `LICENSE` is copied to `assets/licenses/gpl-3.0.txt` at build
  time, the other texts live in `app/src/main/assets/licenses/` (Apache-2.0, and BSD-3-Clause for
  the copy of Protocol Buffers inside DataStore and Glance).
- `LIBRARIES` in `About.kt` lists what the release APK contains. After adding a dependency, check
  `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` and add it there, with
  its license text if it is not Apache-2.0. Look for copies inside libraries too
  (`…-external-protobuf`): their POM names the license.

## Release notes

Written once per version, in `fastlane/metadata/android/<locale>/changelogs/<versionCode>.txt`
(`en-US` and `de-DE`), plain text: a short line, then a `- ` list. The same text goes to

- F-Droid (it reads these files),
- the GitHub release (the English one is the release's notes; the tag's text is only its title),
- the app: the build copies them into the APK (`changelogAssets` in `app/build.gradle.kts`).

After an update the app shows them once, without a popup of its own: a server that knows the app
puts them into its "New in …" popup, below its own news (one popup, even when both were updated);
the app's version and history are in ⚙ under the server's. A server older than the app support
shows none of it (the notes are still on F-Droid and GitHub). A fresh install shows nothing. What was seen is stored on the phone (it's this phone's app, not the account's).

## Security

- Release builds talk HTTPS only (`res/xml/network_security_config.xml`); the debug build also allows HTTP. Trusted are the system's CAs and the ones the owner installed (a home server with its own CA), like in the browser.
- Links leave the app only for `https`, `http`, `mailto`, `otpauth` and `webcal`/`webcals` (`openOutside`), and only to apps that open links (`CATEGORY_BROWSABLE`).
  The last two are the calendar feed's "Open in calendar app" (servers from 0.14 on). Its address holds a key, so opened links are never logged; crash reports leave out every message for the same reason.
- The WebView's Safe Browsing and usage statistics are off (manifest): it only shows the own server, and both would report to the WebView's maker.
- Answers to the app's own calls are read up to 100 000 characters, so another service at the address can't fill the memory.
- The password goes to the server once and is not stored. The cookie isn't in any backup
  (`allowBackup="false"`, `data_extraction_rules.xml`).
- Links to other sites leave the WebView and open in their own app. No file access for the page.
- The bridge only listens to the server's own origin, main frame only.

## F-Droid

The app is built to be accepted by F-Droid:

- Only free libraries (AndroidX, Jetpack Compose, Kotlin coroutines), from Google's Maven and Maven Central. No Google Play Services, Firebase, ML Kit, crash reporting or analytics. New libraries must keep it that way.
- No dependency metadata blob in the APK (`dependenciesInfo` off), no network access besides the server the player enters.
- `versionName` and `versionCode` are written out in `app/build.gradle.kts`, so F-Droid's update check (tags) can read them.
- Store texts, icon and changelogs live in `fastlane/metadata/android/` (`en-US`, `de-DE`); `tools/icon.py` also makes the store icon. Screenshots go to `images/phoneScreenshots/`: `1-widgets.png`, `2-game.png`, `3-notifications.png` (a store shows them in this order). None are taken yet; once they are, the README's large picture is put together from them.
- Release builds are meant to be reproducible: the same source gives the same APK, so F-Droid can publish it with our signature.

## Android 17: local network

A server in the home network (a private address, or a name only the router's DNS knows) needs
the runtime permission `ACCESS_LOCAL_NETWORK` on Android 17+. Browsers have it, the app asks for
it: before connecting, the app resolves the server's name; if it leads into the local network
and the permission is missing, Android's dialog shows first (`LocalNetwork.kt`). A connection
that fails with `EPERM` asks too. Public servers never see the dialog.

## Branches and releases

- `main` holds only released versions. Work happens in a branch per version, e.g. `release/v0.2`.
- When a version is done: pull request into `main`, merge, then tag `main` with an annotated tag (`git tag -a v0.2.0 -m "Kwesto Android v0.2.0"`). The tag's text is the release's title; the notes come from the changelog files.
- Before the tag, in the release branch: set `versionName` and `versionCode` in `app/build.gradle.kts` (`0.2.0` → `200`) and write `fastlane/metadata/android/*/changelogs/<versionCode>.txt` (English and German, short, for F-Droid).
- The tag starts `.github/workflows/release.yml`: tests, a check that the tag, `versionName`, `versionCode` and the changelog fit together, then the APK, signed, attached to a GitHub release as `kwesto-v0.2.0.apk`.
- Without a terminal: on GitHub, **Actions → Release → Run workflow**, branch `main`, version `0.2.0`. The workflow does the same checks and build, then tags `main` itself (`v0.2.0`, "Kwesto Android v0.2.0") and makes the release. It refuses a branch other than `main` and a version that is already tagged.
- Bug fix for a released version: branch `fix/v0.2.1` from `main`, same way back, then merge it into the running version branch too.
- Versions follow [Semantic Versioning](https://semver.org/). The version code Android needs: `1.2.3` → `10203` (minor and patch stay below 100).

### The release key

Android only installs an update signed with the same key as the installed app. The key is kept
in four repository secrets (Settings → Secrets and variables → Actions):

| Secret | Content |
|---|---|
| `KWESTO_KEYSTORE_BASE64` | the keystore file (PKCS12), Base64: `base64 -w0 release.p12` |
| `KWESTO_KEYSTORE_PASSWORD` | the keystore's password |
| `KWESTO_KEY_ALIAS` | the key's name in the keystore |
| `KWESTO_KEY_PASSWORD` | the key's password |

Keep a copy of the keystore and its password outside GitHub. Without it no update can ever be
installed over the app again; every user would have to uninstall it first.
