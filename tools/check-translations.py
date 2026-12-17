#!/usr/bin/env python3
"""Check that every T("...") in the Kotlin sources can be translated by assets/lang/zh.json."""
import json, pathlib, re, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
pack = json.loads((ROOT / "app/src/main/assets/lang/zh.json").read_text(encoding="utf-8"))
exact = set(pack["exact"])
rules = [(re.compile(p[0]), p[1]) for p in pack["rules"]]  # [pattern, replacement, groups?]

CALL = re.compile(r'T\(("(?:[^"\\]|\\.)*")\)')
NUMERIC = re.compile(r'^[\s\d%:.,–\-]*$')

def sample(s: str) -> str:
    s = re.sub(r"\$\{[^}]*\}", "7", s)
    for k, v in {"$h": "2", "$m": "30", "$it": "2", "$name": "Pasta", "$time": "8:00",
                 "$at": "7:00", "$picked": "3", "$lit": "62", "$version": "1.26"}.items():
        s = s.replace(k, v)
    return s

def main() -> int:
    literals = []
    for f in (ROOT / "app/src/main/java").rglob("*.kt"):
        for m in CALL.finditer(f.read_text(encoding="utf-8")):
            literals.append((f, m.group(1)[1:-1].replace('\\"', '"')))
    missing = []
    for f, s in literals:
        t = sample(s)
        if t in exact or any(r.fullmatch(t) for r in (rx for rx, _ in rules)):
            continue
        if NUMERIC.fullmatch(t):
            continue  # pure numbers, nothing to translate
        missing.append((f.relative_to(ROOT), s))
    print(f"语言包条目 {len(exact)} 条整句 / {len(rules)} 条规则")
    print(f"代码中 T() 调用 {len(literals)} 处，未命中 {len(missing)} 处")
    for f, s in missing:
        print(f"  MISS {f}: {s}")
    return 1 if missing else 0

if __name__ == "__main__":
    sys.exit(main())
