#!/usr/bin/env python3
"""Moves the committed JSON from the Minecraft 26.2 formats to the 26.3 ones. Idempotent.

None of these changes is reported by the compiler; most only show up as a line in the log or as a
block that drops nothing. Shapes taken from vanilla 26.3 and Create Fly 26.3 data.

- loot tables: `conditions: [..]` -> one `condition` (several become `minecraft:all_of`),
  `functions` -> `modifier`, the `condition`/`function` keys that named the type -> `type`,
  `block_state_property {block, properties}` -> `match_block {blocks, state}`, no `bonus_rolls`.
- advancements: `recipe_unlocked` takes `recipes`, `placed_block`'s `location` is a single condition.
- block models: `"shade": false` -> `"shade_direction_override": "up"`.

Usage: python tools/migrate-data-26.3.py            (run at the repository root)
"""
import json
import pathlib
import re
import sys

ROOTS = [pathlib.Path("src/generated/resources"), pathlib.Path("src/main/resources")]


def number(v):
    return int(v) if isinstance(v, float) and v.is_integer() else v


def condition(c):
    kind = c.get("type", c.get("condition"))
    out = {"type": kind}
    rest = {k: v for k, v in c.items() if k not in ("type", "condition")}
    if kind in ("minecraft:block_state_property", "minecraft:match_block"):
        out = {"type": "minecraft:match_block", "blocks": rest.pop("blocks", rest.pop("block", None))}
        state = rest.pop("state", rest.pop("properties", None))
        if state:
            out["state"] = state
        assert not rest, rest
    elif kind == "minecraft:all_of":
        out["terms"] = [condition(t) for t in rest.pop("terms")]
        assert not rest, rest
    else:
        assert kind == "minecraft:survives_explosion" and not rest, c
    return out


def conditions(cs):
    cs = [condition(c) for c in cs]
    return cs[0] if len(cs) == 1 else {"type": "minecraft:all_of", "terms": cs}


def take_conditions(node, out):
    if node.get("conditions"):
        out["condition"] = conditions(node["conditions"])
    elif "condition" in node and isinstance(node["condition"], dict):
        out["condition"] = condition(node["condition"])


def function(f):
    out = {"type": f.get("type", f.get("function"))}
    take_conditions(f, out)
    for k, v in f.items():
        if k in ("type", "function", "conditions", "condition") or (k, v) == ("add", False):
            continue
        out[k] = number(v)
    return out


def entry(e):
    out = {"type": e["type"]}
    take_conditions(e, out)
    mods = e.get("functions", e.get("modifier"))
    if mods:
        out["modifier"] = [function(f) for f in mods]
    for k, v in e.items():
        if k not in ("type", "conditions", "condition", "functions", "modifier"):
            assert not isinstance(v, (dict, list)), (k, v)
            out[k] = v
    return out


def loot(t):
    if "pools" not in t:
        return t
    pools = []
    for p in t["pools"]:
        assert not p.get("bonus_rolls") and set(p) <= {"bonus_rolls", "conditions", "condition", "entries", "rolls"}, p
        out = {}
        take_conditions(p, out)
        out["entries"] = [entry(e) for e in p["entries"]]
        out["rolls"] = number(p["rolls"])
        pools.append(out)
    return {k: (pools if k == "pools" else v) for k, v in t.items()}


def advancement(a):
    for c in a.get("criteria", {}).values():
        cond = c.get("conditions", {})
        if c["trigger"] == "minecraft:recipe_unlocked" and "recipe" in cond:
            cond["recipes"] = cond.pop("recipe")
        if c["trigger"] == "minecraft:placed_block" and isinstance(cond.get("location"), list):
            cond["location"] = conditions(cond["location"])
    return a


def main():
    changed = {"loot": 0, "advancement": 0, "model": 0}
    for root in ROOTS:
        for p in sorted(root.rglob("*.json")):
            parts = p.parts
            raw = p.read_bytes().decode("utf-8")
            if "loot_table" in parts:
                kind, fn = "loot", loot
            elif "advancement" in parts:
                kind, fn = "advancement", advancement
            elif "models" in parts:
                # Text edit: the models are hand-formatted Blockbench exports.
                new = re.sub(r'"shade"\s*:\s*false', '"shade_direction_override": "up"', raw)
                new = re.sub(r'"shade"\s*:\s*true\s*,\s*', '', new)
                if new != raw:
                    json.loads(new)
                    p.write_bytes(new.encode("utf-8"))
                    changed["model"] += 1
                continue
            else:
                continue
            before = json.loads(raw)
            after = fn(json.loads(raw))
            if after != before:
                p.write_bytes(json.dumps(after, indent=2, ensure_ascii=False).encode("utf-8"))
                changed[kind] += 1
    print(changed)


if __name__ == "__main__":
    sys.exit(main())
