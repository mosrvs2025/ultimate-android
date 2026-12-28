"""A web of links between the things in your days, as memory works: what happens together gets linked, asking about one thing wakes up what it is linked to.
python web.py [MODEL.litertlm CACHE_DIR]. All days are made up, with real causes planted among noise, so it is known what should be found."""
import random, sys, time
CAUSES = {("late shift", "slept badly", 1): .75, ("slept badly", "tired", 0): .8, ("carts", "sore knees", 0): .7, ("rain", "carts", 0): .0}
def month(seed, n=60):
    r = random.Random(seed); days = []; prev = set()
    for _ in range(n):
        d = {x for x, p in (("late shift", .35), ("carts", .4), ("rain", .3), ("pizza", .25), ("called mom", .3), ("lo-fi music", .4), ("gym", .3), ("new game", .2)) if r.random() < p}
        if r.random() < (.8 if "late shift" in prev else .1): d.add("slept badly")
        if r.random() < (.8 if "slept badly" in d else .1): d.add("tired")
        if r.random() < (.7 if "carts" in d else .08): d.add("sore knees")
        days.append(d); prev = d
    return days
def links(days, few=5, sure=.004, tries=2000, seed=7):
    """what -> [(what goes before or with it, 'before' or 'same', how often with, how often without)], only where chance alone would hardly do it."""
    r = random.Random(seed); names = sorted(set().union(*days)); out = {}
    for b in names:
        for a in names:
            for lag in (0, 1):
                if a == b: continue
                rows = [(a in days[i - lag], b in days[i]) for i in range(lag, len(days))]; w = [y for x, y in rows if x]; o = [y for x, y in rows if not x]
                if len(w) < few or len(o) < few: continue
                p, q = sum(w) / len(w), sum(o) / len(o)
                if p - q < .25: continue
                ys = [y for _, y in rows]; hit = sum(1 for _ in range(tries) if (lambda s: s / len(w) - (sum(ys) - s) / len(o))(sum(r.sample(ys, len(w)))) >= p - q)
                if hit / tries <= sure: out.setdefault(b, []).append((a, lag, p, q))
    return out
def wake(cue, web, days, depth=2):
    """From the cue outwards, along links, but only to what really was there today or yesterday."""
    found = []; edge = [(cue, 0)]; seen = {cue}
    for _ in range(depth):
        nxt = []
        for b, back in edge:
            for a, lag, p, q in sorted(web.get(b, []), key=lambda l: l[3] - l[2]):
                at = back + lag
                if a not in seen and at <= 2 and a in days[-1 - at]: seen.add(a); found.append((a, b, at, p, q)); nxt.append((a, at))
        edge = nxt
    return found
def chain(cue, found, web):
    """The longest way back: a cause of a cause goes behind it, not beside it."""
    line = [cue]
    for a, b, at, p, q in sorted(found, key=lambda f: f[2]):
        if any(x == a for x, *_ in web.get(line[-1], [])): line.append(a)
    return line[::-1]
if __name__ == "__main__":
    good = wrong = late = 0; t = time.time(); real = {("late shift", "slept badly"), ("slept badly", "tired"), ("late shift", "tired"), ("carts", "sore knees")}; N = 12
    for s in range(N):
        w = links(month(s), tries=600); got = {(a, b) for b, l in w.items() for a, *_ in l}
        good += len(got & real); wrong += len({g for g in got if g not in real and (g[1], g[0]) not in real}); late += ("late shift", "slept badly") in got
    print(f"{N} made-up lives of 60 days: {good} of {N * len(real)} real links found, {wrong} false ones, in {time.time() - t:.1f}s")
    days = month(3); days[-2] = {"late shift", "carts", "pizza"}; days[-1] = {"slept badly", "tired", "rain", "lo-fi music"}; web = links(days); w = wake("tired", web, days)
    when = ("today", "yesterday", "two days ago"); at = {a: k for a, _, k, _, _ in w}; notes = "What led to it, first to last: " + ", then ".join(f"{a} ({when[at.get(a, 0)]})" for a in chain("tired", w, web)) + ". This has happened many times before in the last two months."; print(notes)
    if len(sys.argv) > 2:
        import litert_lm as L
        L.set_min_log_severity(L.LogSeverity.ERROR); tm = lambda role, x: {"role": role, "content": [{"type": "text", "text": x}]}
        for label, n in (("without the web", "1. today: slept badly\n2. today: it rains\n3. today: played lo-fi music"), ("with it", notes)):
            with L.Engine(sys.argv[1], backend=L.Backend.CPU(), max_num_tokens=2048, cache_dir=sys.argv[2]) as e, e.create_conversation(messages=[tm("system", "You are Alfie, a small companion on the user's phone. Witty, a little cheeky. 1 to 3 short sentences, no emoji. Answer from these notes, put together, and tell them what led to it, all of it, starting with the first thing. It is only a pattern, so say probably.\n" + notes if label == "with it" else "You are Alfie, a small companion on the user's phone. Witty, a little cheeky. 1 to 3 short sentences, no emoji. Answer from these notes.\n" + n)], sampler_config=L.SamplerConfig(top_k=1, top_p=1, temperature=0.0, seed=3), max_output_tokens=90, extra_context={"enable_thinking": False}) as c:
                print(label + ":", "".join(x.get("text", "") for x in c.send_message("Why am I so tired today?")["content"]).replace("\n", " "), flush=True)
