"""Plan, then look, then answer. python planner.py MODEL.litertlm CACHE_DIR (pip install litert-lm-api). All data made up.
Found: asked to look or answer in one go, he gave up on 3 of 4 questions without looking. Asked first only what to look up, he planned a lookup for 4 of 4 that needed one and none for the one that didn't.
Still weak: he plans few lookups (sleep, not the late shift behind it), so the phone should add what goes with a topic."""
import sys, re, time
import litert_lm as L
L.set_min_log_severity(L.LogSeverity.ERROR)
PLAN = """You decide what to look up on the user's phone to answer their question. Reply with one line: one to four lookups, separated by ;
Each is a topic and a day or a name. Topics: calendar, sleep, steps, places, music, messages, journal, shifts, battery, weather, notes. If nothing on the phone could help, reply NONE."""
EX = [("Did I walk more yesterday than Friday?", "steps yesterday; steps friday"), ("Why was I in such a good mood on Saturday?", "journal saturday; sleep saturday; places saturday; calendar saturday"), ("Can I still make it to the gym with Sam tonight?", "calendar today; messages sam; shifts today"), ("What's the capital of Peru?", "NONE")]
DATA = {("calendar","tomorrow"):"9:30 AM dentist; 2 PM to 10:30 PM work", ("weather","tomorrow"):"rain from 8 AM to noon, 48 degrees", ("sleep","last night"):"5 h 10 min, less than your usual 6 h 50 min", ("sleep","today"):"5 h 10 min, less than your usual 6 h 50 min",("shifts","yesterday"):"worked 2 PM to 11:20 PM, on carts", ("steps","yesterday"):"19,400, more than your usual 11,000",("messages","leo"):"Leo, 6:12 PM: are we still on for Thursday at 7?", ("calendar","thursday"):"nothing planned", ("journal","yesterday"):"long shift, knees hurt"}
Q = ["Do I need to leave early or dress warm for anything tomorrow morning?", "Why am I so tired today?", "What did Leo want?", "What's my blood type?", "Is Thursday a good day to see Leo?"]
def find(t, w): return next((v for (a, b), v in DATA.items() if a == t and (b in w or w in b)), "nothing recorded")
tm = lambda role, x: {"role": role, "content": [{"type": "text", "text": x}]}
say = lambda r: "".join(x.get("text", "") for x in r["content"]).strip().replace("\n", " / ")
with L.Engine(sys.argv[1], backend=L.Backend.CPU(), max_num_tokens=4096, cache_dir=sys.argv[2]) as e:
    def ask(sys_, turns, q, n, T=0.0):
        with e.create_conversation(messages=[tm("system", sys_)] + [tm("user" if i % 2 == 0 else "assistant", x) for i, x in enumerate(turns)], sampler_config=L.SamplerConfig(top_k=40 if T else 1, top_p=.9 if T else 1, temperature=T, seed=3), max_output_tokens=n, extra_context={"enable_thinking": False}) as c: return say(c.send_message(q))
    for q in Q:
        p = ask(PLAN, sum(([a, b] for a, b in EX), []), q, 40); print(">", q, "\n   plan:", p, flush=True)
        got = [(x.strip(), find(*(x.strip().lower().split(" ", 1) + [""])[:2])) for x in p.split(";")] if p != "NONE" else []
        notes = "\n".join(f"{i+1}. {k}: {v}" for i, (k, v) in enumerate(got)) or "nothing on this phone"
        print("   ", ask("You are Alfie, a small companion on the user's phone. Witty, a little cheeky. 1 to 3 short sentences.\nWhat the phone just looked up:\n" + notes + "\nAnswer the question from these, put together. Say the reason. If they don't say, say you don't know.", [], q, 90, .3), flush=True)
