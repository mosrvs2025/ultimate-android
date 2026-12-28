"""Does he answer well from what Lookup puts in front of him? python looks.py MODEL.litertlm CACHE_DIR. All data made up; the notes are worded as the app words them."""
import sys, time
import litert_lm as L
L.set_min_log_severity(L.LogSeverity.ERROR)
SELF = "You are Alfie, a small companion living on the user's phone. Witty, warm, a little cheeky. Answer in 1 to 3 short sentences. It is Wednesday, June 10, 3:00 PM."
FILL = ["Places: Home: usually there 11 PM to 1 PM, last seen there Wednesday, Jun 10", "Phone use: Opens most: Chrome, Messages, YouTube", "Music and videos: About 6 h 10 min a week, most time with: Daft Punk", "People: Wrote most this week: Kim (14 notifications), Leo (6 notifications)"]
Q = [("Did I walk more yesterday than Friday?", ["Health: Steps: 9,120 steps yesterday, 4,300 steps on Friday. That is more yesterday than on Friday"]),
     ("Do I need to leave early or dress warm tomorrow morning?", ["Calendar: Tomorrow: Dentist, 9:30 AM to 10:15 AM; Work, 2:00 PM to 10:30 PM. It rains when Dentist starts, and is dry when Work starts", "Weather: Tomorrow: 41\u00b0 to 61\u00b0, rain from 8 AM to 12 PM"]),
     ("Is Friday a good day to see Leo?", ["Calendar: On Friday: Work, 2:00 PM to 10:30 PM. Free before 2:00 PM"]),
     ("Am I free on Saturday?", ["Calendar: On Saturday: nothing on the calendar"]),
     ("Did I sleep better last week or this week?", ["Health: Sleep: 7 h 5 min a day last week, 6 h 2 min a day this week. That is more last week than this week"]),
     ("How did I sleep last night?", ["Health: Sleep: 5 h 12 min last night, less than your usual 7 h 0 min"]),
     ("Can I bike to work tomorrow?", ["Weather: Tomorrow: 41\u00b0 to 61\u00b0, rain from 8 AM to 12 PM", "Calendar: Tomorrow: Work, 2:00 PM to 10:30 PM. It is dry when Work starts"]),
     ("Can I go for a run tonight?", ["Weather: Tonight: 58\u00b0 to 70\u00b0, dry", "Calendar: Tonight: nothing on the calendar"]),
     ("What have I got tomorrow?", ["Calendar: Tomorrow: Dentist, 9:30 AM to 10:15 AM; Work, 2:00 PM to 10:30 PM. Free before 9:30 AM, 10:15 AM to 2:00 PM"]),
     ("Should I wear a jacket on Friday?", ["Weather: On Friday: 72\u00b0 to 88\u00b0, dry"]),
     ("What did Leo want yesterday?", ["People: yesterday: heard from Kim, Leo"])]
RULES = "\nAnswer from the notes. Put the number of each note you used in square brackets, like [3]. Use the numbers as written and never work out new ones. If the notes don't say, say you don't know. Things that happen together don't prove that one causes the other."
AHEAD = "\nThis is about a day to come. Start with what the notes say is on that day and the weather, with the times, then say what that means for the question. Never say you don't know when the calendar or the weather note is about that day."
tm = lambda role, x: {"role": role, "content": [{"type": "text", "text": x}]}
with L.Engine(sys.argv[1], backend=L.Backend.CPU(), max_num_tokens=4096, cache_dir=sys.argv[2]) as e:
    for q, n in Q:
        notes = "\nNotes from this phone about the user, numbered:\n" + "\n".join(f"{i+1}. {x}" for i, x in enumerate(n + FILL)); t = time.time()
        with e.create_conversation(messages=[tm("system", SELF + notes + RULES + (AHEAD if any(x.startswith(("Calendar", "Weather")) for x in n) else ""))], sampler_config=L.SamplerConfig(top_k=1, top_p=1, temperature=0.0, seed=3), max_output_tokens=120) as c: r = c.send_message(q)
        print(">", q, "\n  ", "".join(x.get("text", "") for x in r["content"]).strip().replace("\n", " / "), f"({time.time()-t:.1f} s)", flush=True)
