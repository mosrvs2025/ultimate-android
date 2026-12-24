# Charging animation

Light around the edge of the screen when you plug in. Tap the battery pill while it plays, or open Charging in home settings, or search for "charging animation".

![Electric, from the plug to the last spark](screenshots/glow-electric.png)

![Seven animations at three moments](screenshots/glow-styles.png)

| Animation | What it does |
|---|---|
| Electric | Bolts race up both sides, collide at the top, three surges, then current runs around the edge and dies down. With a buzz and a zap made in the app, in time with the light |
| Pulse | Climbs both sides from the charger, meets at the top, then breathes |
| Comets | Two comets chase each other around the edge |
| Liquid | Fills to the real battery level |
| Lightning | Sparks crackle along the edge |
| Aurora | Slow curtains of colour |
| Embers | Sparks rise from the charger |

Six sets of colours, one of them by battery level. It plays for 3 to 15 seconds, with how full the battery is and, when Android knows, how long until it is full.

- **Over any app** it needs *Display over other apps*. Without that it plays on home and in Ultimate. Touches go through to the app underneath.
- **Locked**, it lights up a black screen with only the light and the battery on it. With the floating helper on, it is there too, with a word about it ([picture](screenshots/glow-locked.png)). A touch closes it. Newer Android versions may refuse to open it from the background; nothing happens then.
- **It stays on the lock screen until the charger comes out** (*Stay on the lock screen*, on by default): the time and date, how full it is, an alarm within a day, and the helper ([bright](screenshots/glow-stays.png), [dim](screenshots/glow-stays-dim.png)). After a minute it dims to the lowest brightness, only the clock and the battery are left, nothing moves, and it shifts a little every minute so nothing burns in. A tap brightens it, a tap when bright puts it away, a swipe up unlocks. Turn the screen off and on while it charges and it is back. It leaves by itself above 45 degrees. Off, it plays its few seconds as before. It is a screen over the lock screen: Android doesn't let an app replace the lock screen itself.
- **On home** a quiet glow stays for as long as it charges, at a low frame rate, bright up to the real battery level and faint above it. It can be switched off.
- Android only tells apps that are already running that a charger was connected. A home screen nearly always is.
- **The zap** is silent when the phone is on silent or vibrate, in Do Not Disturb, on a call or while something plays. The buzz follows Android's own setting for notifications. The surges are less than three a second.
- A cable that comes loose and connects again within 8 seconds doesn't play it twice.
- With animations off on the phone, only the battery is shown.

## Running out, and other moments

![Running out, unplugging, Wi-Fi coming and going](screenshots/glow-running-out.png)

- **Running low**: at 50, 20, 10 and 5% the animation you chose plays in red, sinks to the real battery level, stutters twice and goes out. Electric has a buzz and a hum that winds down. Once per mark each time the battery runs down; going to and fro around a mark counts once.
- It never lights up a dark phone. A mark passed while it was locked, while you drive, on a call, watching something sideways or in Do Not Disturb is shown the next time it fits, and only the lowest one.
- **Unplugging**: the light runs out in about a second, in your own colours.
- **Wi-Fi waves**: from the corner with the signal, outwards when Wi-Fi is back, inwards when it is gone. A connection has to hold for six seconds, and it plays at most once in a quarter of an hour. Not in the edition without internet, which can't see networks.
