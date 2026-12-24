# Charging glow

Light around the edge of the screen when you plug in. Settings, Effects, *When you plug in*; or search for "charging animation".

![Six animations at three moments](screenshots/glow-styles.png)

| Animation | What it does |
|---|---|
| Pulse | Climbs both sides from the charger, meets at the top, then breathes |
| Comets | Two comets chase each other around the edge |
| Liquid | Fills to the real battery level |
| Lightning | Sparks crackle along the edge |
| Aurora | Slow curtains of colour |
| Embers | Sparks rise from the charger |

Six sets of colours, one of them by battery level. It plays for 3 to 15 seconds, with how full the battery is and, when Android knows, how long until it is full.

- **Over any app** it needs *Display over other apps*. Without that it plays on home and in Ultimate. Touches go through to the app underneath.
- **Locked**, it lights up a black screen with only the light and the battery on it. A touch closes it. Newer Android versions may refuse to open it from the background; nothing happens then.
- **On home** a quiet glow stays for as long as it charges, at a low frame rate. It can be switched off.
- Android only tells apps that are already running that a charger was connected. A home screen nearly always is.
- A cable that comes loose and connects again within 8 seconds doesn't play it twice.
- With animations off on the phone, only the battery is shown.
