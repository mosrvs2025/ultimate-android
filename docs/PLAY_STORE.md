# Google Play

Written 1 January 2027 against the code on this branch. Policy summaries come from Google's help pages as they read that day; they change, so check the linked page before you answer a form. Lines marked **(not checked)** are from general knowledge.

**Order:** Squeeze first, as the learning run. An Ultimate+ Play edition after.

## 1. Squeeze

Package `app.squeeze`. Free. No ads, no accounts, no internet permission.

### What it asks for

| Permission | Why | Play |
| --- | --- | --- |
| `POST_NOTIFICATIONS` | Progress, and "done" | Fine. Asked in the app |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Keeps compressing after you leave the app | Needs the foreground service declaration below |
| `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED` | Come with Android's background work library | Fine |

No storage or photo permission: videos come from the system picker or the Share menu, and results go to `Movies/Squeeze`.

### Before the first upload

1. **Signing.** In Play App Signing choose to provide your own app signing key, and give it the project's permanent key (`ULTIMATE_KEYSTORE_BASE64`). If Google makes a new key instead, a phone can't move between the GitHub APK and the Play install without uninstalling. [Play App Signing](https://support.google.com/googleplay/android-developer/answer/9842756). The release workflow signs the `.aab` with that same key, so it works as the upload key; a separate upload key is safer and can be added later.
2. **Bundle.** Upload `Squeeze-<version>.aab` from the GitHub release. Every upload needs a higher `versionCode` than the last.
3. **Privacy policy.** Put [privacy-policy.md](privacy-policy.md) at `https://mauricegarcia.com/ultimate/privacy` as a web page (not a PDF). Play requires the link in the Console and in the app; the app's is under About → Privacy.
4. **Contact email.** Play shows a support email on the listing. Add the same one to the policy.
5. **Testers.** A personal account made after 13 November 2023 needs a closed test with at least 12 testers opted in for 14 days in a row before production. [Rule](https://support.google.com/googleplay/android-developer/answer/14151465). Invite 16 or more, so one dropping out doesn't matter.

### Declarations in the Console

- **Foreground service** (`dataSync`): use case **Local processing: Other**. Text: "Compresses videos the user chose and started. It shows progress with a Cancel button and stops when they are done." Google wants a short video: pick a video, tap Squeeze, leave the app, show the notification, finish. [Page](https://support.google.com/googleplay/android-developer/answer/13392821). That page also lists a `mediaProcessing` type for transcoding, which is a closer fit; moving to it is a small change if review objects.
- **Ads:** none. **App access:** all of it works without signing in. **Content rating:** utility, no user content. **Target audience:** 13 and over (avoids the children's rules).
- **Data safety:** "Does your app collect or share any of the required user data types?" → **No**. Nothing is collected and nothing is shared. The form and a privacy policy are required anyway. [Page](https://support.google.com/googleplay/android-developer/answer/10787469).

### Store listing

**Title** (30 of 30): `Squeeze: Shrink Videos Offline`
("Squeeze: Video Compressor" is already used by another app on Play.)

**Short description** (under 80): `Make videos small enough to send. On your phone, no uploads, no ads.`

**Full description:**

```
Squeeze makes big videos small, right on your phone. Nothing is uploaded: it has no internet permission at all.

PICK HOW SMALL
• Smart: tries a few seconds of your video first, then uses the smallest size that still looks the same
• Balanced, Small or Tiny presets
• Or aim for a size: 10 MB for Discord, 16 MB, 25 MB for email, 50 MB, 100 MB, or your own

SEE BEFORE YOU DECIDE
• Compare the original and the result: drag a split view, flip between them, zoom in, or watch both
• See how much space you saved

DO MORE IN ONE GO
• Add several videos at once
• Crop to square, 9:16, 4:5, 16:9 or 4:3
• Keep or remove the sound
• Leave the app; it keeps working and tells you when it is done

YOUR VIDEOS STAY YOURS
• The original is kept unless you choose to delete it
• No ads, no account, no analytics

Uses your phone's own video hardware. Which formats (H.264, HEVC, AV1) are available depends on the phone.
```

Before publishing, try each claim on a real phone. **Squeeze has not been tried on a phone on Android 16.**

### Screenshots to capture

Phone: 2 to 8, each side 320–3840 px, long side no more than 2.3 × the short one. Use at least 4 at 1080 px or more. A 9:16 shape is safe; a raw Fold cover screen is too tall, so crop it. Use your own footage with nobody's face, plates or house. [Sizes](https://support.google.com/googleplay/android-developer/answer/9866151).

1. The start screen with **Add videos**.
2. One video chosen, showing Smart / Balanced / Small / Tiny and the estimated result.
3. "Aim for a file under … MB" with the Discord and Email chips.
4. Compare: the split view half dragged, with the size before and after.
5. Working: the progress screen.
6. Done: "% smaller" with Share.

Also needed: a 512 × 512 icon and a 1024 × 500 feature graphic (no transparency). Don't write "free", "best" or "#1" on graphics or in the title.

### A one-time Pro unlock, later

It needs Play Billing, which adds the `BILLING` permission and no internet permission **(not checked)**. Before shipping it, look at the merged manifest: recent Billing libraries bring Google's `datatransport` reporting parts **(not checked)**, like the ones this change unplugs from MediaPipe. It also changes the Data safety answers if anything is sent.

## 2. Every sensitive permission and service

✔ = the edition has it. **U** Ultimate, **U+** Ultimate+, **Sq** Squeeze, **W** Watch.

| Permission or service | U | U+ | Sq | W | Used for | Play | Declaration | Recommendation for a Play edition |
| --- | - | - | - | - | --- | --- | --- | --- |
| Accessibility: Edge gestures | ✔ | ✔ | | | Swipes from the edges: back, home, screenshot, lock, quick panels | Allowed for a non-accessibility app only for what the user sets off ([rules](https://support.google.com/googleplay/android-developer/answer/10964491)) | Form, video, in-app disclosure with consent; not `isAccessibilityTool` | Keep, add the disclosure. Most likely thing to be refused; be ready to gate it |
| Accessibility: Air cursor | ✔ | ✔ | | | Taps and scrolls from hand movements | Same | Same | Same |
| Notification listener | ✔ | ✔ | | | Notification history, who needs me | Not covered by the pages read | None found | Keep, with a disclosure on the switch |
| VPN service | | ✔ | | | Traffic inspector: which app talks to where | Only where a VPN is the core job; network tools are a listed case ([rules](https://support.google.com/googleplay/android-developer/answer/12564964)) | VPN form, two videos | **Gate.** Publish Traffic Inspector alone later if wanted |
| `QUERY_ALL_PACKAGES` | ✔ | ✔ | | | Lists every app (launcher, clean-up, check-up) | Only if core; a narrower way must not do ([rules](https://support.google.com/googleplay/android-developer/answer/10158779)) | Form | **Replace** with a `<queries>` for apps that have a launcher icon; enough for a launcher |
| `MANAGE_EXTERNAL_STORAGE` | ✔ | ✔ | | | Files, storage clean-up, sharing to a computer, terminal | File managers, backup, antivirus and the like ([rules](https://support.google.com/googleplay/android-developer/answer/10467955)) | Form | **Gate.** Use the system file and folder pickers |
| `REQUEST_INSTALL_PACKAGES` | ✔ | ✔ | | ✔ | Installing APKs, and updates | Never for updating itself ([rules](https://support.google.com/googleplay/android-developer/answer/12085295)) | Form | **Gate** |
| Self-update from GitHub | | ✔ | | ✔ | Downloads the next version | **Not allowed** ([rule](https://support.google.com/googleplay/android-developer/answer/9888379)) | — | **Gate** |
| `UPDATE_PACKAGES_WITHOUT_USER_ACTION` | | | | ✔ | Silent watch updates | Not allowed for a Play app updating itself | — | **Gate** |
| `ACCESS_BACKGROUND_LOCATION` | ✔ | ✔ | | | "Where did I leave it" | Only if core ([rules](https://support.google.com/googleplay/android-developer/answer/9799150)) | Form, video, disclosure | **Gate** for the first release |
| Location, fine and coarse | ✔ | ✔ | | | Weather, walks, dash cam, maps | Allowed | Data safety | Keep |
| `USE_EXACT_ALARM` | ✔ | ✔ | | | Reminders on the minute | Alarm, timer and calendar apps only ([rules](https://support.google.com/googleplay/android-developer/answer/16558241)) | Form | **Replace** with `SCHEDULE_EXACT_ALARM`, which the user grants |
| `READ_MEDIA_IMAGES` / `VIDEO`, `ACCESS_MEDIA_LOCATION` | ✔ | ✔ | | | Week in photos, Ask, Keeps, new recordings | Only if the photo picker isn't enough ([rules](https://support.google.com/googleplay/android-developer/answer/14115180)) | Form | **Gate.** Use the photo picker |
| Health Connect (14 read types) | ✔ | ✔ | | ✔ (heart) | Activity, sleep, heart | Approved health uses only | Health apps declaration | Keep, ask only for what a screen shows |
| `RECORD_AUDIO`, TinyASR | ✔ | ✔ | | ✔ | Recorder, Alfie listening, speech to text, sound tools | Allowed, visible while recording | Data safety; foreground service video | Keep |
| `CAMERA` | ✔ | ✔ | | | Film, scan, hand tracking, dash cam | Allowed | Same | Keep |
| Screen capture | ✔ | ✔ | | | Screen recording, Rewind | Allowed; Android asks each time | Foreground service video | Keep |
| `SYSTEM_ALERT_WINDOW` | ✔ | ✔ | | | The floating orb and panels | Allowed | None | Keep |
| `PACKAGE_USAGE_STATS` | ✔ | ✔ | | | Screen time, check-up, focus | Allowed, user grants it in Settings | None found | Keep, with a disclosure |
| `READ_CONTACTS`, `CALL_PHONE` | ✔ | ✔ | | | Search a person and call | Allowed now; contacts rules tighten for apps targeting Android 17 | Data safety | Keep |
| `READ_CALENDAR` | ✔ | ✔ | | | Schedule card | Allowed | Data safety | Keep |
| `WRITE_SETTINGS` | ✔ | ✔ | | | "Brightness to 50" | Allowed, user grants it | None | Keep |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | ✔ | ✔ | | | Keeps notification history alive | Restricted to a few uses **(not checked)** | — | **Replace** with opening the battery settings list |
| Keyboard service | ✔ | ✔ | | | Ultimate keyboard | Allowed | Data safety | Keep |
| Foreground services: camera, microphone, location, connected device, media playback, media projection, data sync | ✔ | ✔ | | ✔ (health, connected device) | Things you start that keep running | Allowed | A use case and a video **for each type** ([page](https://support.google.com/googleplay/android-developer/answer/13392821)) | Keep |
| Foreground service `specialUse` (focus, rules, shift motion, file sharing, SSH, spatial) | ✔ | ✔ | | | See each service's note in the manifest | Reviewed one by one | Written reason and video | Keep focus and rules; gate SSH server and file sharing at first |
| `BIND_DREAM_SERVICE`, tiles, widgets | ✔ | ✔ | | | Screen saver, quick settings | Fine | None | Keep |
| `BLUETOOTH_*`, Wi-Fi, `NEARBY_WIFI_DEVICES` | ✔ | ✔ | | ✔ | Finding your own devices, keyboard and mouse | Fine | None | Keep |
| `INTERNET` | | ✔ | | | See the privacy policy | Fine | Data safety | Keep |

Squeeze asks for none of the rows above except the data sync service. Studio, Video to Audio and Pluck are small; Pluck lists every app (`QUERY_ALL_PACKAGES`), so it needs that form or stays off Play.

## 3. The Ultimate+ Play edition (recommended, not built yet)

A new edition, `play`, built from the same code as Ultimate+, with package `app.ultimate.plus` and the same key, so the watch still recognises it and a phone keeps its data moving between GitHub and Play. The GitHub Ultimate+ stays whole.

**Cut:** self-update and APK installing, "Install on my watch" (it carries an APK), all-files access, background location, broad photo access, the VPN traffic inspector, the SSH server.
**Change, no feature lost:** `QUERY_ALL_PACKAGES`, `USE_EXACT_ALARM`, the battery exemption request.
**Add:** disclosure screens for accessibility and notification access; a way to report a bad AI answer, which Play asks of apps that generate content **(not checked)**.

**16 KB memory pages.** From 1 February 2027 Play refuses updates whose native code can't load on them ([page](https://developer.android.com/guide/practices/page-sizes)). Squeeze is fine. Ultimate+ still has MediaPipe 0.10.20 and Termux's terminal library built for 4 KB: both need newer versions first.

**Watch.** The `.aab` the workflow builds **cannot go on Play yet**: it can install packages, updates itself and installs the watch face from inside the app. It needs the same cuts, with the watch face published as its own app. Play wants Wear OS apps to target Android 15 or newer; ours targets 16.

**Data safety for that edition is not "nothing".** Weather, radar and maps send an approximate location off the phone, so declare **Location → approximate: collected, optional, for app functionality, not shared**, encrypted in transit. Things you send yourself (a message to friends, a question to an AI with your own key) fall under Google's user-initiated exception for sharing. Check Google Play services' own disclosures for the watch link and ARCore. Plain Ultimate, with no internet permission, can answer **No** to collection and sharing, but needs the same cuts to get onto Play.
