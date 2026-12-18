"""Extract original historical targeted script generators, including the
actual short-campaign replacement body. Input code only; no timer simulation."""
import argparse,ast,hashlib
from pathlib import Path
def pinned(path,sha):
    b=Path(path).read_bytes()
    assert hashlib.sha1(b"blob "+str(len(b)).encode()+b"\0"+b).hexdigest()==sha
    return b.decode()
def generate(original,short):
    a=original.index("private fun targeted(");b=original.index("fun main(",a)
    target=original[a:b]
    start=target.index('    add("baseline",emptyList())')
    end=target.index("    return cases",start)
    body=[n.value for n in ast.walk(ast.parse(short)) if isinstance(n,ast.Constant) and isinstance(n.value,str) and 'add("opening-pause"' in n.value and 'add("baseline"' in n.value]
    assert len(body)==1
    short_target=target[:start]+body[0]+target[end:]
    long=target.replace("private fun targeted(","internal fun targetedLong(")
    small=short_target.replace("private fun targeted(","internal fun targetedShort(")
    constants=original[original.index("private const val MASTER"):original.index("private fun obj")]
    return "package atelier.research.paired34\nimport com.ateliertime.domain.*\n"+constants+"private fun regular(p:List<SchedulePhase>)=p.filter{it.kind==PhaseKind.POSE&&it.poseSource==PoseSource.REGULAR}\n"+long+small
if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("original");p.add_argument("short");p.add_argument("out");a=p.parse_args()
    o=pinned(a.original,"5ac66fab19b92edfb8d66a1b95861aeb980d9693");s=pinned(a.short,"6ec1df216cf1189e40ef5be9641822bd3930843f")
    Path(a.out).write_text(generate(o,s))
