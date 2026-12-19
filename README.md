# My Call Log Backup

Emails your own call log (as a CSV file) to an address you choose, on a schedule. It sends
over standard SMTP using a **Gmail App Password** — no Google Cloud Console, OAuth client, or
SHA-1 registration, so it never fails with `UnregisteredOnApiConsole`.

This is a transparent, personal backup tool: install it on a phone **you own**, the app icon
stays visible, and the main screen shows exactly where backups are sent.

## Get the APK (no Android Studio needed)

1. Push this folder to a GitHub repo.
2. Open the repo's **Actions** tab, run **Build APK** (it also runs on every push).
3. Download the `MyCallLogBackup-apk` artifact, unzip, copy the `.apk` to the phone and install it.

Or open the folder in Android Studio and use Build > Build APK(s).

## Sending setup (one time, ~2 minutes, no Cloud Console)

You need a Gmail **App Password** for the account that will send the mail:

1. On that Google account, turn on 2-Step Verification: https://myaccount.google.com/security
2. Create an App Password: https://myaccount.google.com/apppasswords (name it "Call Log Backup").
3. Copy the 16-character code.

You can supply it one of two ways:

- **Zero-touch (recommended for non-technical users):** copy `secrets.properties.example` to
  `secrets.properties` (git-ignored), fill in `SENDER_EMAIL`, `SENDER_APP_PASSWORD`, and
  `DEFAULT_DESTINATION`, then build. The installed app needs no typing — it is ready to sync.
- **In-app:** leave `secrets.properties` out and type the sending Gmail, the App Password, and
  the destination email on the main screen.

## Using the app

1. First launch: read the rationale screen, tap Continue, allow call log access (one tap — Android
   requires this and it cannot be auto-granted).
2. The app auto-schedules a **Daily** background backup. Change it to Every 6 hours or Manual, or
   tap **Sync Now** anytime.

Each sync sends only calls newer than the last successful backup.

## Security note

If you bake the App Password into the build (`secrets.properties`), it is embedded in the APK and
could be extracted from the file. Only distribute such a build to devices you control, and revoke
the App Password anytime from your Google account. For a build with no embedded secret, use the
in-app entry option instead. The call log permission is restricted by Google Play, so this app is
meant for sideloading.
