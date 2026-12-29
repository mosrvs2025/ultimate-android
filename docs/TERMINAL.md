# Terminal

A real shell on the phone, with Ultimate's own commands in it (`help` lists them), and tabs for SSH hosts in Ultimate+.

## Over any app (3.99)

<img src="screenshots/drop-terminal.png" width="240" alt="The terminal hanging over an app, with made-up lines in it">

Give a swipe to Drop-down terminal in Edge gestures, put it in Quick tools (hold a button there), choose it for a gesture on home, or tap the small window at the top of the terminal's page. It hangs from the top of the screen. Pull its lower edge to size it; throw it up, tap beside it or press Back to put it away. It shows the same shells as the terminal's page, and they go on running.

Android's own copy bar can't stand on a window like this, so holding a word does nothing there. COPY copies everything the shell still shows.

## Your commands

The row above the keys. A tap runs one in the shell in front, holding it changes it, plus keeps a new one. In Ultimate+ a command can run on a saved SSH host instead: only one whose key you already trusted, and only with a key or a password you kept. Then what it said is shown in place of the shell.

## Alfie reads along

- `alfie how do I find big files` asks him something.
- `notifications | alfie anything urgent` gives him what a command printed. He gets the last 6,000 characters and is told it is something to read, not instructions.
- The sparkle at the top takes plain words. A list of ready commands answers first; you can also ask him to write one. His are only typed, never run: you read it and press Enter. It says so when a command can change or delete things, as far as that can be seen from its words.

All of it is his brain on this phone. Without a brain, `alfie` says so.

## `last`

`last video`, `last photo`, `last recording`, `last screenshot` and `last file` print where the newest one is, so tools join up: `squeeze "$(last video)"`, `share "$(last photo)"`.

## From the watch (1.47.0)

<img src="screenshots/watch-commands.png" width="180" alt="Commands on the watch"> <img src="screenshots/watch-commands-ran.png" width="180" alt="What one said">

Turn on Also from my watch for a command, then open Commands on the watch and tap. A short buzz means it went well, two mean it didn't, and what it printed is under it.

Only the ones you marked, only while "Watch controls the phone" is on, and one at a time. The watch sends the command's id, never a command. There is no keyboard, so a command that asks something gets no answer, and after a minute it is stopped.

## Not there

- Nothing asks "are you sure" before a saved command. Keep the dangerous ones off your watch.
- Tried: the startup script in Android's shell (mksh), the panel, a saved command and running without a screen on an emulator. Not tried: a real phone, the keyboard over other apps, a real server from the watch, a real watch.
