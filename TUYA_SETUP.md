# Tuya / Smart Life devices: setup

Google Home doesn't share Tuya devices linked through Smart Life, such as Tuya Zigbee lamps, with other apps. Nightstand can still switch them by talking to **Tuya's own cloud**, the same service the Smart Life app uses.

For that you need a free **Tuya cloud project**. It gives you two keys, an **Access ID** and an **Access Secret**. Claude can't make the project for you, because it needs your own Tuya developer account. It takes about 10 minutes.

---

## 1. Make a Tuya developer account

1. Open https://iot.tuya.com and sign up (free). You can use the same email as your Smart Life account, but it's a separate account.

## 2. Find your Smart Life region

In the **Smart Life** app, go to **Me → Settings → Account and Security → Region**. You'll need the matching data centre in the next step. If you're not sure which data centre that is, choose the one Tuya suggests for your country. If it's wrong, Nightstand tells you when you connect.

## 3. Create the cloud project

1. In the Tuya console, go to **Cloud → Development → Create Cloud Project**.
2. Fill it in:
   - **Project name:** `Nightstand`
   - **Industry:** Smart Home
   - **Development method:** Smart Home
   - **Data center:** the one for your Smart Life region (step 2)
3. On the next screen (**Authorize API services**), keep **IoT Core** and **Authorization Token Management** in the list, then click **Authorize**.

## 4. Link your Smart Life account

1. Open the project, then the **Devices** tab → **Link App Account** (or **Link Tuya App Account**) → **Add App Account**. A QR code appears.
2. In the Smart Life app, tap **Me**, then the **scan** icon at the top right, and scan the code. Confirm on the phone.
3. If it asks, choose **Automatic link** and **Read, write and manage**.
4. Your devices, including the lamps, now show in the **Devices** tab.

## 5. Copy the keys into Nightstand

1. In the project's **Overview** tab, find **Access ID/Client ID** and **Access Secret/Client Secret**.
2. On the phone: **Nightstand → Smart home → Tuya / Smart Life**.
3. Paste both keys, pick the same **data centre**, and tap **Connect**.

Your lamps then appear on StandBy's Home widget. To choose which 5 show, tap **Devices on StandBy**.

---

## Good to know

- **Keep the Access Secret private.** With it, someone could switch your Tuya devices. Nightstand stores both keys encrypted with a key held in the phone's secure hardware (Android Keystore). They're left out of backups, and Nightstand sends them only to Tuya. **Disconnect** in the same dialog deletes them.
- **Renewing:** Tuya's free plan for cloud projects (the **IoT Core** trial) has to be extended now and then. Nightstand tells you when it runs out. To renew, go to **Cloud → Cloud Services → IoT Core** in the Tuya console and choose **Extend Trial Period**. It's free.
- **How often Nightstand asks Tuya:** every 2 minutes while StandBy is on screen, and right after you tap a switch. Nothing runs while StandBy is closed.
- A device with the same name in Google Home and in Tuya shows only once, using Google's version.
