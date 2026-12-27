# Alfie's Lab

Open Alfie chat once the Gemma setup has finished. Tap **Lab**. The tabs scroll horizontally. A spring-like orbital sweep plays once per tab change and rests. Battery saver and disabled system animations skip it.

- **Tools** searches this edition's actual registry. Type "open " followed by an exact tool title in chat for a confirmation button. It opens the normal tool screen. Permissions remain with that screen.
- **Routines** keeps one ordered list of up to eight tool IDs. Use + Step, or choose a starter when empty. Tap a step and return with Back. No hidden recording, unattended macros or completion detection.
- **Memory** searches the existing local facts by words in any order. Try "Remember that my favorite color is blue" in chat. Forget requires a second tap. This is the existing 24-fact store, not a semantic index of files.
- **Voice** uses Android's on-device recognizer on supported Android 12+ phones. Install the language in Android first. Dictate, correct, preview with a local system voice, then explicitly send to chat.
- **Brain** opens the existing model manager.
- **PC** appears in Ultimate+ only. Chat shortcuts include "show tools", "my routine", "show memories", "voice pad", "ask my PC". Opening PC never sends a prompt.

## Optional Windows setup

Use your own PC and trusted phone with Tailscale connected on both. Restrict tailnet access to the PC's HTTPS port to intended clients. Check existing Serve configuration with `tailscale serve status` and use an unused host if the root route is occupied. Do not enable Funnel. Keep Ollama on loopback.

1. Install Python 3.10+ and Ollama on Windows. Run `ollama list` and pick an installed local model that fits this PC. Do not select a cloud model. Verify it works locally first.
2. From the repository root run `py scripts/alfie/companion.py MODEL` with the exact model name in place of MODEL. It binds only to 127.0.0.1 port 8765 and generates a temporary bearer key. Keep the terminal private.
3. In another terminal run `tailscale serve 8765`. Follow Tailscale's HTTPS setup if prompted. Verify the displayed destination is the companion. See [Serve](https://tailscale.com/docs/features/tailscale-serve).
4. In Lab → PC enter the printed host only, e.g. my-pc.example.ts.net, with no scheme or path. Enter the session key and a non-sensitive test question. Tap **Send to my PC**. Only that question and authentication go over HTTPS. Answers are text and cannot invoke actions. No fallback sends ordinary chat to the PC.
5. Leave the PC tab to discard the key from UI state. Stop both foreground processes with Ctrl+C and check Serve status. Restarting the companion rotates the key. The companion has no persistent prompt log. Avoid clipboard sync and untrusted keyboards when entering keys.

## Merge checklist

- Reconcile ChatActivity.kt with concurrent chat changes. Keep manual PC consent and the offline flavor guard. No version bump here.
- Run `python -m unittest discover -s scripts/alfie`. The loopback test mocks Ollama. Run the repo's Android checks including OrbitRulesTest.
- On a narrow and unfolded screen check keyboard, large text, Back, scrolling and motion disabled. Check saved routine after restart, memory deletion, declined microphone, missing language, offline chat, no PC tab on Ultimate, wrong key, PC asleep, and a real reply over cellular on Ultimate+.
- Validate on devices before release. No Windows service installation, continuous microphone, new model downloads, or system privilege changes.
