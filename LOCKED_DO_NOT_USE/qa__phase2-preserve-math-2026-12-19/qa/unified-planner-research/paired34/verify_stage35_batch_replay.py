"""Compare uncompressed native event/run streams to the verified prior
four-shard same-strategy experiment, not just outcome totals."""
import gzip,hashlib,json,sys
from pathlib import Path
root=Path(sys.argv[1]);shard=sys.argv[2].removeprefix('shard-')
expected=json.loads(Path(sys.argv[3]).read_text())[shard]
result={}
for mode in ('optimized','preserve'):
    result[mode]={}
    for kind in ('runs','events'):
        path=root/mode/f'UNIFIED-{kind}.jsonl.gz'
        with gzip.open(path,'rb') as f:actual=hashlib.file_digest(f,'sha256').hexdigest()
        result[mode][kind]={'expected':expected[mode][kind],'actual':actual,'identical':actual==expected[mode][kind]}
(root/'exact-replay-result.json').write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps(result,indent=2))
assert all(a['identical'] for m in result.values() for a in m.values()),'native replay stream differs from prior verified strategy'

