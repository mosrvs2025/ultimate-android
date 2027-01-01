# Privacy policy: Ultimate and Squeeze

Last updated 1 January 2027. Made by Maurice Moe.

## The short version

No ads. No analytics. No accounts. Nothing is sold. What you do in these apps stays on your phone, unless you turn on a feature that has to go online to work, or you send something yourself. The developer runs no server and receives none of your data.

## Squeeze

Squeeze has no internet permission: it cannot send anything anywhere. It reads only the videos you pick or share to it, compresses them on your phone and saves the results to your `Movies/Squeeze` folder. Your original is kept unless you choose to delete it. It keeps a list of what it compressed, with small preview pictures, inside the app. It uses notifications to show progress. It collects no data and shares none.

## Which apps can go online

| App | Internet |
| --- | --- |
| Squeeze, Ultimate, Studio, Video to Audio, Pluck | No permission. Nothing can leave through them by itself |
| Ultimate+ | Yes, for the features below |
| Traffic Inspector | Yes: it passes the connections of the apps you choose through to where they were already going, and records them on your phone |

A link or a search you open from any of them goes to your browser or the other app, under its own policy.

## What is kept on your phone

Depending on what you use: recordings, transcripts, photos and videos you make, journal and check-ins, reminders, notification history, clipboard history, places and walks, health figures, settings, and crash reports. Cloud backup and device-to-device transfer of app data are turned off. **To delete it**, remove it in the app, clear the app's data in Android's settings, or uninstall. Files you saved into your own folders stay until you delete them.

## Permissions, and why

Each is asked for when you use the thing that needs it.

- **Camera and microphone:** filming, recording, scanning, voice, hand tracking, the dash cam. It shows while it records.
- **Location:** weather, walks, drives, maps. Background location only for "Where did I leave it", off until you turn it on.
- **Photos, videos and files:** the tools you point at them. All-files access only for the file tools.
- **Notifications access:** notification history, only after you switch it on in Android.
- **Accessibility:** edge gestures and Air mode, to do what your gesture asks (back, home, tap, screenshot). It is used for nothing else, and nothing it sees leaves the phone.
- **Keyboard:** if you choose Ultimate as your keyboard, what you type is handled on the phone and not sent anywhere.
- **Usage access:** screen time, focus and the phone check-up.
- **Contacts and calendar:** to find a person to call, and to show your work hours. Read only.
- **Health Connect:** reading the figures you allow, to show them to you. Never used for ads, never sent to the developer.
- **Display over other apps:** the floating helper and panels.
- **Bluetooth and nearby Wi-Fi:** your watch, your other devices, using the phone as a keyboard and mouse.

## When Ultimate+ goes online

Only for things you turn on or do. Every service sees your internet address, as with any web request, and has its own policy.

| What you do | Who receives it | What is sent |
| --- | --- | --- |
| Weather, air quality, rain radar | [Open-Meteo](https://open-meteo.com/), [NOAA](https://www.noaa.gov/) | Your position rounded to about a kilometre; for radar, a square two degrees wide; a place name if you search for one |
| Street map and buildings for a walk | [OpenStreetMap](https://osmfoundation.org/wiki/Privacy_Policy) and its Overpass service | Which area of the map is needed |
| Download an AI or speech model | [Hugging Face](https://huggingface.co/privacy) | Only the request for the file |
| Check for an update | [GitHub](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement) | Only the request |
| Ask an online AI with your own key | The provider you chose (Anthropic, OpenAI, Google, xAI) | What you ask it about, including the report or text it reads |
| Tell friends about a walk | Your Discord webhook, ntfy topic or Telegram bot | The message, with only what you chose to share |
| Live video between your own devices | Google's STUN servers, to find a route; then your devices | Your internet address to Google; the picture and sound only between your devices |
| Computer link, shared screen, SSH, walkie-talkie, asking your own PC | Your own computers, phones and guests you let in | What you share. On your own Wi-Fi, some of these pages use plain HTTP, which is not encrypted |
| Watch, room scan | Google Play services (Wear OS link, ARCore) | What those services need; see [Google's policy](https://policies.google.com/privacy) |

## Speech to text, and TinyASR

Ultimate and Ultimate+ can write down speech on the phone with **TinyASR** by Telegram. Its model is downloaded once from `huggingface.co/TelegramMessenger/TinyASR` (a fixed version, checked against its fingerprint) together with the Silero voice detector. In Ultimate, which cannot download, you can bring the file in yourself. Where TinyASR isn't used, Android's own speech recognition is; the app asks for the offline one, but your phone's recogniser decides, under its maker's policy.

## Google's usage reporting

Google's MediaPipe library, which does the hand and face tracking, includes reporting of its own use (which tracker ran, how often and how fast, and the app's version). **Ultimate+ versions up to 4.14.0 did not block it**, so it could be sent to Google. Later versions remove the part that sends it, and a test keeps it removed. Ultimate never could: it has no internet permission.

## Children

These apps are general tools, not directed at children under 13, and collect nothing about anyone.

## Changes and contact

Changes are posted on this page with a new date. Questions: Maurice Moe, through [the project's issue page](https://github.com/mosrvs2025/ultimate-android/issues) (public, so don't put private details there).
