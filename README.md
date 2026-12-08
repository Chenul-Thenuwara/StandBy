# Nightstand

A StandBy-style bedside display for Android, made for the **Redmi Note 13 Pro+ 5G** (works on any phone with Android 10 or newer).

Put the phone on the charger, turn it on its side, and leave it still. Nightstand opens a full-screen landscape display, even on the lock screen.

## What it does

| View | What you see | Gestures |
|---|---|---|
| **Widgets** | Two Smart Stacks side by side: Clock, Now Playing, Calendar, Up Next, Weather, Home, Photos, Battery, Alarm, World Clock, and Date & Moon | Swipe up or down on a stack to flip widgets. Long-press a stack to add, remove or reorder widgets, or to toggle Smart Rotate. |
| **Photos** | Your photos as a slow-moving photo frame, with the time in the corner | Swipe up or down for the next or previous photo. Tap to hide or show the time. |
| **Clock** | Five styles: Digital, Analog, World (a live globe with day and night), Solar (the sky follows the real sun), and Float | Swipe up or down to change the style. Long-press to change the colour. |

Swipe left or right to move between the three views.

**Now Playing**
- When Apple Music (or any other music app) starts playing, a full-screen player opens with:
  - big album art
  - a progress bar you can drag
  - previous, play/pause and next
  - a volume bar (when you cast to a speaker, such as a Nest speaker, it sets the speaker's volume)
- **Lyrics**, timed to the song:
  - The line being sung lights up, and you can tap a line to jump to it.
  - Tap the speech-bubble button to switch between lyrics and the big controls.
  - Apple Music doesn't share its own lyrics with other apps, so they come from [LRCLIB](https://lrclib.net), a free lyrics database. Most songs are there. The button is dimmed when a song has none.
- When the player is closed, a small bubble at the top shows the song (unless the music widget is already on screen). It goes away once the music has been paused for 10 minutes. Tap it to open the player.
- Swipe down, or tap the arrow, to close the player.

**Smart home (Home widget)**
- **Switches for your Google Home devices:**
  - In Nightstand settings, under **Smart home**, tap **Connect Google Home**.
  - Google asks you to pick your home and allow access.
  - The Home widget then shows up to 5 lights, plugs, fans and other on/off devices. Tap one to turn it on or off, with no need to unlock.
  - **Devices on StandBy** in settings picks which ones show, and in what order. **All devices** opens Google Home for everything else.
- **Hey Google** (the mic button) starts your voice assistant (Gemini or Google Assistant) already listening. Say things like "Turn off the bedroom light" or "Set the AC to 24".
- Before you connect, the widget has two buttons: **Devices** opens Google Home, and **Hey Google** works as above. Opening another app asks you to unlock first.
- Switches need the one-time Google Cloud setup in [GOOGLE_HOME_SETUP.md](GOOGLE_HOME_SETUP.md), which is done for this copy of the app.

**Google Calendar, Clock and Photos**
- **Calendar** and **Up Next** show your Google Calendar events:
  - Calendar sync must be on for your Google account (Settings → Accounts → Google).
  - Calendars you hide in Google Calendar stay hidden here.
  - New or changed events appear within a few seconds of syncing.
  - Tap an event to open it in Google Calendar. Tap the Calendar widget to open today.
- **Alarm** shows your next alarm from Google Clock (or any clock app):
  - It updates as soon as you set or turn off an alarm, and shows which app set it.
  - Tap it to open that alarm. With no alarm set, tapping opens Google Clock's alarms.
- **Photos** can show pictures from Google Photos, including albums that are only in the cloud:
  1. In Nightstand settings, go to **Photos → Show photos from** and pick **Google Photos**.
  2. Tap **Choose photos**. Google Photos opens.
  3. Open an album, tick the photos you want, and tap **Done**. Tap **Add more photos** later to add more.
  - Nightstand keeps its own small copy of each photo (up to 500), so they show offline and Nightstand needs no photo access.
  - **Clear** removes Nightstand's copies only. Your Google Photos library isn't touched.

**Night mode**
- In a dark room, everything turns dim red, using the light sensor.
- It can also follow a schedule, or stay on all the time.

**Notifications**
- New notifications slide in at the top. Tap one to unlock the phone and open it.
- Message text stays hidden unless you turn on "Show notification text".

**Also included**
- A charging indicator.
- Burn-in protection: everything shifts a few pixels now and then.
- StandBy closes when you unplug the phone or pick it up.
- A quick-settings tile called "Nightstand".

## Install on the phone

1. Copy `Nightstand.apk` to the phone, for example with a USB cable, Google Drive or Quick Share.
2. Tap the file to install it. If the phone asks, allow installing apps from that source ("Install unknown apps").
3. Open **Nightstand** and go through the **Setup** list from top to bottom. Every row opens the right settings screen.

If USB debugging is on, you can install from a computer instead:

```powershell
adb install -r Nightstand.apk
```

## Setup on Xiaomi, Redmi and POCO (HyperOS / MIUI)

Xiaomi blocks background pop-ups by default. All of these are needed for StandBy to open by itself:

1. **Now Playing access** (notification access) lets the app see what Apple Music is playing.
   - If the switch is greyed out ("Restricted setting"), do this, then try again:
     1. Go to **Settings → Apps → Manage apps → Nightstand**.
     2. Tap **⋮** (top right).
     3. Tap **Allow restricted settings**.
2. **Notifications**: set to **Allow**.
3. **Display pop-up windows** (also called "Display over other apps"): set to **Allow**.
4. **Other permissions**: set **Show on Lock screen** and **Open new windows while running in the background** to **Allow**.
5. **Battery saver**: set to **No restrictions**.
6. **Autostart**: turn **on**.
7. Open **Recents**, long-press **Nightstand**, and tap the **lock icon** so the phone never closes it.
8. Optional permissions for the widgets:
   - **Calendar**: for the Calendar and Up Next widgets.
   - **Location**: for weather. You can pick a city instead.
   - **Photos**: for the Photos view and the Photos widget. Not needed if you choose photos from Google Photos instead.

To check that it works:
1. Tap **Test pop-up** in the app.
2. Lock the phone within 5 seconds.
3. StandBy should appear over the lock screen.

## Everyday use

- Charge the phone on its side while it's locked or the screen is off. StandBy opens after the "Wait before opening" delay (2 seconds by default).
- To leave, press Back or swipe home, unplug the phone, or pick it up.
- To open StandBy at any time, tap **Show now** in the app or use the quick-settings tile.

## Building from source

- Requirements:
  - Android Studio, using its bundled JDK
  - Android SDK platform **37.2**, installed with `sdkmanager "platforms/android-37.2"`
- The Google Home SDK is not on Google's public Maven repository. It sits in the `home-sdk` folder (a local Maven repository unpacked from Google's download). To update it, download a newer SDK from https://developers.home.google.com/apis/android/sdk, unpack it there, and change the version in `app/build.gradle.kts`.
- Build:
  ```powershell
  $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
  .\gradlew.bat :app:assembleRelease
  ```
  The APK is written to `app\build\outputs\apk\release\app-release.apk`.
- Signing:
  - Release builds are signed with `keystore/nightstand-release.jks`. Its password is in `keystore.properties`.
  - Both files are private and git-ignored. **Keep them safe:** Android only accepts updates signed with the same key.

## Notes

- Nightstand is an independent app. Its name, icon and look are original: the icons are drawn in code and the app uses the phone's own fonts. It is not affiliated with Apple.
- To rename the app, change `app_name` in `app/src/main/res/values/strings.xml`.
- Weather comes from [Open-Meteo](https://open-meteo.com) (free, no account). Only your approximate location is used, or the city you pick.
- Lyrics come from [LRCLIB](https://lrclib.net). Only the song's name, artist, album and length are sent, and each song is looked up once (the answer is kept on the phone). Turn off **Lyrics** in Settings to stop these lookups.
- Smart home switches talk to your devices through Google Play services (Google's Home APIs), only after you connect and only to the home you pick.
- There are no ads and no analytics. Nothing leaves the phone except the weather and lyrics lookups, and the Google Home connection if you turn it on.
