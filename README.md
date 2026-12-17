<div align="center">

> **简体中文版**：内置中文、中英一键切换、支持在线下载其他语言包 → [README-zh.md](README-zh.md)
>
> Chinese edition: built-in Simplified Chinese, instant EN/中文 switch, downloadable language packs → [README-zh.md](README-zh.md)

# Nightstand

**A StandBy-style bedside clock for Android.**
Put your phone on the charger, turn it on its side, and it becomes a beautiful night-stand display, even over the lock screen.

[![Latest release](https://img.shields.io/github/v/release/Chenul-Thenuwara/StandBy?label=download&style=for-the-badge)](https://github.com/Chenul-Thenuwara/StandBy/releases/latest)
![Android 10+](https://img.shields.io/badge/Android-10%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)
[![MIT licence](https://img.shields.io/badge/licence-MIT-white?style=for-the-badge)](LICENSE)

<img src="docs/screenshots/widgets.jpg" alt="Widgets view: an analog clock next to a Now Playing card" width="820">

</div>

---

## Contents

- [Screenshots](#screenshots)
- [Features](#features)
- [Install](#install)
- [Setup on Xiaomi, Redmi and POCO](#setup-on-xiaomi-redmi-and-poco-hyperos--miui)
- [Everyday use](#everyday-use)
- [Building from source](#building-from-source)
- [Contributing](#contributing)
- [Publishing a release](#publishing-a-release)
- [Privacy](#privacy)
- [Credits and licence](#credits-and-licence)

## Screenshots

### Clock faces

Swipe up or down on the clock to change the style. Long-press it to pick a colour, a font and a look.

| Solar: the sky follows the real sun | |
|---|---|
| <img src="docs/screenshots/solar-day.jpg" alt="Solar clock at midday"> | <img src="docs/screenshots/solar-dusk.jpg" alt="Solar clock at dusk"> |
| <img src="docs/screenshots/solar-night.jpg" alt="Solar clock at night with stars"> | <img src="docs/screenshots/world.jpg" alt="World clock with a 3D globe"> |
| **Analog** | **Digital** (Tall font, Outline look) |
| <img src="docs/screenshots/analog.jpg" alt="Analog clock"> | <img src="docs/screenshots/digital-outline.jpg" alt="Digital clock in an outline font"> |
| **Float** (Script font, gradient colours) | **Fonts, looks and colours** |
| <img src="docs/screenshots/float-script.jpg" alt="Float clock in a script font"> | <img src="docs/screenshots/font-picker.jpg" alt="Font, look and colour picker"> |

### Now Playing and night mode

| Full-screen player | Night mode (dim red in a dark room) |
|---|---|
| <img src="docs/screenshots/now-playing.jpg" alt="Full-screen Now Playing player"> | <img src="docs/screenshots/night-mode.jpg" alt="Clock in dim red night mode"> |

### Settings

<p>
<img src="docs/screenshots/settings.jpg" alt="Settings: setup checklist" width="270">
&nbsp;
<img src="docs/screenshots/settings-widgets.jpg" alt="Settings: Now Playing and widgets" width="270">
</p>

> The screenshots were taken on an emulator with a made-up demo song.

## Features

Nightstand has three views. Swipe left or right to move between them.

| View | What you see | Gestures |
|---|---|---|
| **Widgets** | Two Smart Stacks side by side: Clock, Now Playing, Calendar, Up Next, Weather, Home, Photos, Battery, Alarm, World Clock, and Date & Moon. | Swipe up or down on a stack to flip widgets. Long-press a stack to add, remove or reorder widgets, or to turn Smart Rotate on or off. |
| **Photos** | The photos you choose, as a slow-moving photo frame, with the time in the corner. | Swipe up or down for the next or previous photo. Tap to hide or show the time. |
| **Clock** | Five clock faces (see below). | Swipe up or down to change the face. Long-press to change the colour, font and look. |

### Clock faces

- **Digital**: big, simple digits.
- **Analog**: a classic dial with the date beside it.
- **World**: a realistic globe centred on where you are. Day and night sweep across it with the real sun: satellite colours by day, city lights by night, with country borders. Drag it to spin the whole Earth, and when you let go it springs back to your location. Your cities are listed beside it with their time difference.
- **Solar**: a landscape whose sky follows the real sun. It shows sunrise colours, drifting clouds, the moon in its real phase and stars at night, with sunrise and sunset times.
- **Float**: big, soft digits in a gradient that slowly moves.

Digital, Float and Solar come in **13 fonts**: Classic, Thin, Heavy, Serif, Tall, Rounded, Deco, Retro, Future, Stencil, Script, Mono and Pixel. Digital and Float can also be drawn **solid**, as an **outline**, or with a soft **glow**.

### Now Playing

- When Apple Music, Spotify, or any other music app starts playing, a full-screen player opens. It has:
  - big album art
  - a progress bar you can drag
  - previous, play/pause and next buttons
  - the music app's own extra buttons, such as Spotify's **Liked Songs** heart
  - a volume bar. When you cast to a speaker, such as a Nest speaker, it sets the speaker's volume.
- In **Settings → Now Playing → Music app**, choose **Apple Music first**, **Spotify first**, or **Any app**. This decides which app's music shows when more than one app is playing.
- **Lyrics**, timed to the song:
  - The line being sung lights up. Tap a line to jump to it.
  - Tap the speech-bubble button to switch between the lyrics and the big controls.
  - The lyrics come from [LRCLIB](https://lrclib.net), a free lyrics database, because Apple Music and Spotify don't share their own lyrics with other apps. Spotify's ads and podcast episodes are skipped.
- When the player is closed, a quiet line in the bottom-left corner shows the song and artist. Tap it to open the player again.

### Widgets

- **Calendar** and **Up Next** show your Google Calendar events. Tap an event to open it.
- **Alarm** shows your next Google Clock alarm. It skips calendar reminders and other clock apps' alarms, such as Xiaomi Clock's Bedtime. Android shares only one "next alarm", so while a calendar reminder is ahead of yours the widget says so, and shows your alarm again once the reminder has passed.
- **Weather** shows the current weather and the forecast from [Open-Meteo](https://open-meteo.com). It needs no account and no API key. The card is a moving picture of the sky: sun, moon and stars, drifting clouds, fog, drizzle, rain, freezing rain, snow, hail and thunderstorms. At night it holds still.
- **Disaster alerts**: when there's a cyclone, earthquake, tsunami warning, flood, volcano or wildfire near you, the Weather card says so and shows it. Alerts come from [GDACS](https://www.gdacs.org) (UN and European Commission) and the [tsunami warning centers](https://www.tsunami.gov). The forecast adds hurricane-force wind, gales, blizzards, heavy rain with flood and landslide risk, extreme heat and extreme cold. Nightstand downloads the worldwide lists and checks them on the phone, so your location isn't sent. You can turn this off. Always follow your local authorities' warnings.
- **Home** shows switches for your smart-home devices:
  - **Google Home** lights, plugs and fans. These need the setup in [GOOGLE_HOME_SETUP.md](GOOGLE_HOME_SETUP.md).
  - **Tuya / Smart Life** devices, using your own free Tuya cloud keys. See [TUYA_SETUP.md](TUYA_SETUP.md).
  - **Hey Google**, which starts your voice assistant already listening.
- **Battery** shows the charge, and while charging, when it'll be full ("Full by 6:40"). It uses Android's estimate when that makes sense, and otherwise works it out from how fast the battery is charging.
- **Photos**, **World Clock**, and **Date & Moon**.

### Also included

- **Night mode**: in a dark room everything turns dim red. It uses the light sensor, or a schedule, or stays on all the time.
- **Bedtime mode** (off until you turn it on in **Settings → Display**): at night, after 2 minutes without a touch, the screen goes black except for a small, dim clock that moves now and then. The first tap brings everything back. It steps aside for a running timer and for the sunrise before an alarm.
- **Alarms and timers**:
  - When an alarm rings, StandBy shows the time in huge digits with big **Snooze** and **Stop** buttons. When a timer runs out, it shows **Stop** and **+1 min**. These are the clock app's own buttons, so this works with Google Clock and other clock apps.
  - Night mode's red and dimming let go while it rings, so you can see what you're pressing.
  - **Sunrise before alarms**: for the 10 minutes before your alarm, a warm light rises from the bottom of the screen and slowly gets brighter, like the sun coming up. You can turn it off in **Settings → Display**.
  - StandBy never opens on top of the clock app's own alarm screen. Once the alarm stops and the phone is still docked, StandBy comes back.
  - **Running timers** show as a bar at the top with the time left, counting down, and the clock app's own **Pause** / **Resume**, **+1 min** and **Reset** buttons. With several timers, it shows the one that ends first. Tap the bar to open the clock app.
- **Notifications** slide in at the top. They follow your lock-screen privacy settings, and message text stays hidden unless you turn it on. While **Do Not Disturb** is on they stay off StandBy (you can change this in **Settings → Display**).
- **Calls**:
  - When a call comes in, StandBy shows the caller in big letters, with **Answer** and **Decline** buttons. This works for phone calls and for apps like WhatsApp, Telegram and Meet.
  - During a call, a bar at the top shows who you're talking to and for how long, with a **Hang up** button. Tap the bar to open the call app.
  - StandBy never opens on top of a call. When the call ends and the phone is still docked, StandBy comes back.
  - No phone permission is needed: Nightstand reads the call app's own notification, so it uses the same notification access as Now Playing.
- **Made for OLED screens**: a pure black background, burn-in protection that moves everything a few pixels now and then, and a slow 30 Hz refresh while you're not touching the screen.
- It always stays in landscape and keeps clear of the selfie camera, whichever way the phone is turned.
- It also opens when the phone lies face up on a wireless charging pad. You can turn this off in **Settings → When to open**.
- It closes when you unplug the phone or pick it up.
- A quick-settings tile called **Nightstand**.
- A plain black-and-white look for the app itself.

## Install

Nightstand isn't on the Play Store. You install the APK file from this project's GitHub **Releases** page, or from the website, **[nightstand.dev](https://nightstand.dev)**.

**Requirements:** Android 10 or newer. It was made and tested on a Redmi Note 13 Pro+ 5G (HyperOS), and works on other phones too.

### Option 1: on the phone (easiest)

1. On your phone, open the **[latest release](https://github.com/Chenul-Thenuwara/StandBy/releases/latest)**.
2. Under **Assets**, tap **`Nightstand.apk`** to download it.
3. Open the downloaded file, from the notification or from the **Downloads** folder in your Files app.
4. If Android says that your browser or Files app isn't allowed to install apps, tap **Settings**, turn on **Allow from this source**, and go back.
5. Tap **Install**. If Google Play Protect asks about an unknown app, tap **More details**, then **Install anyway**. Play Protect asks this for any app that doesn't come from the Play Store.
6. Open **Nightstand** and go through the **Setup** list from top to bottom. Every row opens the right settings screen.

### Option 2: from a computer, with adb

1. Turn on **USB debugging** on the phone. To do that, tap **Settings → About phone → OS version** 7 times, then go to **Additional settings → Developer options**.
2. Download `Nightstand.apk` from the [latest release](https://github.com/Chenul-Thenuwara/StandBy/releases/latest).
3. Connect the phone with a USB cable and run:

```powershell
adb install -r Nightstand.apk
```

### Updating

From version 1.21, Nightstand updates itself from this project's GitHub Releases:

- It checks for a new release when you open the app, and about twice a day in the background while StandBy is set up. You can turn this off in **Settings → Updates**, or tap **Check now**.
- When there's a new version, a card at the top of the app (and a notification) says so. Tap **Update**.
- The first time, Android asks you to let Nightstand **install unknown apps**. Turn on **Allow from this source** and go back. Nightstand downloads the update and Android asks **"Update this app?"** Tap **Update**.
- Before installing, Nightstand checks that the download is a newer Nightstand signed with the same key as yours. If it isn't, it won't install it.
- Your settings stay.

On 1.20 or older, install the new `Nightstand.apk` from Releases by hand once, the same way as a first install. After that it updates itself. Every release is signed with the same key, so Android accepts it as an update.

> If Android says **"App not installed"** or **"package conflicts"**, you have a copy signed with a different key, for example one you built yourself. Uninstall that copy first, then install again.

## Setup on Xiaomi, Redmi and POCO (HyperOS / MIUI)

Xiaomi phones block background pop-ups by default. StandBy needs all of these to open by itself:

1. **Now Playing access** (notification access) lets the app see what's playing.
   - If the switch is greyed out ("Restricted setting"), do this and then try again:
     1. Go to **Settings → Apps → Manage apps → Nightstand**.
     2. Tap **⋮** at the top right.
     3. Tap **Allow restricted settings**.
2. **Notifications**: set to **Allow**.
3. **Display pop-up windows** (also called "Display over other apps"): set to **Allow**.
4. **Other permissions**: set **Show on Lock screen** and **Open new windows while running in the background** to **Allow**.
5. **Battery saver**: set to **No restrictions**.
6. **Autostart**: turn **on**.
7. Open **Recents**, long-press **Nightstand**, and tap the **lock icon** so the phone never closes it.
8. Optional permissions for the widgets:
   - **Calendar**: for the Calendar and Up Next widgets.
   - **Location**: for the weather. You can pick a city instead.

To check that it works:

1. Tap **Test pop-up** in the app.
2. Lock the phone within 5 seconds.
3. StandBy should appear over the lock screen.

On other phones the steps are similar but fewer. The Setup list in the app shows what's still missing.

## Everyday use

- Charge the phone on its side while it's locked or the screen is off. StandBy opens after the **Wait before opening** delay, which is 2 seconds by default.
- To leave StandBy, press Back or swipe home, unplug the phone, or pick it up.
- To open StandBy at any time, tap **Show now** in the app, or use the quick-settings tile.

## Building from source

**You need:**

- [Android Studio](https://developer.android.com/studio), using its bundled JDK.
- Android SDK platform **37.2**. Install it with `sdkmanager "platforms/android-37.2"`.

**Build a debug APK** (no signing key needed):

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :app:assembleDebug
```

The APK is written to `app\build\outputs\apk\debug\app-debug.apk`. Debug builds also have test hooks for the emulator (a fake song, a fake time of day for the Solar clock, and fake smart-home devices). See `app/src/debug`.

**Build a release APK:**

1. Make your own signing key, for example with Android Studio's **Build → Generate Signed App Bundle or APK**, and save it as `keystore/nightstand-release.jks`.
2. Create `keystore.properties` in the project folder:
   ```properties
   storeFile=keystore/nightstand-release.jks
   storePassword=…
   keyAlias=…
   keyPassword=…
   ```
3. Run:
   ```powershell
   .\gradlew.bat :app:assembleRelease
   ```
   The APK is written to `app\build\outputs\apk\release\app-release.apk`.

`keystore/`, `*.jks` and `keystore.properties` are git-ignored. **Never commit them, and keep a backup.** Android only accepts updates signed with the same key.

**About the Google Home SDK:** it isn't on Google's public Maven repository, so it sits in the `home-sdk` folder as a local Maven repository, unpacked from Google's download. To update it, download a newer SDK from <https://developers.home.google.com/apis/android/sdk>, unpack it there, and change the version in `app/build.gradle.kts`. Google Home switches in your own build need your own Google Cloud project. See [GOOGLE_HOME_SETUP.md](GOOGLE_HOME_SETUP.md).

**Project layout:**

```
app/src/main/java/app/nightstand/
├── core/      settings, permissions, posture (on its side, charging, still)
├── data/      weather, sun and moon, calendar, alarm, photos
├── media/     now playing, lyrics, notifications
├── home/      Google Home and Tuya smart-home switches
├── standby/   the StandBy screen: clock faces, widgets, player, photos
└── ui/        theme, shared components, settings screen
```

## Contributing

Contributions are welcome. Read **[CONTRIBUTING.md](CONTRIBUTING.md)** first.

| Branch | What it's for |
|---|---|
| `dev` | Ongoing work. Open pull requests against `dev`. |
| `main` | Released code only. It changes only when `dev` is merged in for a release. |

Pull requests from outside contributors that target `main` are moved to `dev` automatically.

## Publishing a release

Releases are how people get the app, so each one carries a signed `Nightstand.apk`. Installed copies look for the **latest release** and its `.apk` asset, so every release needs both a `vX.Y` tag and a `Nightstand.apk` asset, or the app won't find it.

1. Merge `dev` into `main`.
2. Raise `versionCode` (by 1) and `versionName` in `app/build.gradle.kts`.
3. Build and check the signed APK:
   ```powershell
   .\gradlew.bat :app:assembleRelease
   Copy-Item app\build\outputs\apk\release\app-release.apk Nightstand.apk
   ```
4. Commit, then tag and publish with the [GitHub CLI](https://cli.github.com):
   ```powershell
   git tag v1.26
   git push origin main --tags
   gh release create v1.26 Nightstand.apk --title "Nightstand 1.26" --generate-notes
   ```
   Or, on GitHub, go to **Releases → Draft a new release**, pick the tag, and drag `Nightstand.apk` into the assets box.

`Nightstand.apk` is git-ignored: it's attached to the release, not stored in the code.

## Privacy

- There are no ads, no analytics and no account.
- Nothing leaves the phone except:
  - the **weather** lookup. It uses only your approximate location, or the city you pick.
  - the **disaster alerts** check, which downloads the worldwide GDACS and tsunami warning lists (you can turn it off). Your location isn't sent.
  - the **lyrics** lookup. It sends only the song's name, artist, album and length, and each song is looked up once.
  - the **Google Home** and **Tuya** connections, if you turn them on.
  - the **update check**, which asks GitHub for this project's latest release (you can turn it off). Updates are downloaded from GitHub only.
- Tuya keys are stored encrypted with the Android Keystore, left out of backups, and sent only to Tuya.
- Photos: Nightstand only sees the photos you choose, and keeps its own small copy of each so they show offline.
- Google backup saves only Nightstand's settings.

## Credits and licence

Nightstand is released under the **[MIT Licence](LICENSE)**.

It is an independent project, inspired by the idea of a bedside StandBy mode. It isn't affiliated with Apple or Google. Its icons are drawn in code.

Third-party parts keep their own licences:

- **Clock fonts** from [Google Fonts](https://fonts.google.com), under the SIL Open Font License 1.1: DM Serif Display, Bebas Neue, Comfortaa, Poiret One, Righteous, Orbitron, Big Shoulders Stencil, Pacifico, Space Mono and VT323. Their licence texts are in [`app/src/main/assets/licenses/fonts`](app/src/main/assets/licenses/fonts). Classic, Thin and Heavy use the phone's own font.
- **World clock globe**: NASA's Blue Marble and Black Marble images, and [Natural Earth](https://www.naturalearthdata.com) country borders. These are all in the public domain.
- **Google Home APIs SDK** (`home-sdk/`) by Google, under Google's own terms. It isn't covered by the MIT licence.
- **Data services**: weather by [Open-Meteo](https://open-meteo.com) (CC BY 4.0), disaster alerts by [GDACS](https://www.gdacs.org) and the [U.S. Tsunami Warning System](https://www.tsunami.gov), and lyrics by [LRCLIB](https://lrclib.net).
