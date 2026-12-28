"""How he talks. python talk.py MODEL.litertlm  (pip install litert-lm-api). The words are those of BrainTalk.self."""
import re, sys, pathlib
import litert_lm as L
L.set_min_log_severity(L.LogSeverity.ERROR)
src = (pathlib.Path(__file__).resolve().parents[2] / "app/src/main/java/app/ultimate/alfie/BrainTalk.kt").read_text()
man = dict(re.findall(r'Temper\.(\w+) -> "([^"]+)"', src)); parts = re.findall(r'append\("(.*)"\)', src[src.index("fun self("):src.index("fun tidy(") if "fun tidy(" in src else None])
def me(temper, facts, name="Alfie"):
    t = re.sub(r"\$\{facts.*?\)\}", lambda m: facts, "".join(parts)).replace("\\n", "\n").replace("$name", name).replace("${manner(temper)}", man[temper]).replace("$now", "Saturday, December 26, 9:40 PM").replace("$battery", "34")
    tone = re.search(r'TONE = "(.*)"', src)[1].replace("\\n", "\n"); t = t.replace("It is Saturday", tone + "It is Saturday", 1)
    return t if facts else re.sub(r"What the user told you.*\n", "", t)
ASK = [("Cheeky", "", ["I had a long day", "my boss moved my shift again without telling me", "so what should I do about it?"]),
       ("Sweet", "my dog is called Rex; my name is Sam", ["what's my dog's name?", "what's my mom's name?", "who am I?"]),
       ("Grumpy", "", ["good morning", "did you text my wife for me?", "who won the game tonight?"]),
       ("Hype", "", ["give me a wild idea for a music video", "tell me a short bedtime story about a robot"]),
       ("Fancy", "", ["why do cats purr?", "are you alive?", "what's 15 percent of 86?"])]
with L.Engine(sys.argv[1], backend=L.Backend.CPU(), max_num_tokens=4096, cache_dir="cache") as e:
    for temper, facts, qs in ASK:
        with e.create_conversation(system_message=me(temper, facts), sampler_config=L.SamplerConfig(top_k=40, top_p=.9, temperature=.7, seed=3), max_output_tokens=260, extra_context={"enable_thinking": False}) as c:
            print("==", temper, facts)
            for q in qs: r = c.send_message(q); print("  >", q, "\n   ", "".join(x.get("text", "") for x in r["content"]).replace("\n", " / "))
