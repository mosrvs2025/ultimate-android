# Journal

A page a day or many, with photos, a mood and a place if you want. It stays on the phone, and exports come back in. How it is built is under Journal in [CURRENT_STATE.md](CURRENT_STATE.md).

## From the watch (3.97, watch 1.45.0)

Open **Journal** on the watch and it listens right away, with the watch's own voice typing. What you said is a page with the time you said it.

- It is written down on the watch first, and stays there until the phone answers that it has it. Without the phone nothing is lost: the watch tries again now and then, and whenever Journal is opened there.
- The phone writes a page once, however often it arrives (`WatchLink.keepPage`).
- The watch only says "In your journal" after the phone did.

The sending was tested piece by piece on a computer, not between a real watch and phone.
