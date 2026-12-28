"""Finding by meaning against finding by words. python meaning.py EMBEDDER.litertlm. All notes are made up, and no question shares its telling words with the note it is after.
Found with embeddinggemma-2-text-270m (165 MB): the right note came first for 21 of 23 questions and within three for all 23; by words 0 of 23. 768 numbers, no prefixes, 116 ms each here.
A question about something that isn't there still scores 0.66, close to the weakest right one (0.70), so the score alone can't say "nothing found": show them as the closest, never as the answer."""
import sys, time, re
import litert_lm as L
L.set_min_log_severity(L.LogSeverity.ERROR)
NOTES = ["Knee is killing me again after pushing carts all day", "Mom's flight lands at 6:40 on Thursday", "Told Kim about the job offer, she was so happy", "Rex chewed up my left sneaker", "Made carbonara, way better than last time", "Parked on level 3 next to the elevator",
 "Wifi at the cabin is on a sticker under the router", "Felt really down tonight, didn't want to see anyone", "Finished the beat for the summer track", "Paid the electric bill, 84 dollars", "Dentist says I grind my teeth, need a night guard", "Boss said I might get the lead spot in spring",
 "Rained so hard the lot flooded", "Lent Leo my drill", "Started reading that book about octopuses", "Car makes a clicking noise when I turn left", "Best sunset I've seen from the roof", "Cancel the gym before the 15th", "Sam's birthday, get her something with plants", "Idea: an app that turns your walk into a song",
 "Couldn't fall asleep until 4, too much coffee", "Got pulled over but only a warning", "Grandpa told the story about the boat again", "New headphones hurt my ears after an hour", "Budget: stop buying lunch at work"]
Q = [("when did my leg hurt", [0]), ("what time do I pick up my mother", [1]), ("good news I shared with someone", [2]), ("what did my dog destroy", [3]), ("pasta I cooked", [4]), ("where did I leave the car", [5]), ("password for the internet at the lake house", [6]), ("when was I sad", [7]), ("music I made", [8, 19]), ("how much was power this month", [9]),
 ("problem with my jaw", [10]), ("chance of a promotion", [11]), ("bad weather", [12]), ("who has my tools", [13]), ("sea animals", [14]), ("something wrong with my vehicle", [15]), ("beautiful evening sky", [16]), ("subscription to end", [17]), ("present for a friend", [18]), ("insomnia", [20]), ("trouble with police", [21]), ("family stories", [22]), ("save money", [24]), ("quantum physics homework", [])]
STOP = set("the a an of to for my i me it was when what who where did do is in at on with this that how much some something".split())
words = lambda s: {w[:5] for w in re.findall(r"[a-z]+", s.lower())} - STOP
with L.EmbeddingEngine(sys.argv[1], backend=L.Backend.CPU(), max_input_length=128) as e:
    def vec(l, pre, n): return [r.embedding if hasattr(r, "embedding") else r for r in e.compute_embedding_batch([[pre + x] for x in l], L.EmbeddingOptions(normalize=True, output_size=n))]
    try: vec(["x"], "", 256)
    except Exception as x: print("api:", x)
    r = e.compute_embedding(["x"], L.EmbeddingOptions(normalize=True, output_size=256)); print(type(r), str(r)[:200])
    def floats(r): return list(r if isinstance(r, (list, tuple)) else getattr(r, "values", None) or getattr(r, "embedding", None) or getattr(r, "embeddings", None))
    dot = lambda a, b: sum(x * y for x, y in zip(a, b))
    for name, qp, np in (("plain", "", ""), ("search prefixes", "task: search result | query: ", "title: none | text: ")):
        for n in (128, 256, 768):
            o = L.EmbeddingOptions(normalize=True, output_size=n); t = time.time(); N = [floats(e.compute_embedding([np + x], o)) for x in NOTES]; ms = (time.time() - t) * 1000 / len(NOTES); one = top = 0; right = []; wrong = []
            for q, want in Q:
                v = floats(e.compute_embedding([qp + q], o)); s = sorted(((dot(v, m), i) for i, m in enumerate(N)), reverse=True)
                if want: one += s[0][1] in want; top += any(i in want for _, i in s[:3]); right.append(max(x for x, i in s if i in want)); wrong.append(max(x for x, i in s if i not in want))
                else: none = s[0][0]
                if want and s[0][1] not in want and n == 256: print("  miss:", q, "->", NOTES[s[0][1]])
            print(f"{name}, {n} numbers: first {one}/{len(Q)-1}, in three {top}/{len(Q)-1}, {ms:.0f} ms each; right ones {min(right):.2f} to {max(right):.2f}, best wrong {sum(wrong)/len(wrong):.2f} on average, {max(wrong):.2f} at most; nothing there: {none:.2f}")
one = top = 0
for q, want in Q:
    if not want: continue
    s = sorted(((len(words(q) & words(n)), -i) for i, n in enumerate(NOTES)), reverse=True); one += s[0][0] > 0 and -s[0][1] in want; top += any(a > 0 and -i in want for a, i in s[:3])
print(f"by words: first {one}/{len(Q)-1}, in three {top}/{len(Q)-1}")
