# Board

An endless whiteboard, in Ultimate and Ultimate+ since 4.13.0. **Not tried on a phone yet.**

- Sticky notes, text, boxes, circles and diamonds, arrows that stay attached, a pen, pictures.
- **Mind maps:** pick a note and add a branch (Tab on a computer).
- **Frames:** named areas that move with what is inside them, and play in order with ▶. The watch's Board page turns through them.
- Templates: mind map, to-do board, look-back board. As many boards as you like, saved as you go.
- Paste a list, or drop a CSV file, and each line or cell becomes a note. Save a board as a picture (PNG).

## On your computer (Ultimate+)

Tap **Computer** and type the address into a browser on the same Wi-Fi (or over your own Tailscale). The phone keeps the boards; the browser works on the one that is open. Nothing to install and nothing goes through the internet.

The address has a new code each time. Anyone who has it and can reach the phone can change the open board until you stop sharing or leave. It is plain HTTP on your own network, so do not use it on a network you do not trust.

Keys: V select, H hand, N note, T text, R shape, A arrow, P pen, F frame, Tab branch, Ctrl+Z, Ctrl+Y, Ctrl+D, Delete. Space and drag to move, Ctrl and wheel to zoom.

## Not there yet, compared with Miro

No accounts or sharing across the internet, no comments, no tables or documents on the board, no import of a whole Miro board (copy its text, or use its CSV export for the words).

Code: `assets/board-core.js` (rules), `assets/board.html` (page), `board/BoardTool.kt`, `board/BoardStore.kt`.
