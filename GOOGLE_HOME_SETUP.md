# Google Home device switches: setup

> **Status:** done. The SDK (version 1.12, `play-services-home` 17.12.0) is in `home-sdk/`, and the OAuth client for `app.nightstand` is created. This page is kept for reference, for example if you change the signing key or make a new Cloud project.

Nightstand can show real on/off switches for your lights, plugs and other devices, right on the Home widget. To do that it uses Google's **Home APIs**.

Google only gives the Home APIs to developers who sign in and accept its terms, so **you** need to do the three parts below. Claude can't do them for you, because they need your Google account. When you're done, tell Claude, and it will build the switches.

Each part takes about 5 to 10 minutes. You don't need to pay anything.

---

## Part 1: Download the Home APIs SDK

1. On your computer, open this link and sign in with your Google account:
   https://developers.home.google.com/apis/android/sdk
2. Read and accept the terms (if it asks).
3. Download the **Android SDK** (a `.zip` or `.aar` file).
4. Make a folder called `home-sdk` inside the project folder, and put the download in it:
   `C:\Github\StandBy\home-sdk\`

## Part 2: Allow Nightstand to sign in to Google Home

This tells Google that the app called `app.nightstand`, signed with your key, may ask for access to your home.

1. Open the Google Cloud console: https://console.cloud.google.com
2. Make a project. Any name works, for example `Nightstand`.
3. Set up the sign-in screen:
   1. Go to **APIs & Services → OAuth consent screen**.
   2. Choose **External**, then fill in the app name (`Nightstand`) and your email.
   3. Skip **Scopes**: don't add any.
   4. Under **Test users**, add **your own Google account** (the one your Google Home uses).
   5. Leave the app in **Testing**. You don't need to publish it.
4. Create the app's key:
   1. Go to **APIs & Services → Credentials → Create credentials → OAuth client ID**.
   2. For **Application type**, choose **Android**.
   3. For **Package name**, enter:
      ```
      app.nightstand
      ```
   4. For **SHA-1 certificate fingerprint**, enter this one, which belongs to the Nightstand.apk you install:
      ```
      E1:CB:F0:A0:BC:69:AD:D3:1D:17:3E:EF:BE:C0:24:30:96:EB:0F:40
      ```
   5. Click **Create**. You don't need to download anything from here.

## Part 3: Check your home

- Your devices must already be in the **Google Home** app, in a home you own or are a member of.
- **Matter** devices (most new plugs and bulbs) need a Google hub, such as a Nest Hub, Nest Mini, Nest Audio or Chromecast with Google TV.
- Devices from other brands' apps (linked through "Works with Google Home") may or may not show up. Google's Home APIs support fewer of them. Matter and Nest devices work best.

---

## Then

Tell Claude something like **"I downloaded the Home SDK"**. Claude will:

1. Add the SDK to the project.
2. Build the device switches on the Home widget: tap to turn a light or plug on or off.
3. Add a **Connect Google Home** button in Nightstand settings. The first time, Google asks you to pick your home and allow access.

Until then, the Home widget still works: **Devices** opens Google Home, and **Hey Google** controls everything by voice.
