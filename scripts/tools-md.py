#!/usr/bin/env python3
"""Makes docs/TOOLS.md from what the two full editions really register. First run ToolInventoryTest in both:
   gradle :app:testUltimateplusDebugUnitTest :app:testUltimateDebugUnitTest --tests '*ToolInventoryTest'"""
import pathlib
root = pathlib.Path(__file__).parent.parent
def read(f): return [l.split("\t") for l in (root / f"app/build/tool-inventory-{f}.txt").read_text().splitlines()]
plus, plain = read("ultimateplus"), {t[0] for t in read("ultimate")}
out = [f"# Every tool", "", f"**{len(plus)}** in Ultimate+, **{len(plain)}** in Ultimate, which has no internet permission. Made by `scripts/tools-md.py` from the app itself; don't edit it by hand.", "",
       "| Tool | What it says it does | Also in Ultimate |", "| --- | --- | --- |"]
out += [f"| **{t}** | {d.replace('|', '/')} | {'yes' if i in plain else ''} |" for i, t, d in sorted(plus, key=lambda x: x[1].lower())]
(root / "docs/TOOLS.md").write_text("\n".join(out) + "\n")
