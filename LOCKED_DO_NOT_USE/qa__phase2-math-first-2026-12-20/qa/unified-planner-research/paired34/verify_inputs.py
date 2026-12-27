"""Verify and summarize historical input manifest, not timer outcomes."""
import collections, hashlib, json, pathlib, sys
p=pathlib.Path(sys.argv[1]); raw=p.read_bytes()
rows=[json.loads(line) for line in raw.splitlines()]
assert len(rows)==4000
by_id={r["id"]:r for r in rows}
assert len(by_id)==4000
counts=collections.Counter((r["example"],r["profile"]) for r in rows)
checks=2
for ex in "ABCD":
    assert counts[(ex,"natural")]==600 and counts[(ex,"mixed")]==300 and counts[(ex,"intensive")]==100
    checks+=3
    cutoff=10800000 if ex in "AB" else 5400000
    seed_offset={"A":0,"B":100000,"C":200000,"D":200000}[ex]
    for i in range(1000):
        r=by_id[f"{ex}-{i:04d}"]
        assert r["seed"]==202612150168+seed_offset+i*1000003
        ops=r["opportunities"]
        assert all(0<=o["at_ms"]<cutoff for o in ops)
        assert all(a["at_ms"]<=b["at_ms"] for a,b in zip(ops,ops[1:]))
        assert all(o["action"] in ("NEXT","RESTART","REPEAT","PAUSE") for o in ops)
        assert all(o["follow"] in ("RESUME","NEXT","RESTART","REPEAT") for o in ops)
        if ex=="C":
            q=by_id[f"D-{i:04d}"]
            assert r["opportunities"]==q["opportunities"]
            checks+=1
        checks+=5
print(f"historical_input_manifest checks={checks} scripts={len(rows)} opportunities={sum(len(r['opportunities']) for r in rows)} sha256={hashlib.sha256(raw).hexdigest()}")
print("HISTORICAL_INPUT_GATE_OK; inputs only, no timer executions")
