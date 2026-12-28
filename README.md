<div align="center">

<img src="fastlane/metadata/android/en-US/images/icon.png" width="128" height="128" alt="The app's icon: Kwesto's pixel hero">

# Kwesto for Android

**The pixel RPG for your to-dos, at home on your phone.**<br>
Widgets, reminders without Google, offline ticks. For your own Kwesto server.

[![Release](https://img.shields.io/github/v/release/malikwachter/kwesto-android?style=flat-square&label=release&labelColor=2e1117&color=ffc53d)](https://github.com/malikwachter/kwesto-android/releases/latest)
[![Tests](https://img.shields.io/github/actions/workflow/status/malikwachter/kwesto-android/test.yml?branch=main&style=flat-square&label=tests&labelColor=2e1117)](https://github.com/malikwachter/kwesto-android/actions/workflows/test.yml)
[![License: GPL v3](https://img.shields.io/badge/license-GPL--3.0-ffc53d?style=flat-square&labelColor=2e1117)](LICENSE)
[![Android 8 or newer](https://img.shields.io/badge/android-8%2B-3fcfae?style=flat-square&labelColor=2e1117)](#install)
[![Trackers: none](https://img.shields.io/badge/trackers-none-ffc53d?style=flat-square&labelColor=2e1117)](#how-it-works)
[![Kwesto server](https://img.shields.io/github/v/release/malikwachter/kwesto?style=flat-square&label=server&labelColor=2e1117&color=3fcfae)](https://github.com/malikwachter/kwesto)

[Features](#features) · [Install](#install) · [The server](#the-server) · [How it works](#how-it-works) · [Development](docs/development.md)

<img src="docs/img/screens.png" width="830" alt="The app on three phones: widgets on the home screen, the game, and its notifications">

</div>

## Features

<table>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="docs/img/feature-widgets.png" height="84" alt=""><br>
      <b>Widgets</b><br>
      Nine for your home screen: check quests off, tap habits, watch your pet and tonight's boss.
    </td>
    <td align="center" valign="top" width="33%">
      <img src="docs/img/feature-reminders.png" height="84" alt=""><br>
      <b>Reminders</b><br>
      Notifications without Google push, for dailies, deadlines and the battle. "Done" and "Later" right in them.
    </td>
    <td align="center" valign="top" width="33%">
      <img src="docs/img/feature-offline.png" height="84" alt=""><br>
      <b>Offline</b><br>
      No network? Your ticks wait and are sent later, each for its own day.
    </td>
  </tr>
  <tr>
    <td align="center" valign="top">
      <img src="docs/img/feature-login.png" height="84" alt=""><br>
      <b>Native login</b><br>
      Two-factor codes, up to six accounts, and a lock by fingerprint or PIN if you want one.
    </td>
    <td align="center" valign="top">
      <img src="docs/img/feature-phone.png" height="84" alt=""><br>
      <b>Part of the phone</b><br>
      Shortcuts on the icon, share a text into a new quest, a Quick Settings tile, battles that vibrate.
    </td>
    <td align="center" valign="top">
      <img src="docs/img/feature-small.png" height="84" alt=""><br>
      <b>Small and private</b><br>
      One APK of about 3 MB. No trackers, no Google services.
    </td>
  </tr>
</table>

Everything else it can do: [all features](docs/features.md).

## Install

The recommended way is **[Obtainium](https://obtainium.imranr.dev/)**: it installs the app straight from this repository's
releases and keeps it up to date. Add an app there and paste this address:

```
https://github.com/malikwachter/kwesto-android
```

Or download the APK from the [latest release](https://github.com/malikwachter/kwesto-android/releases/latest) and open it on your phone.

Requirements: Android 8 or newer, and a Kwesto server reachable over **HTTPS**. A certificate from your own
CA works once that CA is installed on the phone (Android settings → Security → Encryption & credentials).

Rather build it yourself? With JDK 21 and the Android SDK it is one line, more in [development](docs/development.md):

```bash
./gradlew assembleDebug    # app/build/outputs/apk/debug/app-debug.apk
```

## The server

The app is a client only: it needs a running **[Kwesto server](https://github.com/malikwachter/kwesto)**, which you host yourself
as a small container. Its README has the quick start. Older servers work too: what a server can't do yet, the app leaves out.

## How it works

You log in natively, once. From then on the game is your server's own page, always in the version your server runs,
and the app adds what a browser can't: widgets, notifications, shortcuts, offline ticks.

No trackers, no ads, no Google services: the app only talks to the server you enter. It never stores your password.
The login is the server's own cookie, kept in the WebView like in a browser; logging out of this device in ⚙ ends it on the server too.

## More

[All features](docs/features.md) · [Development and building](docs/development.md) · [Releases](https://github.com/malikwachter/kwesto-android/releases) · [Kwesto server](https://github.com/malikwachter/kwesto)

<sub>Kwesto for Android is free software under the [GNU General Public License v3.0 or later](LICENSE).</sub>
