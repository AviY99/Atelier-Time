package atelier.research.nativebridge

import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativePreviewTransaction as T
import com.ateliertime.domain.*
import java.math.BigInteger as Big

/**
 * Exact structural evidence, NOT a new score or ordering.
 * Only future planned regular work and ordinary rests from the chosen target
 * onward are described; actual work/history and 25/5 remain in the owner data.
 * Special/preparation/summary and opening groups are not ordinary rests.
 */
object NativeStructuralRatio33 {
    data class Evidence(
        val nominalSeconds:Int,val ordinarySeconds:Int,
        val inputRestPerNominal:X.Ratio,
        val regularSeconds:List<Int>,val regularPerNominal:List<X.Ratio>,
        val shortenedEndingSeconds:List<Int>,
        val endingPerNominal:List<X.Ratio>,val endingPerOrdinary:List<X.Ratio>?,
        val nominalCount:Int,val regularWorkSeconds:Long,
        val ordinaryRestSeconds:Long,val ordinaryCount:Int,
        val plannedOrdinaryRestPerRegularWork:X.Ratio?
    )
    data class Difference(val ordinaryRestDeltaSeconds:Long,val regularWorkDeltaSeconds:Long,
        val nominalCountDelta:Int,val addedOrdinaryCount:Int,
        val addedOrdinaryPerNominal:X.Ratio,val regularWorkDeltaPerNominal:X.Ratio)
    private fun f(n:Long,d:Long)=X.Ratio.of(Big.valueOf(n),Big.valueOf(d))
    internal fun describe(nominal:Int,ordinary:Int,regular:List<Int>,ordinaryRests:List<Int>):Evidence {
        require(nominal>0&&ordinary>=0&&regular.all{it>0}&&ordinaryRests.all{it>0})
        val ending=regular.takeLastWhile{it<nominal}
        val work=regular.sumOf{it.toLong()}
        val rest=ordinaryRests.sumOf{it.toLong()}
        return Evidence(nominal,ordinary,f(ordinary.toLong(),nominal.toLong()),regular.toList(),
            regular.map{f(it.toLong(),nominal.toLong())},ending,
            ending.map{f(it.toLong(),nominal.toLong())},
            if(ordinary==0)null else ending.map{f(it.toLong(),ordinary.toLong())},
            regular.count{it==nominal},work,rest,ordinaryRests.size,
            if(work==0L)null else f(rest,work))
    }
    fun plan(rules:SessionRules,phases:List<SchedulePhase>):Evidence {
        val regular=phases.filter{it.kind==PhaseKind.POSE&&it.poseSource==PoseSource.REGULAR}
        val ordinary=phases.filter{it.kind==PhaseKind.SHORT_BREAK&&it.openingGroupId==null}
        return describe(rules.poseSeconds,rules.shortBreakSeconds,regular.map{it.durationSeconds},ordinary.map{it.durationSeconds})
    }
    fun runtime(choice:T.Choice):Evidence{
        val target=choice.point.phases.indexOfFirst{it.id==choice.request.targetId}
        require(target>=0)
        // The selected replay target is future planned work/rest in full.
        // A current partially completed Resume target is represented as a whole
        // planned session here, NOT as remaining actual work; that separately
        // belongs to point.futureWorkMs and observed history.
        return plan(choice.frame.capture.rules,choice.point.phases.drop(target))
    }
    internal fun difference(a:Evidence,b:Evidence):Difference {
        require(a.nominalSeconds==b.nominalSeconds&&a.ordinarySeconds==b.ordinarySeconds)
        val deltaRest=b.ordinaryRestSeconds-a.ordinaryRestSeconds
        val deltaWork=b.regularWorkSeconds-a.regularWorkSeconds
        return Difference(deltaRest,deltaWork,b.nominalCount-a.nominalCount,b.ordinaryCount-a.ordinaryCount,
            f(deltaRest,a.nominalSeconds.toLong()),f(deltaWork,a.nominalSeconds.toLong()))
    }
    fun runtimeDifference(a:T.Choice,b:T.Choice):Difference{
        require(a.frame===b.frame&&a.request==b.request)
        return difference(runtime(a),runtime(b))
    }
}
