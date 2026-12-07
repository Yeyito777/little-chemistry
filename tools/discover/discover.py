#!/usr/bin/env python3
"""Capability-discovery battery: runs short plain requests as real generations on a TEST server and scores which
optional capabilities each result used.

  discover.py run   --rcon-port 25582 --player LCDiscover --world ~/.cache/lc-x/server/world --out before.json
  discover.py score --world ... --out before.json          (rescore finished jobs, e.g. after editing MARKERS)
  discover.py compare before.json after.json
  discover.py suite --suite 4 --rcon-port 25582 --player LCDiscover --world ... --out recipes-before.json
                                           (player-style crafting recipes: the model names the result itself)

`run` needs a test server with RCON and one connected player (creation commands must come from a player; the battery
sends `execute as <player> run littlechemistry ... create <name>`). Use a FRESH copy of the world for every run: a
result from an earlier run shows up in later jobs' existing/ and would bias them. Never point it at the live server.
"""
import argparse
import json
import re
import socket
import sqlite3
import struct
import subprocess
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
EXOCORTEX_DB = Path.home() / "Workspace/exocortex/config/data/exocortex.sqlite3"
CATEGORIES = ("items", "blocks", "armors", "entities", "workstations")

# Capability -> regex over the result's Java (factory, behavior, its helpers). Builder calls or the capability's types.
MARKERS = {
    "abilities": r"DynamicAbilitySpec|\.abilities\(",
    "meter": r"DynamicMeter\b",
    "sounds": r"DynamicSound\.fromJson|\.sounds\(",
    "effects": r"DynamicEffectSpec|DynamicPotionSpec",
    "creatures": r"DynamicTamingSpec|DynamicBreedingSpec|DynamicMountSpec|DynamicBossSpec|DynamicMinions|DynamicMovementStyle"
                 r"|\.with(Taming|Breeding|Mount|Boss|Minions)\(",
    "vehicle": r"DynamicVehicleSpec",
    "dimension": r"DynamicDimensionSpec",
    "atmosphere": r"DynamicAtmosphere\b|\.withAtmosphere\(",
    "levelgen": r"LevelGenerator\b|DynamicRealmTerrain\.generated",
    "realmgraph": r"RealmLink\b|DynamicRealmRules|Realms\.(create|link|travel)",
    "npc": r"DynamicNpcSpec|\.npc\(",
    "worldgen": r"DynamicWorldgenSpec",
    "players": r"DynamicPlayerForms?\b|\.playerForm\(",
    "screens": r"DynamicScreenSpec|DynamicBook\b|DynamicDisplay\b|\.screens\(",
    "weather": r"DynamicWeatherSpec|DynamicWeather\.",
    "transport": r"DynamicTransportSpec|\.transport\(",
    "connections": r"DynamicBlockConnections|\.connections\(",
    "traits": r"DynamicTraits\b",
    "art": r"DynamicPaintingSpec|DynamicBannerPatternSpec|\.painting\(|\.bannerPattern\(",
    "renderfx": r"DynamicRenderFx|DynamicBeams\b|DynamicGlowLayer|DynamicBeamStyle",
    "screenfx": r"DynamicFxSpec|DynamicLightSpec|DynamicScreenFx|DynamicScreenEffect",
    "progression": r"DynamicProgressionSpec|\.progression\(",
    "enchantment": r"DynamicEnchantmentSpec",
    "fluid": r"DynamicFluidSpec",
    "blockrig": r"GeneratedContentApi\.blockRig|\.withRig\(",
    "heldmodel": r"\.heldModel\(",
    "particles": r"DynamicParticleDefinition|\.particles\(",
    "live": r"LiveFeature\b",
    "storage": r"DynamicStorageSpec",
    "workstation": r"DynamicWorkstationSpec",
}


def normalize_id(name):
    value = re.sub(r"[^a-z0-9]+", "_", name.lower()).strip("_")
    return value[:64].rstrip("_")


def rcon(port, password, *commands):
    sock = socket.create_connection(("127.0.0.1", port), timeout=30)

    def send(rid, kind, body):
        data = struct.pack("<ii", rid, kind) + body.encode() + b"\x00\x00"
        sock.sendall(struct.pack("<i", len(data)) + data)

    def read():
        size = struct.unpack("<i", sock.recv(4))[0]
        data = b""
        while len(data) < size:
            data += sock.recv(size - len(data))
        return struct.unpack("<ii", data[:8])[0], data[8:-2].decode(errors="replace")

    send(1, 3, password)
    if read()[0] == -1:
        sys.exit("rcon auth failed")
    out = []
    for command in commands:
        send(2, 2, command)
        out.append(read()[1])
    sock.close()
    return out


