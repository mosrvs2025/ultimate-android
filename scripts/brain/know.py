"""Does he answer from the phone's records, and only from them? Everything in here is made up.  python know.py MODEL.litertlm CACHE_DIR  (pip install litert-lm-api)
Found: he admits what the notes don't say, but compares numbers badly (11 visits down to 6 was "pretty consistent"), so a note must already say which way it went.
Plans in messages: 3 of 3 read. "Does this need you to do something": 6 of 8, so it may put something first but never hide anything."""
import sys, time
import litert_lm as L
L.set_min_log_severity(L.LogSeverity.ERROR)
FACTS = """1. Work: usually there Mon-Fri 2 pm to 10:30 pm (seen 21 of the last 30 days)
2. Gym: going much less than before. 6 visits in the last 30 days, down from 11. Last visit was 9 days ago, a longer break than usual
3. Sleep: worse after late shifts. Average 6 h 10 min; after shifts ending past 11 pm 5 h 20 min (8 nights), other nights 6 h 50 min (19 nights)
4. Steps: average 11,400 a day; work days 14,200, days off 5,100
5. Music: 14 h a week, mostly Tame Impala and SZA; most of it while driving
6. Phone: 4 h 40 min a day; YouTube 1 h 25 min, Discord 50 min
7. Driving: 9 trips a week, usually to Work and Harbor Coffee
8. Tomorrow's calendar: dentist at 9:30 am
9. People who wrote most this week: Priya (31 messages), Leo (12)
10. Told me: my dog is called Rex"""
SELF = "You are Alfie, a small companion who lives on the user's phone. Witty, a little cheeky, never mean. Talk like a good friend: 1 to 3 short sentences, no lists, no emoji.\nIt is Saturday, December 26, 9:40 PM.\n" \
 "Notes from this phone about the user, numbered:\n" + FACTS + "\nAnswer from the notes. Put the number of each note you used in square brackets, like [3]. Use the numbers as written and never work out new ones. If the notes don't say, say you don't know. Things that happen together don't prove one causes the other."
ASK = {"know": ["Have I been slacking at the gym?", "So what do you actually know about me? Give me the interesting stuff.", "What's one thing I should change?", "Who's Priya?"]}
EV = [("Today is Monday June 1.\nMessage: dinner at moms sunday 5pm dont be late", "Dinner | Sunday | 5 PM | Mom's | -"), ("Today is Monday June 1.\nMessage: lol did you see that video", "NONE"), ("Today is Monday June 1.\nMessage: can we move the call to thurs? bring the numbers", "Call | Thursday | ? | ? | bring the numbers")]
TR = [("Coach: practice moved to 4 today", "DO"), ("Pizza app: 2 for 1 tonight only!", "SKIP"), ("Mom: call me when you can", "DO"), ("Game: your energy is full", "SKIP"), ("Bank: unusual sign-in, was this you?", "DO"), ("Leo reacted to your photo", "SKIP")]
JOBS = [("Copy a plan out of a message as: what | day | time | where | bring. Use ? when it isn't said. If there is no plan, say NONE.", EV, ["Today is Saturday December 26.\nMessage: yo can u come thru to leos thing next friday like 7ish, its at the bowling place on 5th, bring the cooler", "Today is Saturday December 26.\nMessage: haha yeah that was wild", "Today is Saturday December 26.\nMessage: your appointment with Dr. Lin is confirmed for 01/05 at 10:15 AM, 220 Oak Ave Suite 3"]),
 ("Does this notification need the person to do something? Say DO or SKIP.", TR, ["Bank: Your card ending 11 was declined at Harbor Coffee", "Game: Your crops are ready!", "Priya: are you still picking me up at 6?", "Shop: 40% off everything today", "School: Early closing tomorrow at noon", "Priya: lol same", "Delivery: Your package was left at the front door", "Video app: New from a channel you follow"])]
t = time.time()
with L.Engine(sys.argv[1], backend=L.Backend.CPU(), max_num_tokens=4096, cache_dir=sys.argv[2]) as e:
    print("load %.1fs" % (time.time() - t)); sc = L.SamplerConfig(top_k=40, top_p=.9, temperature=.3, seed=3)
    say = lambda r: "".join(x.get("text", "") for x in r["content"]).replace("\n", " / ")
    with e.create_conversation(system_message=SELF, sampler_config=sc, max_output_tokens=130, extra_context={"enable_thinking": False}) as c:
        for q in ASK["know"]: t = time.time(); r = c.send_message(q); print("> %s (%.1fs)\n   %s" % (q, time.time() - t, say(r)), flush=True)
    for sys_, ex, qs in JOBS:
        tm = lambda role, x: {"role": role, "content": [{"type": "text", "text": x}]}
        for q in qs:
            with e.create_conversation(messages=[tm("system", sys_)] + [m for a, b in ex for m in (tm("user", a), tm("assistant", b))], sampler_config=L.SamplerConfig(top_k=1, top_p=1, temperature=0.0, seed=3), max_output_tokens=40, extra_context={"enable_thinking": False}) as c: t = time.time(); r = c.send_message(q); print("# %s (%.1fs) -> %s" % (q.split("Message: ")[-1][:60], time.time() - t, say(r)), flush=True)
