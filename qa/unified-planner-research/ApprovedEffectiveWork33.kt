package atelier.research.nativebridge

import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.NativeStructuralRatio33 as R
import com.ateliertime.domain.*

/** Owner-approved 2026-12-18: symmetric utility of actual nominal-relative
 * duration, 50% duration => 31.25% usefulness. The approved quartic, not the
 * historical rejected break/nominal-count ranking or square sensitivity
 * comparator. No duration cap, warning approval, or mode change.
 */
object ApprovedEffectiveWork33 {
    private val planningPreference=System.getProperty("atelier.research.planning","optimized").also{
        require(it=="optimized"||it=="preserve-prefix")
    }
    internal val preservePrefixResearch get()=planningPreference=="preserve-prefix"

    fun utility(nominal:Int,seconds:List<Int>):X.Ratio =
        NativeSymmetricWorkEvidence33.score(nominal,seconds).smooth
    fun evidence(rules:SessionRules,c:N.Candidate):R.Evidence =
        c.choice?.let(R::runtime)?:R.plan(rules,c.phases)
    fun utility(rules:SessionRules,c:N.Candidate):X.Ratio {
        val e=evidence(rules,c)
        return utility(e.nominalSeconds,e.regularSeconds)
    }
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun suffix(c:N.Candidate):List<SchedulePhase>{
        val id=c.choice?.request?.targetId?:return c.phases
        val i=c.phases.indexOfFirst{it.id==id};require(i>=0)
        return c.phases.drop(i)
    }
    private fun startedRegular(c:N.Candidate,phases:List<SchedulePhase>):Boolean {
        val choice=c.choice?:return false;val first=phases.firstOrNull()?:return false
        return regular(first)&&choice.request.action==NativeBoundaryAdapter.Action.RESUME&&
            choice.boundary.targetCursorMs>first.startSeconds*1000L
    }
    // Preserve ordered phase kinds, sources, opening groups and break ordinals / Special IDs,
    // every nonregular duration, total planned regular work, and the entered Resume duration.
    // Generated regular identities are not a product constraint; the existing downstream
    // topology/placement proof and exact same-request authorization remain authoritative.
    private fun layoutKey(rules:SessionRules,c:N.Candidate):List<Any?> {
        val phases=suffix(c);val partial=startedRegular(c,phases)
        return listOf(evidence(rules,c).regularWorkSeconds,phases.mapIndexed{i,p->
            listOf(p.kind,p.poseSource,p.openingGroupId,p.breakOrdinal,
                if(p.kind==PhaseKind.SPECIAL_BREAK)p.id else null,
                if(!regular(p)||i==0&&partial)p.durationSeconds else null)
        })
    }
    private fun prefix(rules:SessionRules,c:N.Candidate):Int {
        val phases=suffix(c);val e=evidence(rules,c)
        val future=if(startedRegular(c,phases))e.regularSeconds.drop(1)else e.regularSeconds
        return PreservePrefixExperiment.nominalPrefix(e.nominalSeconds,future)
    }
    /** Must consume a complete exact-profile cohort with identical request
     * and exposure/receipt. Honor actual selected-ending quality first.
     * Return all equal utility witnesses; existing nominal/topology and
     * placement proofs resolve ties, not a synthetic arbitrary tiebreak. */
    fun best(rules:SessionRules,candidates:List<N.Candidate>,preserve:Boolean=preservePrefixResearch):List<N.Candidate>{
        if(candidates.isEmpty())return emptyList()
        val a=candidates.first()
        require(candidates.all{it.vector.input==a.vector.input&&it.vector.exposure==a.vector.exposure&&
            !it.vector.exposure.modeDeviation&&it.choice?.required==a.choice?.required&&
            it.choice?.historyReviewRequired==a.choice?.historyReviewRequired})
        val mode=candidates.minOf{it.vector.score.single}
        val eligible=candidates.filter{it.vector.score.single==mode}.distinctBy{it.phases}
        if(java.lang.Boolean.getBoolean("atelier.research.utilityProfileMemo")){
            // Exact utility depends only on nominal and the planned
            // regular durations from the selected target, not identities
            // or Special slots. Preserve all equal-utility candidates.
            val cache=mutableMapOf<Pair<Int,List<Int>>,X.Ratio>()
            val scored=eligible.map{c->
                val e=evidence(rules,c);c to cache.getOrPut(e.nominalSeconds to e.regularSeconds){utility(e.nominalSeconds,e.regularSeconds)}
            }
            val best=scored.maxOf{it.second}
            val result=scored.filter{it.second==best}.map{it.first}
            if(java.lang.Boolean.getBoolean("atelier.research.structuralQuotientVerify")){
                val old=eligible.associateWith{utility(rules,it)}
                val oldBest=old.values.maxOrNull()!!
                check(result==eligible.filter{old[it]==oldBest}){"utility memo changed ordered cohort"}
            }
            if(!preserve)return result
            val values=scored.toMap()
            return PreservePrefixExperiment.select(eligible,result,{layoutKey(rules,it)},{prefix(rules,it)},{c->values.getValue(c)})
        }
        val values=eligible.associateWith{utility(rules,it)}
        val best=values.values.maxOrNull()!!
        val optimized=eligible.filter{values[it]==best}
        if(!preserve)return optimized
        return PreservePrefixExperiment.select(eligible,optimized,{layoutKey(rules,it)},{prefix(rules,it)},{c->values.getValue(c)})
    }
}

/** Isolated preference experiment. All input candidates have already passed
 * the complete request/ending/exposure gate. Retain every optimized layout
 * witness, maximize earlier contiguous nominal durations WITHIN that layout,
 * then use the existing quartic utility for ties. No new scalar weights. */
object PreservePrefixExperiment {
    fun nominalPrefix(p:Int,ds:List<Int>):Int {
        require(p>0&&ds.all{it>=0})
        return ds.takeWhile{it==p}.size
    }
    fun <T,K,S:Comparable<S>> select(all:List<T>,optimized:List<T>,
        layout:(T)->K,prefix:(T)->Int,utility:(T)->S):List<T>{
        if(optimized.isEmpty())return emptyList()
        val keys=optimized.map(layout).distinct()
        // Exact grouped quotient of repeated filtering. groupBy preserves
        // each original cohort's encounter order; the outer optimized keys
        // retain their original order. No rank, tie or legal rule changes.
        val groups=all.groupBy(layout)
        return keys.flatMap{k->
            val group=groups[k].orEmpty()
            require(group.isNotEmpty())
            val maxPrefix=group.maxOf(prefix)
            val pref=group.filter{prefix(it)==maxPrefix}
            val best=pref.maxOf(utility)
            pref.filter{utility(it)==best}
        }
    }
}

