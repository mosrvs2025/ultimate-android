"""Can the brain say which two things a question is about? python two.py MODEL CACHE. Made-up questions; the app does the comparing (TwoThings.kt)."""
import sys, time
import litert_lm as L
L.set_min_log_severity(L.LogSeverity.ERROR)
m = lambda r, x: {"role": r, "content": [{"type": "text", "text": x}]}
ASK = """Turn a question about someone's days into one line: measure | split | when.
measure is one of: sleep, steps, screen time, notifications, music and videos, focus, photos, driving.
split is one of: more <measure>, less <measure>, weekend, a weekday like monday, or with <a person, place, artist, app or event from the question>.
when is next if the question is about the day or night after, else same.
If the measure is not in the list, write: none."""
SHOTS = [("Do I sleep better on days I walk more?", "sleep | more steps | same"), ("Am I on my phone more on Sundays?", "screen time | sunday | same"),
         ("Do I sleep worse the night after seeing Kim?", "sleep | with kim | next"), ("Does coffee make me happier?", "none"), ("Do I focus better when I listen to Daft Punk?", "focus | with daft punk | same")]
TRY = [("Do I sleep less when I drive a lot?", "sleep | more driving | same"), ("Do I walk more on weekends?", "steps | weekend | same"), ("Is my screen time worse on days I don't sleep much?", "screen time | less sleep | same"),
       ("Do I get more notifications on Mondays?", "notifications | monday | same"), ("How do I sleep the night after the gym?", "sleep | with gym | next"), ("Do I take more photos when I'm with Sam?", "photos | with sam | same"),
       ("Does listening to a lot of music help me focus?", "focus | more music and videos | same"), ("Am I in a better mood on Fridays?", "none"), ("Do I scroll more when I barely walk?", "screen time | less steps | same"),
       ("Do night shifts mess up my sleep the next day?", "sleep | with night shift | next"), ("Do I walk less on days I use TikTok?", "steps | with tiktok | same"), ("Does my back hurt more when I drive?", "none")]
with L.Engine(sys.argv[1], backend=L.Backend.CPU(), max_num_tokens=2048, cache_dir=sys.argv[2]) as e:
    ok = 0
    for q, want in TRY:
        turns = [m("system", ASK)] + [m(r, t) for a, b in SHOTS for r, t in (("user", a), ("assistant", b))]
        with e.create_conversation(messages=turns, sampler_config=L.SamplerConfig(top_k=1, top_p=1, temperature=0.0, seed=3), max_output_tokens=30) as c:
            t = time.time(); r = c.send_message(q); got = "".join(x.get("text", "") for x in r["content"]).strip().lower()
        good = got.replace("night shifts", "night shift") == want; ok += good
        print("ok " if good else "NO ", q, "->", got, "" if good else f"(want {want})", f"{time.time() - t:.1f}s", flush=True)
    print(ok, "of", len(TRY))
