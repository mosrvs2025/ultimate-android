# Back up and restore (3.49.0)

One file with what you'd miss, locked with your password. You choose where it goes; nothing is uploaded.

![Back up and restore](screenshots/backup.png)

**In it**: Alfie, reminders and settings; keepsakes with their sounds; home screen, look and gestures; keyboard and learned words; shifts; places; walks, runs and steps; food journal; drives; rules, recipes and focus; saved clipboard; teleprompter scripts. `Contents.parts` is a list of what is allowed: a new store stays out until it is added there.

**Not in it**: the mood journal (locked to this phone; the You page exports it), the lock on You, links to your other phones, SSH keys, Discord links, AI keys, kept notifications, models, 3D scans, and your photos, videos and recordings. Permissions are asked again on a new phone.

## The file

`Sealed.kt`: AES-256-GCM in 64 KB pieces. Each piece is numbered and the last is marked, so a change, a swap, or a cut anywhere is noticed. The key comes from the password with PBKDF2-HMAC-SHA256, 600,000 rounds and a random salt. Inside is a ZIP. There is no way to reset the password.

A new backup is opened again with the same password before it leaves the app.

## Putting one back

1. The whole file is opened and checked beside the live data. A wrong password, a damaged file, or one from a newer version changes nothing.
2. After *Put it back* the app restarts, and swaps the data in before anything has read what it replaces.
3. What was there is kept for *Undo*. If the phone dies half way, it finishes at the next start; if it can't be finished, the old state is put back.

If You is locked, it has to be unlocked before a backup can be made, because health data is part of it.

Tests: `BackupTest`, `BackupShotsTest`. Not yet tried on a real phone.