def db():
    return sqlite3.connect(f"file:{EXOCORTEX_DB}?mode=ro", uri=True, timeout=30)


def find_conversation(title, after_ms):
    with db() as conn:
        row = conn.execute("select id from conversations where title = ? and created_at >= ? and deleted_at is null "
                           "order by created_at limit 1", (title, after_ms)).fetchone()
    return row[0] if row else None


def conversation_stats(cid):
    with db() as conn:
        row = conn.execute("select created_at, updated_at, last_context_tokens from conversations where id = ?",
                           (cid,)).fetchone()
        per_turn = {}
        for (meta,) in conn.execute("select metadata_json from messages where conversation_id = ? and role = 'assistant'",
                                    (cid,)):
            if not meta:
                continue
            m = json.loads(meta)
            # `tokens` is the turn's running output count, repeated on each of its messages: keep each turn's last.
            turn = m.get("startedAt")
            per_turn[turn] = max(per_turn.get(turn, 0), int(m.get("tokens") or 0))
        tokens_total = sum(per_turn.values())
    if not row:
        return {}
    return {"minutes": round((row[1] - row[0]) / 60000, 1), "contextTokens": row[2], "tokens": tokens_total}


def contracts_read(cid):
    """Contracts the model opened itself (tool calls naming reference/contracts/*.md) plus the one `contract` returned."""
    try:
        text = subprocess.run(["exo", "history", cid], capture_output=True, text=True, timeout=120).stdout
    except Exception:
        return []
    text = re.sub(r"\x1b\[[0-9;]*m", "", text)
    start = text.find("▶ Assistant")
    seen = []
    for line in text[start:].splitlines():
        if not line.lstrip().startswith("╸"):
            continue
        for name in re.findall(r"contracts/([a-z-]+)\.md", line):
            if name not in seen:
                seen.append(name)
        if re.search(r"contracts/\*", line) and "*" not in seen:
            seen.append("*")
    return seen


def result_dir(gen, ident):
    for category in CATEGORIES:
        path = gen / category / ident
        if path.is_dir() and any(path.glob("*.java")):
            return path
    return None


def score_case(case, gen):
    ident = normalize_id(case["name"])
    folder = result_dir(gen, ident)
    if folder is None:
        return None
    sources = "".join(p.read_text(errors="replace") for p in folder.rglob("*.java"))
    helpers = gen / "helpers" / ident
    if helpers.is_dir():
        sources += "".join(p.read_text(errors="replace") for p in helpers.rglob("*.java"))
    used = sorted(cap for cap, pattern in MARKERS.items() if re.search(pattern, sources))
    hit = [any(cap in used for cap in group) for group in case["expect"]]
    return {"dir": str(folder), "used": used, "hit": hit}


def load_battery(path, only):
    cases = json.loads(Path(path).read_text())["cases"]
    if only:
        wanted = {normalize_id(x) for x in only.split(",")}
        cases = [c for c in cases if normalize_id(c["name"]) in wanted]
    return cases


