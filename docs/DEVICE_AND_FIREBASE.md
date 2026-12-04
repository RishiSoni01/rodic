# Connect a phone and configure push

## Android phone

1. On the phone, open **Settings → About phone** (sometimes **Software information**) and tap **Build number** seven times. Enter your phone PIN if requested.
2. Open **Developer options**, enable **USB debugging**, then connect the phone to this computer with a data-capable USB cable.
3. Unlock it and accept **Allow USB debugging** for this computer. Do not enable OEM unlocking or unlock the bootloader; neither is needed.
4. Run `adb devices -l`. The phone should say `device`; `unauthorized` means the on-phone prompt still needs acceptance.
5. Install the APK with `adb -s YOUR_PHONE_SERIAL install -r artifacts/rodic-demo.apk`. This preserves app data. Do not uninstall or clear its storage if evidence is pending.
6. On first sign-in, use `http://YOUR_COMPUTER_LAN_IP:8080` on the same trusted Wi-Fi, then sign in as `engineer` using `RodicDemo!2026`. Allow camera, location and notification permissions when prompted. The first successful server connection is pinned for this installation.

Use [Android's hardware-device guide](https://developer.android.com/studio/run/device) and [developer-options guide](https://developer.android.com/studio/debug/dev-options) if your manufacturer's menu differs. Follow [DEMO.md](../DEMO.md) on the phone; emulator scripts reboot and modify networking and must not be pointed at a personal phone automatically.

## Firebase

1. Open the [Firebase console](https://console.firebase.google.com/), create or select your own project, and add an **Android app** with package name **`com.rodic.site`**.
2. Download **google-services.json** from the Android app setup. Save it outside the source repository.
3. Under **Project settings → Service accounts → Firebase Admin SDK**, choose **Generate new private key**. Save the downloaded JSON outside the repository. Do not paste its contents into chat or commit it.
4. Configure using the two local paths:

```sh
python3 scripts/configure_firebase.py \
  --android /absolute/path/google-services.json \
  --service-account /absolute/path/service-account.json
docker compose -f compose.yaml -f compose.firebase.yaml up -d --build
cd android
./gradlew assembleDebug
```

The helper validates that the Android package and Firebase project match. Android receives only its public client configuration. The service-account file remains outside the repository. A private copy is installed into the external Docker volume `rodic_firebase_credentials`, owned by the backend UID with mode0600, and mounted read-only. No service-account contents are written into the repository, including ignored directories.

Install the newly built APK, open it while online, allow notifications, and sync so the token reaches the backend. Assign a fresh RFI to that engineer using the administrator portal. The notification dispatcher runs every30seconds. Verify receipt and that tapping the notification opens the assigned RFI. Firebase availability, Google Play services, notification permissions, internet and matching project configuration are required.

Official references: [Android Firebase setup](https://firebase.google.com/docs/android/setup), [server credentials](https://firebase.google.com/docs/admin/setup), and [unregistered-token handling](https://firebase.google.com/docs/reference/admin/error-handling). Tests using a fake sender verify queue behavior; they do not prove actual FCM delivery.
