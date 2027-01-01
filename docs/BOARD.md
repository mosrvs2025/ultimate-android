# Board

An endless whiteboard, since 4.13.0, in Ultimate and Ultimate+. **Not tried on a phone yet.**

It is **Lumen** ([mosrvs2025/excalidraw](https://github.com/mosrvs2025/excalidraw)), a canvas built on the Excalidraw component, running from inside the app: nothing is fetched to open it. `scripts/fetch-board.sh` builds it at a pinned commit; to bring in a newer Lumen, change the commit there and check Board again.

You get Excalidraw's drawing, shapes, arrows, frames, libraries and files, and Lumen's own: several boards with history, cleaning up rough shapes, turning an outline into a diagram or mind map, Mermaid, charts from CSV, reading text from pictures, and presenting frames as slides.

## On your computer (Ultimate+)

Tap **Computer** and type the address into a browser on the same Wi-Fi (or over your own Tailscale). The phone is the only relay: both draw at once, with each other's pointer, and nothing goes through the internet. The board you shared is the one the computer gets; for another board, share that one.

The address has a new code each time. Anyone who has it and can reach the phone can change that board until you stop sharing or leave. It is plain HTTP on your own network, so do not use it on a network you do not trust. In a plain-HTTP browser some things (installing it, the microphone) are not available.

## Private by default

The app lets the page reach nothing outside the phone, except the four AI services (Anthropic, OpenAI, Google, OpenRouter), which are only called if you put your own key in ✦ settings and ask it for something. Ultimate (without internet) cannot reach them at all.

## Watch

Start **Present**, then the watch's **Board** page turns the slides.

## Limits

- Boards live inside the app (the page's own storage): clearing the app's data removes them. Export what matters.
- The large Chinese font is left out; the phone's own is used.
- Lumen's agent connection (MCP) needs its own helper and is not wired up here.
- Saved files go to Downloads.

Code: `board/BoardTool.kt` (the page, the relay, saving), `assets/board-bridge.js` (what joins Lumen to the phone).
