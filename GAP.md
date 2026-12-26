# Gaps & Known Limitations

Status of **My Call Log Backup** after the SMTP rewrite (`main` @ `7d26860`).
What works, what doesn't yet, and what to watch out for.

---

## ✅ Fixed in the latest build
- **1.2** First-sync body is capped to 100 rows inline; full data stays in the attachment.
- **2.2** "Allow background running" button requests battery-optimization exemption.
- **2.3** A notification is posted when a backup fails (no longer silent).
- **3.3** The App Password is now stored **encrypted** (Android Keystore / EncryptedSharedPreferences), not plaintext.

Remaining items below are platform limits, policy choices, or require a backend.

---

## 1. Functional gaps

| # | Gap | Impact | Fix effort |
|---|-----|--------|-----------|
| 1.1 | **No new calls → no email.** Hourly job checks, but only sends when there are calls newer than the last backup. | An hour with no calls sends nothing. If you expected a guaranteed email every hour, you won't get one. | Small — add a "send even if empty" toggle. |
| 1.2 | **First sync is huge.** On the very first run (`last_synced = 0`) it sends the *entire* call history — both inline in the body and as the attachment. | First email can be very large / slow; inline body could be rejected by some servers. | Medium — cap inline body size, attachment only for large runs. |
| 1.3 | **Reinstall resends everything.** `last_synced` lives in SharedPreferences and is wiped on uninstall. | After reinstall, the next sync re-sends all old calls. | Medium — persist checkpoint server-side or in a durable store. |
| 1.4 | **UI is English only.** | Non-English users may struggle. | Small — add Hindi `strings.xml`. |

## 2. Reliability gaps

| # | Gap | Impact | Fix effort |
|---|-----|--------|-----------|
| 2.1 | **"Hourly" is not exact.** WorkManager defers under Doze / battery saver; minimum interval is 15 min and timing is best-effort. | Mail may arrive late, not on the dot. | Inherent to Android; a foreground service would be more reliable but more intrusive. |
| 2.2 | **OEM battery killers.** Xiaomi/Oppo/Vivo/Samsung aggressively kill background work. | Scheduled sync may stop until the app is reopened. | Medium — add "disable battery optimization" prompt + autostart guidance. |
| 2.3 | **Failures are silent to the user.** A failed send is only visible in the in-app history list — no notification. | User won't know backups stopped unless they open the app. | Small — post a notification on repeated failure. |
| 2.4 | **Limited retry.** WorkManager retries 3 times then gives up for that cycle. | A long offline period means that cycle's calls wait until the next successful run (they are not lost — checkpoint only advances on success). | Low priority. |

## 3. Security gaps

| # | Gap | Impact | Fix effort |
|---|-----|--------|-----------|
| 3.1 | **Baked App Password is extractable.** If you build with `secrets.properties`, the password is embedded in the APK and can be pulled out by decompiling. | Anyone with the APK can send mail as that Gmail account. | Use a per-device in-app password, or a relay server (see §5). |
| 3.2 | **Public-repo artifact exposure.** The repo is **public**, and public-repo Actions artifacts are downloadable by anyone. A baked-credential APK would leak the password to the world. | **High** if you enable zero-touch on a public repo. | **Make the repo private before baking secrets**, or don't bake. |
| 3.3 | **In-app password stored in plaintext.** When entered in-app, the App Password sits in SharedPreferences unencrypted. | Readable on a rooted device or via backup. | Small — use EncryptedSharedPreferences / Keystore. |

## 4. Setup / build gaps

| # | Gap | Impact | Fix effort |
|---|-----|--------|-----------|
| 4.1 | **Zero-touch CI not wired.** The workflow step that writes `secrets.properties` from GitHub Actions secrets was **not** added (auto-mode blocked it). | A CI build is *not* pre-configured yet; users must enter creds in-app. | Add the YAML step + 3 repo secrets (see README / earlier instructions). |
| 4.2 | **One manual tap is unavoidable.** Android forces the `READ_CALL_LOG` grant; it cannot be auto-granted for a sideloaded app. | "Truly zero interaction" is impossible. | None — Android platform limit. |
| 4.3 | **Debug-signed APK.** CI builds `assembleDebug`. | Fine for sideloading; not Play-ready, and the debug key is not stable across environments. | Add a release signing config if distributing widely. |

## 5. Not implemented (by design / out of scope)

- **Gmail sending limits** (~500/day) — fine for personal use; would break at scale from one sender.
- **Other providers** — SMTP client targets Gmail (STARTTLS :587) only. Outlook/Yahoo would need host/port config.
- **Relay server** — the fully-secure path (no secret in the APK) is a tiny backend the app POSTs to. Not built.
- **Removed on purpose** — hidden app icon and sent-mail deletion were removed to keep this a transparent, consent-based backup tool.

## 6. Testing gap

- **No on-device end-to-end test was run.** This environment has no emulator/`adb`. The code compiles (CI green), but the SMTP send + hourly schedule have not been verified on a real phone. **Please test one real sync before relying on it.**

---

### Priority if you continue
1. **3.2 / 3.1** — make the repo private *before* any baked-secret build. (highest risk)
2. **2.2** — battery-optimization prompt (biggest reliability win).
3. **1.2** — cap the first-sync size.
4. **2.3** — failure notification.
