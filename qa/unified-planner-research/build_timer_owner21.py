from pathlib import Path
import sys
src=Path(sys.argv[1]); dst=Path(sys.argv[2]); dst.mkdir(parents=True,exist_ok=True)
member=Path(__file__).with_name('NativeTimerOwnerMembers21.kt.txt').read_text()
for p in src.glob('*.kt'):
    s=p.read_text()
    if p.name=='MonotonicSessionTimer.kt':
        assert s.rstrip().endswith('}')
        s=s.rstrip()[:-1]+'\n'+member+'}\n'
    (dst/p.name).write_text(s)
