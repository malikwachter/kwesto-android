# Kwesto for Android

The Android app for [Kwesto](#the-server), the gamified to-do app you host yourself.
Log in to your own Kwesto server once, natively, and play the game as if it were part of the phone.

## Features

- Native login: enter your server's address, then your name and password
- Checks the address first: is a Kwesto server there, which version does it run
- Create a new account right in the app, if the server's admin allows sign-up
- Two-factor login: asks for the 6-digit code from your authenticator app (or a recovery code), if your account has it switched on
- The game itself is the server's own page, logged in, always the version your server runs
- Up to 6 accounts on one phone, also on different servers; one of them plays, you switch in ⚙, with a server from v0.15
- The look follows the server: the status bar takes the page's color scheme
- Import and export of your game work like in the browser
- Battles vibrate (boss hit, critical hit, level-up, new badge; switch in ⚙) and keep the screen on, with a server from v0.7; full screen during a fight with a server from v0.15
- Long press on the icon: "New quest", "New idea", "Today", "Battle"; share text or a link to Kwesto to fill in a new quest or idea (you confirm it), with a server from v0.8 (ideas: v0.15)
- Share a project's tasks as text to any other app, with a server from v0.15
- The app icon in your color scheme's color, if you switch it on (switch needs a server from v0.14)
- Quick Settings tile "New quest"
- Rest time and boost time in the hero widget and the lasting notification
- Links in quest notes open in your browser, the back button works in the page and closes its popups first
- Reminders as notifications, without Google push: evening, morning summary (with today's calendar), dailies, deadlines, the battle and its result; "Done" and "Later" right in the notification; each kind can be switched off in ⚙
- A lasting notification "right now" with what's next today, if you want it
- More notifications: a new badge (shared as a pixel picture), enough gold for your savings goal, a random encounter waiting
- Home screen widgets: "Right now" (check quests off), "Hero" (level, HP, gold, pet), "Pet" (your pet on its meadow, tap it), "Pet & boss" (the quest page's stage, with a server from v0.14), "Boss & encounter" (today's boss, threatened hits, time to the battle, the waiting encounter), "Habits" (tap habits from the home screen, also offline), "Streak" and "Project" (its wall and the days left; both with a server from v0.15)
- Daily backup into a folder you pick (e.g. one Syncthing shares), the last 7 days stay. The file is not encrypted and holds your whole game (with the mood logbook if you use it): a folder that another app syncs takes it off the phone
- Offline: ticks wait without a network and are sent later for their own day; pull down to refresh, a slim bar while the server can't be reached
- Optional app lock: fingerprint, face or the phone's PIN when opening the game, with a server from v0.12
- Logging out in ⚙ (or a login that ran out) brings you back to the native login
- German and English; follows your game's colour scheme (the phone's dark or light mode before the first login)
- Servers in your home network work too (Android 17 asks for the local network permission)
- Small: one APK of about 3 MB, no trackers, no Google services, ready for F-Droid

## Install

Download the APK from the latest release and open it on your phone.
To get updates automatically, add this repository's address to [Obtainium](https://obtainium.imranr.dev/).

Requirements: Android 8 or newer, and a Kwesto server reachable over **HTTPS**. A certificate from your own
CA works once that CA is installed on the phone (Android settings → Security → Encryption & credentials).

## The server

The app is a client only: it needs a running Kwesto server (self-hosted, as a container).
How to host one is described in the server's README.

## How it works

```
Native login ──POST /api/login──► Kwesto server
     │ cookie into the WebView's cookie store
     ▼
WebView ──► the server's page (the whole game)
     └─ small bridge: logged out, page color, file export ──► the app
```

The app never stores your password. The login is the server's own cookie, kept in the WebView like
in a browser; logging out of this device in ⚙ ends it on the server too.

Development, building and releases: [docs/development.md](docs/development.md)

## License

[GPL-3.0-or-later](LICENSE)
