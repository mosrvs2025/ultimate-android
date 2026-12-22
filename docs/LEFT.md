# Where did I leave it?

Ask "where are my earbuds?" in search. The answer is where your phone was when they last disconnected.

## Turning it on

It is off until you turn it on: ask the question, then tap **Set it up**. The page asks for Nearby devices and location, and only when you tap the
switch. A second button leads to Android's **Allow all the time**. Without that, Android gives no location while the phone is in a pocket, so only
the time is saved then.

## What it keeps

- For each paired Bluetooth device: its name and address, whether it is connected, when that changed, and one place.
- Only the latest place. It is replaced at the next disconnection. There is no history.
- One file in the app's private no-backup folder. It is never sent anywhere.
- You can leave out any device, or forget every place. Leaving one out deletes its place.

## How it works

- `left/LeftReceiver` (in the two full editions) hears Android's Bluetooth connect and disconnect messages. It is disabled in the manifest until the
  switch is on, so Android doesn't wake the app before then. Nothing runs in between.
- When a device lets go, the old place is removed first. A place at most two minutes old and sharp to 50 m is used as it is. Otherwise it measures once,
  for up to 7 seconds. A place vaguer than 200 m is not kept.
- Watches and earbuds can hold two links at once. On Android 13 and later, losing one while the other is up does not count as leaving.
- A connection written down before the phone restarted, or while Bluetooth is off, does not count as connected.
- `left/LeftThings` (pure) holds these rules and works out which thing you mean. `LeftAnswers` in `ask/AskReader.kt` writes the answer.

## What it can't know

- It is where the *phone* was, within Bluetooth range of the thing. If the thing moved afterwards, this can't tell.
- A thing also disconnects when it is switched off or put in its case.
- Keys, wallets and other things that don't connect by Bluetooth.
- It has not been tried on a physical phone yet. Samsung's battery saving may delay or drop messages for apps it has put to sleep.
