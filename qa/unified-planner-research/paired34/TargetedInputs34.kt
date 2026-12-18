package atelier.research.paired34
import com.ateliertime.domain.*
private const val MASTER = 202612150168L
private val pauses = longArrayOf(5,15,30,60,120,300,600,1200,1800,2400)
private fun regular(p:List<SchedulePhase>)=p.filter{it.kind==PhaseKind.POSE&&it.poseSource==PoseSource.REGULAR}
internal fun targetedLong(ex:String,s:ApprovedSession):List<Script> {
    val cases=mutableListOf<Script>()
    fun add(id:String,ops:List<Opportunity>,specials:Int=1,manual:Boolean=false) {
        cases+=Script(ex,ex+"-target-"+id,"targeted",MASTER,"targeted",ops,specials,manual)
    }
    add("baseline",emptyList())
    for(t in listOf(30,60,90,120)) add("delayed-"+t,listOf(Opportunity(t*60000L,"NEXT")))
    val special=s.phases.first{it.kind==PhaseKind.SPECIAL_BREAK}
    for(t in listOf(special.startSeconds*1000L-1,special.startSeconds*1000L+1000,special.endSeconds*1000L+1000))
        add("special-"+t,listOf(Opportunity(t,"NEXT"),Opportunity(t+2000,"RESTART")))
    for(d in pauses) add("pause-"+d,listOf(Opportunity(1800000,"PAUSE",d*1000)))
    for(a in listOf("NEXT","RESTART","REPEAT")) add("paused-"+a,listOf(Opportunity(1810000,"PAUSE",120000,a)))
    for(p in regular(s.phases).takeLast(2)+s.phases.last()) {
        add("late-"+p.id,listOf(Opportunity(p.startSeconds*1000L+1000,"NEXT"),
            Opportunity(p.startSeconds*1000L+3000,"PAUSE",120000)))
    }
    add("overshoot",listOf(Opportunity(10500000,"PAUSE",2400000)))
    add("late-resume-reject",listOf(Opportunity(10400000,"PAUSE",390000)))
    for(ack in listOf(false,true)) add("credit-1492-"+ack,listOf(Opportunity(7788,"NEXT",ack=ack)))
    // Only the first timestamp and approximate total span are documented.
    // Explicitly NOT a byte-exact replay of the unavailable private eight-Next log.
    add("eight-next-approx",(0..7).map{Opportunity(5544L+5500L*it,"NEXT")})
    if(ex=="A") {
        val prep=s.phases.first{it.kind==PhaseKind.PREPARATION}
        add("prep-next",listOf(Opportunity(prep.startSeconds*1000L+1000,"NEXT")))
        for(i in 0..1) add("prep-repeat-"+i,listOf(Opportunity(prep.endSeconds*1000L+1000,"REPEAT",selector=i)))
    }
    for(n in listOf(0,2,3)) add("special-count-"+n,listOf(Opportunity(7788,"NEXT"),
        Opportunity(3600000,"RESTART"),Opportunity(5400000,"NEXT")),n)
    add("manual",listOf(Opportunity(7788,"NEXT"),Opportunity(3600000,"NEXT")),1,true)
    return cases
}
internal fun targetedShort(ex:String,s:ApprovedSession):List<Script> {
    val cases=mutableListOf<Script>()
    fun add(id:String,ops:List<Opportunity>,specials:Int=1,manual:Boolean=false) {
        cases+=Script(ex,ex+"-target-"+id,"targeted",MASTER,"targeted",ops,specials,manual)
    }
    add("baseline",emptyList())
    for(t in listOf(1,3,5,10,15,30,45,60,75)) add("delayed-"+t,listOf(Opportunity(t*60000L,"NEXT")))
    val special=s.phases.first{it.kind==PhaseKind.SPECIAL_BREAK}
    for(t in listOf(special.startSeconds*1000L-1,special.startSeconds*1000L+1000,special.endSeconds*1000L+1000))
        add("special-"+t,listOf(Opportunity(t,"NEXT"),Opportunity(t+2000,"RESTART")))
    for(d in pauses) add("pause-"+d,listOf(Opportunity(600000,"PAUSE",d*1000)))
    for(a in listOf("NEXT","RESTART","REPEAT")) add("paused-"+a,listOf(Opportunity(610000,"PAUSE",120000,a)))
    for(p in regular(s.phases).takeLast(2)+s.phases.last()) {
        add("late-"+p.id,listOf(Opportunity(p.startSeconds*1000L+1000,"NEXT"),
            Opportunity(p.startSeconds*1000L+3000,"PAUSE",120000)))
    }
    add("overshoot",listOf(Opportunity(5100000,"PAUSE",2400000)))
    add("late-resume-reject",listOf(Opportunity(5000000,"PAUSE",390000)))
    add("rapid-eight-next",(0..7).map{Opportunity(5544L+5500L*it,"NEXT")})
    val firstRegular=regular(s.phases).first()
    for(t in listOf(1000L,120000L,420000L,839000L)) {
        for(action in listOf("NEXT","RESTART","REPEAT")) {
            for(ack in listOf(false,true)) add("first-regular-"+action+"-"+t+"-"+ack,
                listOf(Opportunity(firstRegular.startSeconds*1000L+t,action,ack=ack)))
        }
    }
    if(ex=="D") {
        for(p in s.phases.filter{it.kind==PhaseKind.PREPARATION ||
            it.kind==PhaseKind.POSE && it.poseSource==PoseSource.OPENING}) {
            for(action in listOf("NEXT","RESTART","REPEAT"))
                add("opening-"+p.id+"-"+action,listOf(Opportunity(p.startSeconds*1000L+1000,action)))
        }
        add("opening-pause",listOf(Opportunity(30000,"PAUSE",120000,"RESUME"),
            Opportunity(160000,"NEXT"),Opportunity(210000,"REPEAT")))
    }
    add("manual",listOf(Opportunity(7788,"NEXT"),Opportunity(1800000,"NEXT")),1,true)
    return cases
}
