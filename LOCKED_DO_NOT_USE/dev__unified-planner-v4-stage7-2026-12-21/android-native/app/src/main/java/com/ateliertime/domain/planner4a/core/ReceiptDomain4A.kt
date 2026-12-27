package atelier.research.math4a

import atelier.research.math4a.MathematicalModel4A as M
import java.math.BigInteger as Z

/**
 * §6, exact F(c). The captured legal boundary supplies the identity
 * namespace and protected phases; no old planner is read or called here.
 * This mathematical input does not create a user approval or action.
 */
internal object ReceiptDomain4A {
    data class Phase(val id:String,val kind:M.PhaseKind,val seconds:Long,
        val regular:Boolean=false,val genuine:Boolean=false,val utilityIncluded:Boolean=regular){
        init{require(seconds>=0&&id.isNotEmpty());require(!regular||kind==M.PhaseKind.POSE)}
    }
    enum class RiskState { NEW_OR_INCREASED, RETAINED_UNVERIFIED, RETAINED_APPROVED }
    enum class RelationState { NEW, CHANGED, UNCHANGED_UNVERIFIED, UNCHANGED_APPROVED }
    data class Risk(val id:String,val before:Long,val after:Long,val state:RiskState)
    data class Key(val type:Char,val shortId:String,val laterId:String)
    data class Relation(val key:Key,val shortSeconds:Long,val laterSeconds:Long,val nominal:Long)
    data class RelationChange(val relation:Relation,val state:RelationState)
    data class Actual(val history:List<M.Fragment>,val replayTarget:String,val replayExcess:Long,
        val reentryId:String?=null,val reentryExcess:Long?=null,val historyReview:Boolean=false){
        init{require(replayExcess>=0&&(reentryId==null)==(reentryExcess==null)&&(reentryExcess?:0L)>=0)}
    }
    data class Receipt(val risks:Set<Risk>,val relations:Set<RelationChange>,val actual:Actual?=null,
        val exactEnding:Boolean=true)
    data class Boundary(val budget:M.Budget,val ending:M.EndingRule,
        val head:List<Phase>,val foot:List<Phase>,val before:List<Phase>,
        val workIds:List<String>,val ordinaryIdsByRank:List<String>,val countRange:IntRange,
        val fixedLengths:Map<String,Long> = emptyMap(),
        val fixedOrdinaryIdentities:Map<Int,String> = emptyMap(),
        val approvedRisk:Map<String,Long>,val approvedRelations:Set<Relation>,val receipt:Receipt,
        // Exact F_legal constraints not described by the standard alternating
        // shape are supplied as mathematical interval/implication conditions.
        val legal:(ClosedExtraction4A)->Unit={},
        // Optional native end roles and physical-slot rest IDs. Policy
        // remains with the native caller; the default V4 shape is unchanged.
        val workEndIds:List<String> = emptyList(),
        val ordinaryIdsBySlot:List<String>? = null
    ){
        fun workRoles(maxCount:Int)=IdentityCoordinates4A.roles(workIds,workEndIds,maxCount)
        fun workId(n:Int,h:Int)=IdentityCoordinates4A.workId(workIds,workEndIds,n,h)
    }
    sealed class Domain {
        data class Alternating(val input:Boundary,val model:ClosedExtraction4A):Domain()
        data class Fixed(val phases:List<Phase>,val score:Z,val denominator:Z):Domain()
        data class Empty(val reason:String):Domain()
        data class OutsideExactExtraction(val reason:String):Domain()
    }
    private fun resets(p:Phase)=p.kind in listOf(M.PhaseKind.ORDINARY_REST,M.PhaseKind.SPECIAL)&&p.seconds>=300
    private fun exposure(p:List<Phase>):Map<String,Long>{
        var w=0L;val result=linkedMapOf<String,Long>()
        for(x in p)if(x.kind==M.PhaseKind.POSE){w=Math.addExact(w,x.seconds);result[x.id]=maxOf(0L,w-1500)}
        else if(resets(x))w=0
        return result
    }
    private fun relations(p:List<Phase>,P:Long):Map<Key,Relation>{
        val result=linkedMapOf<Key,Relation>();val shorts=mutableListOf<Phase>()
        for(x in p){
            val type=when{ x.kind==M.PhaseKind.SPECIAL&&x.genuine->'A';x.regular&&x.seconds>=P->'B';else->null}
            if(type!=null)for(s in shorts){val k=Key(type,s.id,x.id);result[k]=Relation(k,s.seconds,x.seconds,P)}
            if(x.regular&&x.seconds<P)shorts+=x
        }
        return result
    }
    /** The immutable approved initial revision's exact receipt baseline. */
    fun approvedBaseline(before:List<Phase>,nominal:Long)=
        exposure(before) to relations(before,nominal).values.toSet()
    private fun riskState(x:Long,old:Long,approved:Long)=when{
        x>old->RiskState.NEW_OR_INCREASED
        x<=approved->RiskState.RETAINED_APPROVED
        else->RiskState.RETAINED_UNVERIFIED
    }
    private fun relationState(r:Relation,old:Map<Key,Relation>,approved:Set<Relation>)=when{
        r.key !in old->RelationState.NEW
        r!=old[r.key]->RelationState.CHANGED
        r in approved->RelationState.UNCHANGED_APPROVED
        else->RelationState.UNCHANGED_UNVERIFIED
    }
    private fun actualMatches(r:Actual?,after:List<Phase>):Boolean{
        if(r==null)return true
        val replay=after.singleOrNull{it.id==r.replayTarget}?:return false
        fun fragment(p:Phase)=M.Fragment(p.kind,p.seconds)
        if(M.replay(r.history,fragment(replay))!=M.z(r.replayExcess))return false
        if(r.reentryId!=null){
            val future=after.dropWhile{it.id!=r.replayTarget}
            val idx=future.indexOfFirst{it.id==r.reentryId&&it.regular}
            if(idx<0||M.reentry(r.history,future.take(idx+1).map(::fragment))!=M.z(requireNotNull(r.reentryExcess)))return false
        }
        return true
    }
    /** Expose the original classification for the app's consent display
     * and committed scope. The exact-domain matcher consumes this same
     * report; there is no second calculation of planned exposure. */
    data class Report(val risks:Set<Risk>,val relations:Set<RelationChange>,val removed:Set<Key>){
        fun pending(actual:Actual?=null,exactEnding:Boolean=true)=Receipt(
            risks.filter{it.state!=RiskState.RETAINED_APPROVED}.toSet(),
            relations.filter{it.state!=RelationState.UNCHANGED_APPROVED}.toSet(),actual,exactEnding)
    }
    fun report(before:List<Phase>,after:List<Phase>,nominal:Long,
        approvedRisk:Map<String,Long>,approvedRelations:Set<Relation>):Report{
        val old=exposure(before);val now=exposure(after)
        val oldRelations=relations(before,nominal);val nextRelations=relations(after,nominal)
        val rr=now.filterValues{it>0}.map{(id,v)->Risk(id,old[id]?:0,v,riskState(v,old[id]?:0,approvedRisk[id]?:0))}.toSet()
        val rc=nextRelations.values.map{RelationChange(it,relationState(it,oldRelations,approvedRelations))}.toSet()
        return Report(rr,rc,oldRelations.keys-nextRelations.keys)
    }
    fun matches(q:Boundary,after:List<Phase>):Boolean{
        val P=q.budget.nominal
        val old=exposure(q.before);val now=exposure(after);val oldRelations=relations(q.before,P)
        val rr=now.filterValues{it>0}.map{(id,v)->Risk(id,old[id]?:0,v,riskState(v,old[id]?:0,q.approvedRisk[id]?:0))}
            .filter{it.state!=RiskState.RETAINED_APPROVED}.toSet()
        val rc=relations(after,P).values.map{RelationChange(it,relationState(it,oldRelations,q.approvedRelations))}
            .filter{it.state!=RelationState.UNCHANGED_APPROVED}.toSet()
        return rr==q.receipt.risks&&rc==q.receipt.relations&&actualMatches(q.receipt.actual,after)
    }
    /** Capture already immutable phases separately, including zero flexible
     * count and special active-final/merge input measures. No theorem is
     * extended to a different legacy grid or a mode-deviation profile. */
    fun compile(q:Boundary,reference:Boolean=false):Domain{
        val b=q.budget
        require(q.head.sumOf{it.seconds}+q.foot.sumOf{it.seconds}==b.fixed)
        require(q.approvedRisk.values.all{it>=0})
        if(!q.receipt.exactEnding)return Domain.OutsideExactExtraction("Mode deviation is outside exact Optimize")
        val u0=(q.head+q.foot).filter{it.utilityIncluded}.fold(Z.ZERO){s,v->s+M.utilityNumerator(M.z(b.nominal),M.z(v.seconds))}
        if(b.T==Z.ZERO&&b.specials.isEmpty()&&0 in q.countRange){
            val fixed=q.head+q.foot
            require(fixed.map{it.id}.distinct().size==fixed.size)
            return if(matches(q,fixed))Domain.Fixed(fixed,u0,M.z(b.nominal).pow(4))else Domain.Empty("Receipt mismatch")
        }
        if(q.ending.grid!=1L)return Domain.OutsideExactExtraction("§8.4 does not extend to a different grid")
        require(q.workIds.size==b.N)
        val ordinaryMax=maxOf(0,b.N-1+b.lead-b.specials.size)
        require(if(q.ordinaryIdsBySlot==null)q.ordinaryIdsByRank.size>=ordinaryMax
            else q.ordinaryIdsBySlot.size>=maxOf(0,b.N-1+b.lead))
        val restIds=q.ordinaryIdsBySlot?:q.ordinaryIdsByRank
        val ids=q.workIds+q.workEndIds+restIds+b.specials.map{it.id}+(q.head+q.foot).map{it.id}
        require(ids.distinct().size==ids.size)
        require(q.fixedLengths.keys.all{it in q.workIds||it in q.workEndIds})
        val lower=maxOf(1,q.countRange.first)
        val upper=minOf(b.N,q.countRange.last)
        if(lower>upper)return Domain.Empty("No flexible count in the supplied range")
        val d=ClosedExtraction4A(b,q.ending,u0,reference,upper,lower.takeIf{it==upper});val a=d.a
        d.countRange(lower,upper)
        val old=exposure(q.before);val oldRelation=relations(q.before,b.nominal)
        val rr=q.receipt.risks.associateBy{it.id};val rc=q.receipt.relations.associateBy{it.relation.key}
        require(rr.size==q.receipt.risks.size&&rc.size==q.receipt.relations.size)
        val usedRisk=mutableSetOf<String>();val usedRelation=mutableSetOf<Key>()
        fun condition(v:Boolean)=d.requireCondition(d.constant(a.truth(v)))
        fun risk(id:String):ClosedExtraction4A.Exposure{
            val before=old[id]?:0;val approved=q.approvedRisk[id]?:0
            val wanted=rr[id]
            if(wanted==null)return ClosedExtraction4A.Exposure(before,approved)
            usedRisk+=id
            condition(wanted.before==before&&wanted.after>0&&wanted.state==riskState(wanted.after,before,approved)&&wanted.state!=RiskState.RETAINED_APPROVED)
            return ClosedExtraction4A.Exposure(before,approved,wanted.after)
        }
        fun relation(k:Key):Pair<Relation?,Boolean>{
            val r=rc[k]
            if(r!=null){
                usedRelation+=k
                condition(r.relation.nominal==b.nominal&&r.state==relationState(r.relation,oldRelation,q.approvedRelations)&&r.state!=RelationState.UNCHANGED_APPROVED)
                return r.relation to true
            }
            return oldRelation[k]?.takeIf{it in q.approvedRelations} to false
        }
        fun fixedRisk(id:String,v:Long){
            val r=risk(id)
            condition(if(r.required!=null)v==r.required else v<=r.amount)
        }
        fun fixedRelation(r:Relation){condition(relation(r.key).first==r)}
        exposure(q.head).forEach(::fixedRisk)
        relations(q.head+q.foot,b.nominal).values.forEach(::fixedRelation)
        var H=0L
        for(p in q.head)if(p.kind==M.PhaseKind.POSE)H=Math.addExact(H,p.seconds)else if(resets(p))H=0
        var added=0L;var fixedReset=false
        for(p in q.foot)if(p.kind==M.PhaseKind.POSE){
            added=Math.addExact(added,p.seconds)
            if(fixedReset)fixedRisk(p.id,maxOf(0L,added-1500))else d.law25AtEnd(H,added,risk(p.id))
        }else if(resets(p)){added=0;fixedReset=true}
        fun index(id:String)=q.workIds.indexOf(id)+1
        val roles=q.workRoles(d.N)
        val rolesById=roles.associateBy{it.id}
        for((id,v) in q.fixedLengths){
            if(q.workEndIds.isEmpty()){
                val h=index(id)
                if(h in 1..d.N)d.fixedDuration(h,v) else condition(false)
            }else{
                val role=rolesById[id]
                if(role==null)condition(false)
                else d.requireCondition(d.and(d.rolePresent(role),d.roleLengthEq(role,v)))
            }
        }
        for((j,id) in q.fixedOrdinaryIdentities){
            val slotIds=q.ordinaryIdsBySlot
            if(slotIds!=null){
                condition(j in d.firstSlot until d.N&&slotIds.getOrNull(j-d.firstSlot)==id)
                if(j in d.firstSlot until d.N){
                    d.requireCondition(d.active(j+1))
                    for(i in 1..d.m)d.forbidSlot(i,j)
                }
            }else{
                val i=j-d.firstSlot-q.ordinaryIdsByRank.indexOf(id)
                condition(j in d.firstSlot until d.N&&id in q.ordinaryIdsByRank&&i in 0..d.m)
                if(j in d.firstSlot until d.N&&i in 0..d.m){
                    d.requireCondition(d.active(j+1))
                    if(i>0)d.slotAtMost(i,j-1)
                    if(i<d.m)d.slotAtLeast(i+1,j+1)
                }
            }
        }
        if(q.workEndIds.isEmpty()){
            val flexibleRisk=List(d.N){i->risk(q.workIds[i])}
            d.workBudgetCap(flexibleRisk)
            for(h in 1..d.N){
                val r=flexibleRisk[h-1]
                if(r.required!=null)d.requireCondition(d.active(h))
                d.law25(h,H,r)
            }
            // Only submitted/unchanged-approved B records are indexed. All
            // missing pairs are excluded by the exact group-level relation.
            val workIndex=q.workIds.withIndex().associate{it.value to it.index+1}
            val B=linkedMapOf<Pair<Int,Int>,ClosedExtraction4A.Relation>()
            val A=List(d.m){linkedMapOf<Int,ClosedExtraction4A.Relation>()}
            val specialIndex=b.specials.withIndex().associate{it.value.id to it.index}
            val keys=rc.keys+oldRelation.keys
            for(key in keys)if(key.type=='A'){
                val h=workIndex[key.shortId];val i=specialIndex[key.laterId]
                if(h!=null&&i!=null&&h in 1..d.N){
                    val(rq,required)=relation(key)
                    if(rq!=null)A[i][h]=ClosedExtraction4A.Relation(rq.shortSeconds,rq.laterSeconds,required)
                }
            }
            for(i in 1..d.m)d.lawAAll(i,A[i-1])
            for(key in keys)if(key.type=='B'){
                val h=workIndex[key.shortId];val v=workIndex[key.laterId]
                if(h!=null&&v!=null&&h in 1 until v&&v<=d.N){
                    val(rq,required)=relation(key)
                    if(rq!=null)B[h to v]=ClosedExtraction4A.Relation(rq.shortSeconds,rq.laterSeconds,required)
                }
            }
            d.lawBAll(B)
            // Cross-boundary A and B; fixed lengths remain fixed.
            val shortHead=q.head.filter{it.regular&&it.seconds<b.nominal}
            for(s in shortHead){
                for(sp in b.specials.filter{it.genuine})fixedRelation(Relation(Key('A',s.id,sp.id),s.seconds,sp.seconds,b.nominal))
                for(h in 1..d.N){
                    val(r,required)=relation(Key('B',s.id,q.workIds[h-1]))
                    val occurs=d.and(d.active(h),d.lengthGe(h,b.nominal))
                    val match=if(r!=null&&r.shortSeconds==s.seconds)d.lengthEq(h,r.laterSeconds)else d.constant(a.no)
                    d.requireCondition(d.implies(occurs,match));if(required)d.requireCondition(d.and(occurs,match))
                }
            }
            for(p in q.foot){
                val type=when{p.kind==M.PhaseKind.SPECIAL&&p.genuine->'A';p.regular&&p.seconds>=b.nominal->'B';else->null}?:continue
                for(h in 1..d.N){
                    val(r,required)=relation(Key(type,q.workIds[h-1],p.id))
                    val occurs=d.and(d.active(h),d.not(d.lengthGe(h,b.nominal)))
                    val match=if(r!=null&&r.laterSeconds==p.seconds)d.lengthEq(h,r.shortSeconds)else d.constant(a.no)
                    d.requireCondition(d.implies(occurs,match));if(required)d.requireCondition(d.and(occurs,match))
                }
            }
        }else{
            // Same exact ID-scoped receipt rules, with existing native
            // leading/end-relative coordinates in place of constant ranks.
            val flexibleRisk=roles.map{it to risk(it.id)}
            // When all active roles share a non-required cap, use the
            // original position-only path exactly as in verified V4.
            val sameCap=flexibleRisk.map{it.second.amount}.distinct().singleOrNull()
            if(sameCap!=null&&flexibleRisk.none{it.second.required!=null}){
                val r=ClosedExtraction4A.Exposure(sameCap,sameCap)
                d.workBudgetCap(List(d.N){r})
                for(h in 1..d.N)d.law25(h,H,r)
            }else{
                d.workBudgetCapRoles(flexibleRisk)
                for((role,r) in flexibleRisk){
                    if(r.required!=null)d.requireCondition(d.rolePresent(role))
                    d.law25AtRole(role,H,r)
                }
            }
            val keys=rc.keys+oldRelation.keys
            val A=List(d.m){linkedMapOf<String,ClosedExtraction4A.Relation>()}
            val B=linkedMapOf<Pair<String,String>,ClosedExtraction4A.Relation>()
            val specialIndex=b.specials.withIndex().associate{it.value.id to it.index}
            for(key in keys){
                val h=rolesById[key.shortId]?:continue
                when(key.type){
                    'A'->{
                        val i=specialIndex[key.laterId]?:continue
                        val(rq,required)=relation(key)
                        if(rq!=null)A[i][h.id]=ClosedExtraction4A.Relation(rq.shortSeconds,rq.laterSeconds,required)
                    }
                    'B'->{
                        val v=rolesById[key.laterId]?:continue
                        val(rq,required)=relation(key)
                        if(rq!=null)B[h.id to v.id]=ClosedExtraction4A.Relation(rq.shortSeconds,rq.laterSeconds,required)
                    }
                }
            }
            for(i in 1..d.m){
                if(A[i-1].isEmpty())d.lawAAll(i,emptyMap())
                else for(role in roles)d.lawAAtRole(role,i,A[i-1][role.id])
            }
            if(B.isEmpty())d.lawBAll(emptyMap())else d.lawBAtRoles(roles,B)
            val shortHead=q.head.filter{it.regular&&it.seconds<b.nominal}
            for(s in shortHead){
                for(sp in b.specials.filter{it.genuine})fixedRelation(Relation(Key('A',s.id,sp.id),s.seconds,sp.seconds,b.nominal))
                for(role in roles){
                    val(r,required)=relation(Key('B',s.id,role.id))
                    val occurs=d.and(d.rolePresent(role),d.roleLengthGe(role,b.nominal))
                    val match=if(r!=null&&r.shortSeconds==s.seconds)d.roleLengthEq(role,r.laterSeconds)else d.constant(a.no)
                    d.requireCondition(d.implies(occurs,match));if(required)d.requireCondition(d.and(occurs,match))
                }
            }
            for(p in q.foot){
                val type=when{p.kind==M.PhaseKind.SPECIAL&&p.genuine->'A';p.regular&&p.seconds>=b.nominal->'B';else->null}?:continue
                for(role in roles){
                    val(r,required)=relation(Key(type,role.id,p.id))
                    val occurs=d.and(d.rolePresent(role),d.not(d.roleLengthGe(role,b.nominal)))
                    val match=if(r!=null&&r.laterSeconds==p.seconds)d.roleLengthEq(role,r.shortSeconds)else d.constant(a.no)
                    d.requireCondition(d.implies(occurs,match));if(required)d.requireCondition(d.and(occurs,match))
                }
            }
        }
        // Actual Replay and Reentry are independent receipt coordinates.
        val actual=q.receipt.actual
        if(actual!=null){
            val replay=q.head.singleOrNull{it.id==actual.replayTarget}
                ?:return Domain.OutsideExactExtraction("Replay target must be a protected complete attempt")
            condition(M.replay(actual.history,M.Fragment(replay.kind,replay.seconds))==M.z(actual.replayExcess))
            if(actual.reentryId!=null){
                val target=actual.reentryId
                val amount=requireNotNull(actual.reentryExcess)
                var head=M.observedWork(actual.history).longValueExact()
                var found=false
                for(p in q.head.dropWhile{it.id!=actual.replayTarget}){
                    if(p.kind==M.PhaseKind.POSE)head=Math.addExact(head,p.seconds)else if(resets(p))head=0
                    if(p.id==target){condition(p.regular&&maxOf(0L,head-1500)==amount);found=true;break}
                }
                if(!found){
                    val h=index(target)
                    val role=rolesById[target]
                    val receipt=ClosedExtraction4A.Exposure(0,0,amount.takeIf{it>0})
                    if(q.workEndIds.isNotEmpty()&&role!=null){
                        d.requireCondition(d.rolePresent(role));d.law25AtRole(role,head,receipt);found=true
                    }else if(q.workEndIds.isEmpty()&&h>0){
                        d.requireCondition(d.active(h));if(h<=d.N)d.law25(h,head,receipt);found=true
                    }else{
                        var work=0L;var reset=false
                        for(p in q.foot){
                            if(p.kind==M.PhaseKind.POSE)work=Math.addExact(work,p.seconds)else if(resets(p)){work=0;reset=true}
                            if(p.id==target){
                                condition(p.regular)
                                if(reset)condition(maxOf(0L,work-1500)==amount)else d.law25AtEnd(head,work,receipt)
                                found=true;break
                            }
                        }
                    }
                }
                if(!found)return Domain.OutsideExactExtraction("Reentry identity not supplied by the legal boundary")
            }
        }
        condition(usedRisk==rr.keys&&usedRelation==rc.keys)
        q.legal(d)
        return Domain.Alternating(q,d)
    }
    /** Reconstruct only the requested proven tied witness, not a cohort. */
    fun materialize(q:Boundary,answer:ClosedExtraction4A.Solution,n:Int,t:Int,slots:List<Int>):List<Phase>{
        require(answer.witness(n,t,slots))
        return materializeCertified(q,n,slots,answer.durations(n,t))
    }
    /** Output reconstruction for a witness certified by the complete
     * structural relation; no search, and no authorization. */
    internal fun materializeCertified(q:Boundary,n:Int,slots:List<Int>,durations:List<Long>):List<Phase>{
        val b=q.budget
        require(n in 1..b.N&&durations.size==n&&slots.size==b.specials.size&&
            durations.all{it>=60}&&slots.all{it in (1-b.lead) until n}&&slots.zipWithNext().all{(x,y)->x<y})
        val specials=b.specials.zip(slots).associate{(s,j)->j to s}
        fun rest(j:Int):Phase{
            val sp=specials[j]
            if(sp!=null)return Phase(sp.id,M.PhaseKind.SPECIAL,sp.seconds,genuine=sp.genuine)
            val rank=j-(1-b.lead)-slots.count{it<j}
            return Phase(q.ordinaryIdsBySlot?.get(j-(1-b.lead))?:q.ordinaryIdsByRank[rank],M.PhaseKind.ORDINARY_REST,b.ordinary)
        }
        val flex=buildList{
            if(b.leadingRest)add(rest(0))
            for(h in 1..n){add(Phase(q.workId(n,h),M.PhaseKind.POSE,durations[h-1],regular=true));if(h<n)add(rest(h))}
        }
        val after=q.head+flex+q.foot
        require(after.sumOf{it.seconds}==b.remaining&&after.map{it.id}.distinct().size==after.size)
        require(matches(q,after))
        return after
    }
}