def run(args):
    gen = Path(args.world).expanduser() / "little-chemistry/generation-workspace"
    cases = load_battery(args.battery, args.only)
    out_path = Path(args.out)
    results = json.loads(out_path.read_text()) if out_path.exists() else {}
    log = Path(args.server_log).expanduser() if args.server_log else None
    pending = [c for c in cases if c["name"] not in results or results[c["name"]].get("status") not in ("done", "failed")]
    active = {}

    def save():
        out_path.write_text(json.dumps(results, indent=1))

    while pending or active:
        while pending and len(active) < args.concurrency:
            case = pending.pop(0)
            ident = normalize_id(case["name"])
            if result_dir(gen, ident):
                print(f"skip {case['name']}: {ident} already exists in this world", flush=True)
                continue
            submitted = int(time.time() * 1000)
            reply = rcon(args.rcon_port, args.password,
                         f"execute as {args.player} run littlechemistry {case['type']} create {case['name']}")[0]
            print(f"submit {case['name']}: {reply.strip()[:120]}", flush=True)
            active[case["name"]] = {"case": case, "submitted": submitted, "cid": None, "idleSince": None}
            results[case["name"]] = {"status": "running", "submitted": submitted}
            save()
        time.sleep(20)
        log_text = log.read_text(errors="replace") if log and log.exists() else ""
        for name, job in list(active.items()):
            case = job["case"]
            if job["cid"] is None:
                job["cid"] = find_conversation("Create " + name, job["submitted"] - 5000)
                if job["cid"]:
                    results[name]["conversation"] = job["cid"]
            scored = score_case(case, gen)
            elapsed = time.time() - job["submitted"] / 1000
            finished = job["cid"] and f"Generation conversation {job['cid']} finished" in log_text
            if scored is None and finished:
                job["idleSince"] = job["idleSince"] or time.time()
            if scored or (job["idleSince"] and time.time() - job["idleSince"] > 120) or elapsed > args.timeout * 60:
                results[name].update({"status": "done" if scored else "failed"})
                if scored:
                    results[name].update(scored)
                if job["cid"]:
                    results[name].update(conversation_stats(job["cid"]))
                    results[name]["contracts"] = contracts_read(job["cid"])
                print(f"{results[name]['status']} {name}: used={results[name].get('used')} "
                      f"hit={results[name].get('hit')} contracts={results[name].get('contracts')}", flush=True)
                del active[name]
                save()
    report(cases, results)


def rescore(args):
    gen = Path(args.world).expanduser() / "little-chemistry/generation-workspace"
    cases = load_battery(args.battery, args.only)
    out_path = Path(args.out)
    results = json.loads(out_path.read_text())
    for case in cases:
        entry = results.get(case["name"])
        if not entry:
            continue
        scored = score_case(case, gen)
        if scored:
            entry.update(scored)
            entry["status"] = "done"
        if entry.get("conversation"):
            entry.update(conversation_stats(entry["conversation"]))
            entry["contracts"] = contracts_read(entry["conversation"])
    out_path.write_text(json.dumps(results, indent=1))
    report(cases, results)


def summary(cases, results):
    groups = hits = done = 0
    minutes = []
    out_tokens = []
    for case in cases:
        entry = results.get(case["name"], {})
        if entry.get("status") != "done":
            groups += len(case["expect"])
            continue
        done += 1
        groups += len(case["expect"])
        hits += sum(entry["hit"])
        if entry.get("minutes"):
            minutes.append(entry["minutes"])
        if entry.get("tokens"):
            out_tokens.append(entry["tokens"])
    avg = lambda xs: round(sum(xs) / len(xs), 1) if xs else 0
    return {"cases": len(cases), "done": done, "expected": groups, "hit": hits,
            "avgMinutes": avg(minutes), "avgTokens": avg(out_tokens)}


def report(cases, results):
    print(f"\n| request | expected | used | contracts opened | min |")
    print("|---|---|---|---|---|")
    for case in cases:
        e = results.get(case["name"], {})
        expected = " + ".join("/".join(g) for g in case["expect"])
        mark = "FAILED" if e.get("status") != "done" else ("ok" if all(e["hit"]) else "MISS")
        print(f"| {case['name']} | {expected} ({mark}) | {', '.join(e.get('used', []))} | "
              f"{', '.join(e.get('contracts', []))} | {e.get('minutes', '')} |")
    s = summary(cases, results)
    print(f"\nscore: {s['hit']}/{s['expected']} expected capabilities used; {s['done']}/{s['cases']} jobs finished; "
          f"avg {s['avgMinutes']} min, {s['avgTokens']} output tokens per job")


def compare(args):
    cases = load_battery(args.battery, None)
    a = json.loads(Path(args.before).read_text())
    b = json.loads(Path(args.after).read_text())
    print("| request | expected | before | after |\n|---|---|---|---|")
    for case in cases:
        def cell(e):
            if not e or e.get("status") != "done":
                return "failed" if e else "-"
            return ("ok " if all(e["hit"]) else "MISS ") + ",".join(e.get("used", []))
        print(f"| {case['name']} | {' + '.join('/'.join(g) for g in case['expect'])} | {cell(a.get(case['name']))} | "
              f"{cell(b.get(case['name']))} |")
    for label, res in (("before", a), ("after", b)):
        s = summary(cases, res)
        print(f"{label}: {s['hit']}/{s['expected']} hit, {s['done']}/{s['cases']} finished, avg {s['avgMinutes']} min, "
              f"{s['avgTokens']} output tokens")


