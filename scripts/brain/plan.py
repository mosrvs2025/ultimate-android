"""Plans in messages, with the words of PlanTalk. python plan.py MODEL CACHE REPO"""
import re, sys, time, pathlib
import litert_lm as L
L.set_min_log_severity(L.LogSeverity.ERROR)
src = (pathlib.Path(sys.argv[3]) / "app/src/main/java/app/ultimate/alfie/Plans.kt").read_text()
ASK = re.search(r'const val ASK = "(.*)"', src).group(1); T = re.findall(r'"((?:[^"\\]|\\.)*)"', src[src.index("val TURNS"):src.index("private val DAYS")])
MSG = ["bbq at our place saturday around 3, bring chairs if you got em", "Hi! Reminder: Teeth cleaning with Dr. Moss on 01/12 at 8:40 AM, 77 Pine St", "bro friday was insane", "can you cover my shift tomorrow 2 to 10?", "we should hang out sunday", "Game night tmrw 8pm my place, u in?", "did you pay rent on the 1st? due friday", "happy new year!! see you jan 3 at the airport, landing 11:45pm", "I'll be home late tonight", "Movie is at 9 tonight at the Rialto, meet out front 8:45"]
m = lambda r, x: {"role": r, "content": [{"type": "text", "text": x}]}
with L.Engine(sys.argv[1], backend=L.Backend.CPU(), max_num_tokens=2048, cache_dir=sys.argv[2]) as e:
    for q in MSG:
        with e.create_conversation(messages=[m("system", ASK)] + [m("user" if i % 2 == 0 else "assistant", t) for i, t in enumerate(T)], sampler_config=L.SamplerConfig(top_k=1, top_p=1, temperature=0.0, seed=3), max_output_tokens=60, extra_context={"enable_thinking": False}) as c:
            t = time.time(); r = c.send_message(q); print("%-80s -> %s (%.1fs)" % (q[:80], "".join(x.get("text", "") for x in r["content"]).replace("\n", " / "), time.time() - t), flush=True)
