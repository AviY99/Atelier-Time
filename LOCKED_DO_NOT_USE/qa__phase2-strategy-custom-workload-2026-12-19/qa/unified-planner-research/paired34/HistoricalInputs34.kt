package atelier.research.paired34
import java.util.Random
import java.io.File
import java.io.PrintWriter

// Generated exact historical random input opportunities, not engine results.
private const val LONG_END = 10_800_000L
private const val SHORT_END = 5_400_000L
private const val MASTER = 202612150168L
private val pauses = longArrayOf(5,15,30,60,120,300,600,1200,1800,2400)
private fun obj(vararg values: Pair<String,Any?>): Map<String,Any?> = linkedMapOf(*values)
private fun json(x: Any?): String = when (x) {
    null -> "null"
    is Boolean, is Number -> x.toString()
    is Map<*,*> -> x.entries.joinToString(",", "{", "}") { json(it.key.toString()) + ":" + json(it.value) }
    is Iterable<*> -> x.joinToString(",", "[", "]") { json(it) }
    else -> "\"" + x.toString().replace("\\","\\\\").replace("\"","\\\"")
        .replace("\n","\\n").replace("\r","\\r").replace("\t","\\t") + "\""
}
private fun PrintWriter.record(x: Any?) = println(json(x))
private data class Opportunity(val at: Long,val action:String,val pause:Long=0,
    val follow:String="RESUME",val ack:Boolean=true,val selector:Int=0,
    val requiresPaused:Boolean=false,val origin:String="script") {
    fun data()=obj("at_ms" to at,"action" to action,"pause_ms" to pause,"follow" to follow,
        "approve_warning" to ack,"selector" to selector,"requires_paused" to requiresPaused,"origin" to origin)
}
private data class Script(val example:String,val id:String,val profile:String,val seed:Long,
    val firstPolicy:String,val opportunities:List<Opportunity>,val specials:Int=1,val manual:Boolean=false)
private fun randomScriptLong(ex:String,i:Int): Script {
    val seed=MASTER + (if(ex=="A") 0L else 100000L) + i*1000003L
    val r=Random(seed)
    val profile=when {i<600 -> "natural";i<900 -> "mixed";else -> "intensive"}
    val count=when(profile) {"natural" -> r.nextInt(4);"mixed" -> 4+r.nextInt(5);else -> 9+r.nextInt(8)}
    val policy=i%8
    val first=when(policy) {0->(5+r.nextInt(1795))*1000L;1->1800000L;2->3600000L
        3->5400000L;4->7200000L;5->(3600+r.nextInt(3600))*1000L
        6->(7200+r.nextInt(3000))*1000L;else->(5+r.nextInt(10190))*1000L}
    val firstLabel=listOf("early","30m","60m","90m","120m","middle","late","unrestricted")[policy]
    val times=if(count==0) emptyList() else (listOf(first)+(1 until count).map {
        first + 1 + (r.nextDouble()*(LONG_END-1000-first-1)).toLong()
    }).sorted()
    val ops=times.map { t ->
        val x=r.nextInt(100)
        val action=when {x<42->"NEXT";x<60->"RESTART";x<75->"REPEAT";else->"PAUSE"}
        val available=pauses.filter { t+it*1000 < LONG_END }
        val pause=if(available.isEmpty()) 0L else available[r.nextInt(available.size)]*1000
        val y=r.nextInt(100)
        val follow=when {y<70->"RESUME";y<85->"NEXT";y<93->"RESTART";else->"REPEAT"}
        Opportunity(t,if(action=="PAUSE" && pause==0L) "NEXT" else action,pause,follow,
            r.nextInt(100)<80,r.nextInt(2))
    }
    return Script(ex,ex+"-"+i.toString().padStart(4,'0'),profile,seed,firstLabel,ops)
}
private fun randomScriptShort(ex:String,i:Int): Script {
    val seed=MASTER + 200000L + i*1000003L
    val r=Random(seed)
    val profile=when {i<600 -> "natural";i<900 -> "mixed";else -> "intensive"}
    val count=when(profile) {"natural" -> r.nextInt(4);"mixed" -> 4+r.nextInt(5);else -> 9+r.nextInt(8)}
    val policy=i%8
    val first=when(policy) {0->(5+r.nextInt(595))*1000L;1->900000L;2->1800000L
        3->2700000L;4->3600000L;5->(1800+r.nextInt(1800))*1000L
        6->(3600+r.nextInt(1500))*1000L;else->(5+r.nextInt(5090))*1000L}
    val firstLabel=listOf("early","15m","30m","45m","60m","middle","late","unrestricted")[policy]
    val times=if(count==0) emptyList() else (listOf(first)+(1 until count).map {
        first + 1 + (r.nextDouble()*(SHORT_END-1000-first-1)).toLong()
    }).sorted()
    val ops=times.map { t ->
        val x=r.nextInt(100)
        val action=when {x<42->"NEXT";x<60->"RESTART";x<75->"REPEAT";else->"PAUSE"}
        val available=pauses.filter { t+it*1000 < SHORT_END }
        val pause=if(available.isEmpty()) 0L else available[r.nextInt(available.size)]*1000
        val y=r.nextInt(100)
        val follow=when {y<70->"RESUME";y<85->"NEXT";y<93->"RESTART";else->"REPEAT"}
        Opportunity(t,if(action=="PAUSE" && pause==0L) "NEXT" else action,pause,follow,
            r.nextInt(100)<80,r.nextInt(2))
    }
    return Script(ex,ex+"-"+i.toString().padStart(4,'0'),profile,seed,firstLabel,ops)
}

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
