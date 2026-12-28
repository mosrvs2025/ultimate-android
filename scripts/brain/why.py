"""Does he tell the whole chain the phone found? python why.py MODEL.litertlm CACHE_DIR. Found: no, he left out steps and numbers in 2 of 3, so the phone says it itself (Why.answer). The notes are made up; the wording is that of BrainTalk.self, Notes.prompt as they were then."""
import re, sys
import litert_lm as L
L.set_min_log_severity(L.LogSeverity.ERROR)
src = open("app/src/main/java/app/ultimate/alfie/BrainTalk.kt").read(); un = lambda s: s.replace("\\n", "\n").replace('\\"', '"')
tone = un(re.search(r'TONE = "(.*)"', src)[1]); prompt = open("app/src/main/java/app/ultimate/alfie/Notes.kt").read(); rule = un(re.search(r'"(\\nAnswer from the notes\..*?)"\n', prompt)[1])
lead = "\nThe first note is the answer: tell all of it, starting with the first thing, and say probably."
SELF = "You are Alfie, a small companion living on the user's phone. Witty, a little cheeky, never mean. Talk like a good friend: natural, specific, 1 to 3 short sentences, no lists, no emoji, because it is read aloud. React to exactly what they said.\n" + tone + "It is Monday, December 28, 9:10 AM.\n"
CASES = [("Why am I so tired today?", "Health: What probably led to it, first to last: a late shift (yesterday), then 5 h 10 min of sleep last night, less than usual for you. It went together like that before this month: a pattern, not proof"),
         ("Why was I on my phone so much yesterday?", "Phone use: What probably led to it, first to last: carts (the day before yesterday), then less sleep (yesterday), then 312 min of screen time yesterday, more than usual for you. It went together like that before this month: a pattern, not proof"),
         ("Why am I so tired today?", "Health: 5 h 10 min of sleep last night, less than usual for you. Nothing in the last month explains it")]
OTHER = "2. Music and videos: About 6 h 20 min a week, most time with: Example Band\n3. Calendar: Dentist, Wednesday, Dec 30 at 9:30 AM\n4. Phone use: Opens most: Messages, Camera, Maps"
tm = lambda role, x: {"role": role, "content": [{"type": "text", "text": x}]}
with L.Engine(sys.argv[1], backend=L.Backend.CPU(), max_num_tokens=2048, cache_dir=sys.argv[2]) as e:
    for q, n in CASES:
        with e.create_conversation(messages=[tm("system", SELF + "\nNotes from this phone about the user, numbered:\n1. " + n + "\n" + OTHER + rule + lead)], sampler_config=L.SamplerConfig(top_k=40, top_p=.9, temperature=.3, seed=3), max_output_tokens=110, extra_context={"enable_thinking": False}) as c:
            print(">", q, "\n   ", "".join(x.get("text", "") for x in c.send_message(q)["content"]).replace("\n", " "), flush=True)
