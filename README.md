# My Call Log Backup

Emails your own call log (CSV) to an address you choose, using the Google account already signed in on the phone. No password is entered or stored.

## Get the APK (no Android Studio needed)

1. Create a new GitHub repo and push this folder to it.
2. Open the repo's **Actions** tab, run **Build APK** (it also runs on every push).
3. Download the `MyCallLogBackup-apk` artifact, unzip, copy `app-debug.apk` to the phone and install it.

Or open the folder in Android Studio and use Build > Build APK(s).

## One-time Google setup (required for sending mail)

Google only lets an app send Gmail after the app is registered. This is free and takes about 5 minutes.

1. Go to https://console.cloud.google.com and create a project.
2. APIs & Services > Library > enable **Gmail API**.
3. APIs & Services > OAuth consent screen: User type **External**, fill the app name and your email, add the scopes `.../auth/gmail.send` and `.../auth/gmail.modify`, and add **your own Gmail address under Test users**. Leave it in Testing mode.
4. APIs & Services > Credentials > Create credentials > **OAuth client ID** > type **Android**:
   - Package name: `com.example.calllogbackup`
   - SHA-1: the signing certificate SHA-1 for the APK you install. Get it with `gradle signingReport` for a local build.

Note: in Testing mode Google expires the approval after 7 days; if an action needs access again, approve it when prompted. Publishing the consent screen avoids this.

## Using the app

1. First launch: read the rationale screen, tap Continue, allow call log access.
2. Enter the destination email, tap **Choose Google account** and approve the requested Gmail access.
3. Pick Daily / Every 6 hours / Manual only, or tap **Sync Now**.
4. After a successful send, the app automatically moves that backup email to Gmail Trash. To clear older app backup emails, tap **Clear App Sent Emails** and confirm. Other sent messages are untouched.
5. To hide the launcher icon, add **Open My Call Log Backup** to Quick Settings first, then tap **Hide App Icon**. The tile can reopen the app. Hiding the icon does not prevent uninstalling the app from Android Settings or Play Store.

Each sync sends only calls newer than the last successful backup.

## Notes

- Signing keys are excluded from Git. Debug builds use Android's local debug key; release builds need to be signed separately.
- The GitHub Actions runner creates its own debug signing key. If installing its APK, register the SHA-1 for that build with your Android OAuth client; after a new runner build, the key can change.
- Google Play restricts the call log permission; this app is meant for sideloading.
