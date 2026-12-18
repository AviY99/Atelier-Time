"""Generate replay input declarations from pinned historical harness sources.
No timer run, product selection rule, or simulation evidence is generated.
Run output Kotlin against each actual native variant in separate JVMs.
"""
from pathlib import Path
import argparse, hashlib, ast

def git_blob(raw):
    return hashlib.sha1(b"blob "+str(len(raw)).encode()+b"\0"+raw).hexdigest()

def read_pinned(path,sha):
    raw=Path(path).read_bytes()
    if git_blob(raw)!=sha:
        raise ValueError(f"Historical source hash mismatch: {path}")
    return raw.decode()

def part(s,start,end):
    i=s.index(start)
    return s[i:s.index(end,i)]

def replace_one(s,old,new):
    if s.count(old)!=1:
        raise ValueError(f"Historical anchor mismatch: {old}")
    return s.replace(old,new,1)

def generate(original,short):
    # Extract actual literal replay-input substitutions from the pinned
    # historical short campaign script; do not invent a replacement generator.
    short_edits=[]
    for node in ast.parse(short).body:
        if isinstance(node,ast.Expr) and isinstance(node.value,ast.Call):
            call=node.value
            if isinstance(call.func,ast.Name) and call.func.id=="replace" and len(call.args)==2:
                if all(isinstance(x,ast.Constant) and isinstance(x.value,str) for x in call.args):
                    short_edits.append(tuple(x.value for x in call.args))
    constants=part(original,"private const val END","private fun obj").replace(
        "private const val END = 10_800_000L","private const val LONG_END = 10_800_000L\nprivate const val SHORT_END = 5_400_000L")
    helpers=part(original,"private fun obj","private fun phase")
    declarations=part(original,"private data class Opportunity","private fun randomScript")
    source=part(original,"private fun randomScript","private data class Special")
    long=source.replace("randomScript(","randomScriptLong(").replace("END","LONG_END")
    small=source
    used=[]
    for old,new in short_edits:
        if old in small:
            small=replace_one(small,old,new)
            used.append(old)
    assert len(used)==3 and any("val seed=" in x for x in used) and any("val first=" in x for x in used)
    small=small.replace("randomScript(","randomScriptShort(").replace("END","SHORT_END")
    # Include original declarations/serialization verbatim rather than
    # translating java.util.Random into a different generator.
    return ('''package atelier.research.paired34
import java.util.Random
import java.io.File
import java.io.PrintWriter

// Generated exact historical random input opportunities, not engine results.
'''+constants+helpers+declarations+long+small+'''
fun main(args:Array<String>){
    require(args.size==1)
    PrintWriter(File(args[0])).use{out->
        var count=0
        for(ex in listOf("A","B","C","D"))for(i in 0 until 1000){
            val s=if(ex=="A"||ex=="B")randomScriptLong(ex,i)else randomScriptShort(ex,i)
            out.record(obj("example" to s.example,"id" to s.id,"profile" to s.profile,"seed" to s.seed,
                "first_policy" to s.firstPolicy,"specials" to s.specials,"manual" to s.manual,
                "opportunities" to s.opportunities.map{it.data()}))
            count++
        }
        check(count==4000&&!out.checkError())
    }
    println("Historical input manifest generated: 4000 scripts; no timer run")
}
''')

if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("original");p.add_argument("short");p.add_argument("out")
    a=p.parse_args()
    original=read_pinned(a.original,"5ac66fab19b92edfb8d66a1b95861aeb980d9693")
    short=read_pinned(a.short,"6ec1df216cf1189e40ef5be9641822bd3930843f")
    Path(a.out).write_text(generate(original,short))
