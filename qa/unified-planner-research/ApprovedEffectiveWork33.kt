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
    // Isolated comparison branch only. The default is bit-for-bit the
    // owner-approved quartic. The explicit JVM flag changes only U(d).
    private val experimentModel=System.getProperty("atelier.research.utility","quartic").also{
        require(it=="quartic"||it=="linear-symmetric")
    }
    // Research-only experiment: selection preference, NOT a changed utility or legal domain.
    private val planningPreference=System.getProperty("atelier.research.planning","optimized").also{
        require(it=="optimized"||it=="preserve-prefix")
        require(it=="optimized"||experimentModel=="quartic")
    }
    fun utility(nominal:Int,seconds:List<Int>):X.Ratio {
        if(experimentModel=="quartic")return NativeSymmetricWorkEvidence33.score(nominal,seconds).smooth
        require(nominal>0&&seconds.all{it>=0})
        val p=java.math.BigInteger.valueOf(nominal.toLong())
        val sum=seconds.fold(java.math.BigInteger.ZERO){a,d->
            a+(p-(java.math.BigInteger.valueOf(d.toLong())-p).abs()).max(java.math.BigInteger.ZERO)
        }
        return X.Ratio.of(sum,p)
    }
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
    fun best(rules:SessionRules,candidates:List<N.Candidate>):List<N.Candidate>{
        if(candidates.isEmpty())return emptyList()
        val a=candidates.first()
        require(candidates.all{it.vector.input==a.vector.input&&it.vector.exposure==a.vector.exposure&&
            !it.vector.exposure.modeDeviation&&it.choice?.required==a.choice?.required&&
            it.choice?.historyReviewRequired==a.choice?.historyReviewRequired})
        val mode=candidates.minOf{it.vector.score.single}
        val eligible=candidates.filter{it.vector.score.single==mode}.distinctBy{it.phases}
        val values=eligible.associateWith{utility(rules,it)}
        val best=values.values.maxOrNull()!!
        val optimized=eligible.filter{values[it]==best}
        if(planningPreference=="optimized")return optimized
        // Only reconsider candidates within the exact topology/work/rest structure
        // of one of the optimized winners. No added rest to acquire a nominal
        // session, no changes to legal/consent scope or selected ending quality.
        return PreservePrefixExperiment.select(eligible,optimized,
            {c->layoutKey(rules,c)},{c->prefix(rules,c)},{c->values.getValue(c)})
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
        return keys.flatMap{k->
            val group=all.filter{layout(it)==k}
            require(group.isNotEmpty())
            val maxPrefix=group.maxOf(prefix)
            val pref=group.filter{prefix(it)==maxPrefix}
            val best=pref.maxOf(utility)
            pref.filter{utility(it)==best}
        }
    }
}
