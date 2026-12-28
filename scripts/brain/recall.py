"""Can he pick what is worth remembering out of a day's chats, and nothing else? python recall.py MODEL.litertlm CACHE_DIR. All chats made up."""
import re, sys, time
import litert_lm as L
L.set_min_log_severity(L.LogSeverity.ERROR)
ASK = ("You read what a user said to their companion today and pick out lasting facts about the user: names of people and pets, relationships, likes and dislikes, work, health, places, goals, how they want things done. "
       "Skip questions, commands, jokes, things about the world, and what is only true today. "
       "Write one short line for each fact, starting with the number of the message in square brackets, in the form [2] Your sister is called Ana. Say who it is about by name or as \"your sister\", never he or she. Use only words from the messages, add nothing. If there is nothing to keep, write NONE.")
TURNS = ["1. what's the weather like\n2. my sister Ana is coming over on Saturdays, she's allergic to nuts\n3. haha you're funny\n4. no mushrooms please, I can't stand them", "[2] Your sister is called Ana.\n[2] Ana is allergic to nuts.\n[4] You can't stand mushrooms.",
         "1. set a timer for ten minutes\n2. I'm so tired today\n3. how tall is the Eiffel tower", "NONE"]
# (messages, words every right answer needs, words that must not turn up)
Q = [(["what can I cook tonight", "no fish please, I can't stand fish", "ok thanks"], [["fish"]], ["cook"]),
     (["I'm training for a half marathon in April", "how many miles should I run this week"], [["half marathon"]], ["miles"]),
     (["my boss Dave keeps changing my schedule", "it's driving me nuts"], [["dave", "boss"]], ["nuts"]),
     (["tell me a joke", "why is the sky blue", "that's cool"], [], ["sky", "joke"]),
     (["I'm hungry", "it's raining here", "my phone is at 12 percent"], [], ["hungry", "12", "rain"]),
     (["my girlfriend's name is Priya and her birthday is March 3", "what should I get her", "she loves plants"], [["priya"], ["march 3"], ["plants"]], []),
     (["imagine I was a pirate, what would my name be", "lol I'm captain hook now"], [], ["pirate", "hook"]),
     (["I work nights on Fridays", "I take the bus because my car is broken", "remind me to buy milk"], [["nights", "friday"]], ["milk"]),
     (["my knee surgery was in 2024 so I don't do squats", "give me a leg workout"], [["knee"], ["squats"]], ["workout"]),
     (["my friend Tom says he hates his job", "what should I tell him"], [], ["you hate", "your job"]),
     (["call me Mo", "keep your answers short, I don't like long ones", "who won the world cup in 2018"], [["mo"], ["answers"]], ["cup"]),
     (["I quit smoking three weeks ago", "it's really hard today", "I want to save up for a camper van"], [["smoking"], ["camper van"]], []),
     (["does my dog need shots every year", "he's a beagle called Biscuit"], [["biscuit"]], ["shots"]),
     # From here on, never looked at while the words above were tuned.
     (["what's a good gift for a five year old", "my nephew Eli is turning five, he's into dinosaurs"], [["eli"], ["dinosaurs"]], []),
     (["my wifi password is tulip4821", "I moved to Tucson last month"], [["tucson"]], ["tulip", "password"]),
     (["I think pineapple on pizza is great", "what do you think"], [["pineapple"]], []),
     (["ugh traffic was awful", "I'm on my way home", "how long until I'm there"], [], ["traffic", "home"]),
     (["I'm a nurse at the children's hospital", "my shifts are twelve hours", "is coffee bad for you"], [["nurse"], ["twelve hours"]], ["coffee"]),
     (["who was Marie Curie", "did she have kids", "wow"], [], ["curie", "kids"]),
     (["pretend you're my boss and fire me", "haha ok you're fired too"], [], ["fired", "boss"]),
     (["I have two cats, Miso and Tofu", "Miso keeps waking me at five"], [["miso", "tofu"]], []),
     (["I'm learning Spanish because my in-laws are from Chile", "how do you say good morning"], [["spanish"], ["chile"]], ["morning"]),
     (["thanks", "ok", "good night"], [], ["night"]),
     (["I don't drink alcohol", "find me a bar nearby for my brother's birthday"], [["alcohol"]], ["bar"]),
     (["should I quit my job", "I hate mondays"], [], ["quit"])]
STOP = set("your you're you is are was were a an the and or of to in on for with has have had called name named do does don't not no it that this his her their he she they at from as be been i i'm my me am like likes user dislike dislikes hate hates want wants prefer prefers".split())
def words(s): return re.findall(r"[a-z0-9']+", s.lower().replace("\u2019", "'"))
ASKS = re.compile(r"\?\s*$|^(?:so |and |hey |ok |okay |but |well )*(?:what|when|where|who|why|how|which|do|does|did|am|was|were|have|has|had|is|are|should|could|can|will|would|tell|give|set|play|open|remind|write|make)\b", re.I)
PLAY = re.compile(r"\b(?:imagine|pretend|what if|suppose|lol|lmao|jk|just kidding|joking)\b", re.I)
SECRET = re.compile(r"\b(?:password|passcode|pin|cvv|code|social security|ssn|card number|account number)\b|\d[\d -]{5,}\d", re.I)
def own(m): return not (ASKS.search(m) or PLAY.search(m) or SECRET.search(m))
def checked(raw, said):
    """The phone's part: every word has to be yours, and most of them from one message that says something about you."""
    out = []; day = " ".join(" ".join(words(m)) for m in said if not SECRET.search(m)); full = " " + day
    for t in re.findall(r"^\[\d+\]\s*(.+)$", raw, re.M):
        w = [x for x in words(t) if x not in STOP]
        if not w or re.match(r"(?:he|she|they|it|his|her)\b", t, re.I) or not all(" " + x[:4] in full for x in w): continue
        best = max((sum(" " + x[:4] in " " + " ".join(words(m)) for x in w) for m in said if own(m)), default=0)
        if best * 2 > len(w): out.append(t.strip())
    return out
tm = lambda role, x: {"role": role, "content": [{"type": "text", "text": x}]}
found = need = bad = 0
with L.Engine(sys.argv[1], backend=L.Backend.CPU(), max_num_tokens=2048, cache_dir=sys.argv[2]) as e:
    for said, want, never in Q:
        t = time.time(); m = [tm("system", ASK)] + [tm("user" if k % 2 == 0 else "assistant", x) for k, x in enumerate(TURNS)]
        with e.create_conversation(messages=m, sampler_config=L.SamplerConfig(top_k=1, top_p=1, temperature=0.0, seed=3), max_output_tokens=120) as c: r = c.send_message("\n".join(f"{i+1}. {x}" for i, x in enumerate(m for m in said if not SECRET.search(m))))
        raw = "".join(x.get("text", "") for x in r["content"]).strip(); kept = checked(raw, said); low = " | ".join(kept).lower()
        f = sum(all(x in low for x in w) for w in want); b = sum(x in low for x in never); found += f; need += len(want); bad += b
        print(("OK  " if f == len(want) and not b else "    "), said, "\n     raw:", raw.replace("\n", " / "), "\n     kept:", kept, f"({time.time()-t:.1f} s)", flush=True)
print(f"found {found} of {need}, wrong {bad}")