SUITES = HERE.parents[1] / "src/main/resources/data/little_chemistry/generation_test"


def load_suite(number):
    data = json.loads((SUITES / f"{number}.json").read_text())
    cases = []
    for recipe in data["recipes"]:
        if "expect" not in recipe:
            continue
        cells = []
        for index, item in enumerate(recipe["ingredients"]):
            if item:
                cells.append((index % recipe["width"], index // recipe["width"], item))
        cases.append({"name": recipe["label"], "expect": recipe["expect"], "grid": sorted(cells)})
    return cases


def request_grid(cid):
    """The (x, y, itemId) cells of a crafting conversation's recipe, or None."""
    with db() as conn:
        row = conn.execute("select content_json from messages where conversation_id = ? and sequence = 0",
                           (cid,)).fetchone()
    if not row:
        return None
    text = json.loads(row[0])
    text = text if isinstance(text, str) else "".join(b.get("text", "") for b in text if isinstance(b, dict))
    start = text.find("Recipe:\n{")
    if start < 0:
        return None
    try:
        recipe, _ = json.JSONDecoder().raw_decode(text[start + len("Recipe:\n"):])
    except ValueError:
        return None
    return sorted((c["x"], c["y"], c["itemId"]) for c in recipe.get("grid", []) if c.get("itemId"))


def chosen_name(cid):
    """The last displayName the model wrote to .littlechemistry/result.json."""
    with db() as conn:
        text = "".join(r[0] for r in conn.execute(
            "select content_json from messages where conversation_id = ? and role = 'assistant'", (cid,)))
    names = re.findall(r'displayName\\\\*"\s*:\s*\\\\*"([^"\\]+)', text)
    return names[-1] if names else None


def suite_run(args):
    gen = Path(args.world).expanduser() / "little-chemistry/generation-workspace"
    cases = load_suite(args.suite)
    out_path = Path(args.out)
    results = json.loads(out_path.read_text()) if out_path.exists() else {}
    log = Path(args.server_log).expanduser() if args.server_log else None
    if not results:
        submitted = int(time.time() * 1000)
        reply = rcon(args.rcon_port, args.password, f"execute as {args.player} run littlechemistry test {args.suite}")[0]
        print(f"suite {args.suite}: {reply.strip()[:200]}", flush=True)
        results = {c["name"]: {"status": "running", "submitted": submitted} for c in cases}
        out_path.write_text(json.dumps(results, indent=1))
    deadline = time.time() + args.timeout * 60
    while any(r["status"] == "running" for r in results.values()) and time.time() < deadline:
        time.sleep(20)
        log_text = log.read_text(errors="replace") if log and log.exists() else ""
        submitted = min(r["submitted"] for r in results.values())
        with db() as conn:
            rows = conn.execute("select id from conversations where title like 'Invent % result' and created_at >= ? "
                                "and deleted_at is null order by created_at", (submitted - 5000,)).fetchall()
        claimed = {r.get("conversation") for r in results.values()}
        for (cid,) in rows:
            if cid in claimed:
                continue
            grid = request_grid(cid)
            for case in cases:
                entry = results[case["name"]]
                if entry.get("conversation") is None and grid is not None and [list(c) for c in grid] == [list(c) for c in case["grid"]]:
                    # Another server running the same suite would race here; finish_case only scores a result
                    # this world's workspace holds.
                    entry["conversation"] = cid
                    claimed.add(cid)
                    break
        for case in cases:
            entry = results[case["name"]]
            cid = entry.get("conversation")
            if entry["status"] != "running" or not cid:
                continue
            if f"Generation conversation {cid} finished" not in log_text:
                continue
            finish_case(case, entry, gen)
            print(f"{entry['status']} {case['name']} -> {entry.get('result')}: used={entry.get('used')} "
                  f"hit={entry.get('hit')} contracts={entry.get('contracts')}", flush=True)
        out_path.write_text(json.dumps(results, indent=1))
    suite_report(cases, results)


def finish_case(case, entry, gen):
    cid = entry["conversation"]
    name = chosen_name(cid)
    entry["result"] = name
    folder = result_dir(gen, normalize_id(name)) if name else None
    if folder is None:
        entry["status"] = "failed"
    else:
        sources = "".join(p.read_text(errors="replace") for p in folder.rglob("*.java"))
        helpers = gen / "helpers" / normalize_id(name)
        if helpers.is_dir():
            sources += "".join(p.read_text(errors="replace") for p in helpers.rglob("*.java"))
        used = sorted(cap for cap, pattern in MARKERS.items() if re.search(pattern, sources))
        entry.update({"status": "done", "dir": str(folder), "used": used,
                      "hit": [any(cap in used for cap in group) for group in case["expect"]]})
    entry.update(conversation_stats(cid))
    entry["contracts"] = contracts_read(cid)


# Capabilities every kind may use without it being a bolt-on (behavior plumbing, vanilla-style particles).
BASELINE = {"live", "traits", "particles", "storage", "workstation"}


def suite_report(cases, results):
    print("\n| recipe | result | expected | used | contracts opened | min |\n|---|---|---|---|---|---|")
    for case in cases:
        e = results.get(case["name"], {})
        expected = " + ".join("/".join(g) for g in case["expect"]) or "(control)"
        if e.get("status") != "done":
            mark = e.get("status", "-").upper()
        elif case["expect"]:
            mark = "ok" if all(e["hit"]) else "MISS"
        else:
            extra = [c for c in e["used"] if c not in BASELINE]
            mark = "plain" if not extra else "extra: " + ",".join(extra)
        print(f"| {case['name']} | {e.get('result', '')} | {expected} ({mark}) | {', '.join(e.get('used', []))} | "
              f"{', '.join(e.get('contracts', []))} | {e.get('minutes', '')} |")
    s = summary([c for c in cases if c["expect"]], results)
    controls = [c for c in cases if not c["expect"] and results.get(c["name"], {}).get("status") == "done"]
    extras = sum(len([u for u in results[c["name"]]["used"] if u not in BASELINE]) for c in controls)
    tokens = [results[c["name"]]["tokens"] for c in cases if results.get(c["name"], {}).get("tokens")]
    minutes = [results[c["name"]]["minutes"] for c in cases if results.get(c["name"], {}).get("minutes")]
    print(f"\nscore: {s['hit']}/{s['expected']} expected capabilities used; controls: {extras} optional capabilities "
          f"across {len(controls)} plain recipes; avg {round(sum(minutes) / max(1, len(minutes)), 1)} min, "
          f"{round(sum(tokens) / max(1, len(tokens)))} output tokens per job")


def suite_rescore(args):
    gen = Path(args.world).expanduser() / "little-chemistry/generation-workspace"
    cases = load_suite(args.suite)
    results = json.loads(Path(args.out).read_text())
    for case in cases:
        entry = results.get(case["name"])
        if entry and entry.get("conversation"):
            finish_case(case, entry, gen)
    Path(args.out).write_text(json.dumps(results, indent=1))
    suite_report(cases, results)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)
    for name in ("run", "score"):
        s = sub.add_parser(name)
        s.add_argument("--world", required=True)
        s.add_argument("--out", required=True)
        s.add_argument("--battery", default=str(HERE / "battery.json"))
        s.add_argument("--only", help="comma-separated request names")
        if name == "run":
            s.add_argument("--rcon-port", type=int, required=True)
            s.add_argument("--password", default="lc5test")
            s.add_argument("--player", required=True)
            s.add_argument("--server-log", help="server stdout log, to notice jobs that end without a result")
            s.add_argument("--concurrency", type=int, default=6)
            s.add_argument("--timeout", type=float, default=75, help="minutes per job")
    for name in ("suite", "suite-score"):
        s = sub.add_parser(name)
        s.add_argument("--suite", type=int, required=True, help="generation_test suite number (4, 5)")
        s.add_argument("--world", required=True)
        s.add_argument("--out", required=True)
        if name == "suite":
            s.add_argument("--rcon-port", type=int, required=True)
            s.add_argument("--password", default="lc5test")
            s.add_argument("--player", required=True)
            s.add_argument("--server-log", required=True, help="server stdout log: jobs end when it reports them finished")
            s.add_argument("--timeout", type=float, default=90, help="minutes for the whole suite")
    c = sub.add_parser("compare")
    c.add_argument("before")
    c.add_argument("after")
    c.add_argument("--battery", default=str(HERE / "battery.json"))
    args = p.parse_args()
    {"run": run, "score": rescore, "compare": compare, "suite": suite_run, "suite-score": suite_rescore}[args.cmd](args)


if __name__ == "__main__":
    main()
