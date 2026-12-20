package atelier.research.unified

import java.math.BigInteger as Big
import atelier.research.unified.Phase4AAlgebra.Z
import atelier.research.consent.ScopedConsent as C

/**
 * Stand-alone mathematical implementation, not an Android/timer adapter.
 * Input is a single exact receipt/identity/ending slice of the approved
 * domain. No approval is created here. The native boundary owns the slice.
 * The only free scalar in the algebra is n; t is eliminated by interval
 * endpoints and locations by implications on prefix counts.
 */
internal object Phase4AClosedModel {
    data class Special(val id: String,val seconds: Long,val genuine: Boolean,
                       val allowedSlots: Set<Int>?=null)
    enum class Mode { EVEN, REMAINDER, CUSTOM }
    data class Input(
        val flexibleSeconds: Long, val nominal: Long, val ordinary: Long,
        val leadingRest: Boolean, val specials: List<Special>,
        val mode: Mode, val protectedRegular: List<Long>,
        val customNum: Long=1,val customDen: Long=2,val explicitCustomFirst: Long?=null,
        val endingGridSeconds:Long=1
    ) {
        init {
            require(flexibleSeconds>=0 && nominal>=60 && ordinary>0)
            require(specials.all { it.seconds>0 && (it.genuine || it.allowedSlots!=null) })
            require(specials.map{it.id}.distinct().size==specials.size)
            require(protectedRegular.all{it>0})
            require(customDen>0 && customNum in 1 until customDen)
            require(explicitCustomFirst==null || explicitCustomFirst>=60)
            require(endingGridSeconds>0)
        }
        val lead=if(leadingRest)1 else 0
        val firstSlot=1-lead
        val affineBudget: Big get()=Big.valueOf(flexibleSeconds)+Big.valueOf(ordinary)*Big.valueOf((1-lead).toLong())-
            specials.fold(Big.ZERO){a,s->a+Big.valueOf(s.seconds)-Big.valueOf(ordinary)}
        val maxCount: Int get()=affineBudget.divide(Big.valueOf(ordinary)+Big.valueOf(60)).max(Big.ZERO).intValueExact()
    }

    /** Interval predicates are represented by change boundaries in t
     * (half-open intervals). The endpoint expressions depend on n, never
     * on an enumerated profile. Complement/intersection/union introduce no
     * additional boundaries. */
    internal class Domain(val input: Input) {
        init { require(input.endingGridSeconds==1) { "Only the proven second-grid extraction is applicable" } }
        val a=Phase4AAlgebra(input.maxCount)
        private fun z(v: Int)=a.number(v)
        private fun z(v: Long)=a.number(v)
        private fun z(v: Big)=a.number(v)
        val n=a.n
        private val one=z(1)
        private val zero=z(0)
        val p=z(input.nominal)
        val w=z(input.affineBudget)-z(input.ordinary)*n
        val delta=(w-n*p).abs()
        val elongates=(n*p).lt(w)
        private val nominalFourth=Big.valueOf(input.nominal).pow(4)
        private val protectedNumerator=input.protectedRegular.fold(Big.ZERO){sum,d ->
            val q=(Big.valueOf(input.nominal)-(Big.valueOf(d)-Big.valueOf(input.nominal)).abs()).max(Big.ZERO)
            sum+q.pow(3)*(Big.valueOf(input.nominal)*Big.valueOf(4)-q*Big.valueOf(3))
        }
        private fun clip(v:Z,l:Z,h:Z)=v.max(l).min(h)
        private fun utility(d: Z): Z {
            val q=(p-(d-p).abs()).max(zero)
            return q*q*q*(p*z(4)-q*z(3))
        }
        data class Profile(val k: Z,val t: Z,val base: Z,val extra: Z,val last: Z,
                           val firstCustom: Z,val secondCustom: Z)
        fun profile(t:Z): Profile {
            val k=n-t
            val r=w-k*p
            val safe=t.max(one)
            val base=r.floorDiv(safe)
            val extra=r-base*safe
            val first=input.explicitCustomFirst?.let(::z) ?:
                (r*z(input.customNum)+z(input.customDen/2)).floorDiv(z(input.customDen))
            return Profile(k,t,base,extra,r,first,r-first)
        }
        fun prefix(t:Z,j:Z):Z {
            val f=profile(t)
            val h=(j-f.k).max(zero)
            return when(input.mode) {
                Mode.EVEN -> p*j.min(f.k)+f.base*h+(h-(f.t-f.extra)).max(zero)
                Mode.REMAINDER -> p*j.min(f.k)+a.select(j.eq(n),f.last,zero)
                Mode.CUSTOM -> a.select(n.eq(one),a.select(j.eq(n),w,zero),
                    p*j.min(f.k)+a.select((n-one).le(j),f.firstCustom,zero)+
                        a.select(j.eq(n),f.secondCustom,zero))
            }
        }
        fun numerator(t:Z):Z {
            val f=profile(t)
            val tail=when(input.mode) {
                Mode.EVEN -> (t-f.extra)*utility(f.base)+f.extra*utility(f.base+one)
                Mode.REMAINDER -> utility(f.last)
                Mode.CUSTOM -> a.select(n.eq(one),utility(w),utility(f.firstCustom)+utility(f.secondCustom))
            }
            return z(protectedNumerator)+f.k*z(nominalFourth)+tail
        }
        data class Predicate(val cuts: List<Z>,val at: (Z)->Int)
        private fun cuts(list: Iterable<Z>)=list.distinctBy{it.bits}
        fun constant(v: Int)=Predicate(emptyList()){v}
        fun range(lower: Z,upper: Z,guard: Int=a.True)=Predicate(listOf(lower,upper+one)){t->
            a.all(listOf(guard,lower.le(t),t.le(upper)))}
        fun not(v: Predicate)=Predicate(v.cuts){t->a.not(v.at(t))}
        fun and(vararg v: Predicate)=Predicate(cuts(v.flatMap{it.cuts})){t->a.all(v.map{it.at(t)})}
        fun or(vararg v: Predicate)=Predicate(cuts(v.flatMap{it.cuts})){t->a.any(v.map{it.at(t)})}
        fun implies(x: Predicate,y: Predicate)=or(not(x),y)
        /** B(A,X) from 8.3, + or - infinity represented relative to [1,n].
         * Division's zero denominator is never used as a numerical bound. */
        private fun bound(c:Z,x:Z):Z =
            a.select(c.eq(zero),a.select(zero.le(x),n,zero-one),x.floorDiv(c.max(one)))
        private fun upper(l:Z,u:Z,m:Z):Z {
            val len=(u-l).max(one)
            val q=(m-one).floorDiv(len)
            val v=m-q*len
            val eta=a.flag(elongates)
            return delta.floorDiv((q+one).max(one)).max(
                bound(q,delta).min(bound(q+one-eta,delta+(one-eta)*u-eta*l-v)))
        }
        /** Exact superlevel interval of E_{l,u}; all bounds are closed.
         * The caller's span guard excludes h/r outside the represented work. */
        private fun deviationGe(l:Z,u:Z,m:Z): Predicate {
            val lo=a.select(l.eq(zero),one,(l+one).max(upper(zero,l,delta-m+one)+one))
            val hi=upper(l,u,m)
            val valid=a.all(listOf(one.le(m),m.le(delta),l.lt(u),zero.le(l),u.le(n)))
            return or(constant(m.le(zero)),range(lo,hi,valid))
        }
        /** Work Q(h)-Q(r) >= amount. Uses the proven integer interval in
         * Even, direct formulas in Custom/Remainder (one t for each n).
         * No case samples or enumeration of t. */
        fun spanGe(h: Z,r: Z,amount: Z): Predicate {
            if(input.mode!=Mode.EVEN)return Predicate(emptyList()){t->amount.le(prefix(t,h)-prefix(t,r))}
            val l=n-h;val u=n-r;val base=p*(h-r)
            val longer=and(constant(elongates),deviationGe(l,u,amount-base))
            val shorter=and(constant(a.not(elongates)),not(deviationGe(l,u,base-amount+one)))
            return or(longer,shorter)
        }
        fun spanGe(h:Int,r:Int,amount:Long)=spanGe(z(h),z(r),z(amount))
        fun spanLe(h:Z,r:Z,amount:Z)=not(spanGe(h,r,amount+one))
        fun spanEq(h:Z,r:Z,amount:Z)=and(spanGe(h,r,amount),spanLe(h,r,amount))
        fun durationGe(h:Int,amount:Long)=spanGe(h,h-1,amount)
        fun countExactly(count:Int)=constant(n.eq(z(count)))
        fun durationEq(h:Int,amount:Long)=and(durationGe(h,amount),not(durationGe(h,Math.addExact(amount,1))))

        // X(j,i) = #specials through slot j >= i. Fixed true/false
        // sentinels, not extra scheduling variables in the scalar algebra.
        private val m=input.specials.size
        private val graphSize=Math.addExact(2,Math.multiplyExact((input.maxCount-input.firstSlot).coerceAtLeast(0),m))
        private val top=0
        private val bottom=1
        private fun x(j:Int,i:Int):Int=when {
            i<=0->top
            i>m||j<input.firstSlot->bottom
            j>=input.maxCount->top
            else->2+(j-input.firstSlot)*m+i-1
        }
        private data class Edge(val from:Int,val to:Int,val active:Predicate)
        private val edges=mutableListOf<Edge>()
        private val guards=mutableListOf<Predicate>()
        private var frozen=false
        private fun edge(from:Int,to:Int,active:Predicate=constant(a.True)) {
            check(!frozen) { "The mathematical receipt slice is immutable after extraction" }
            if(from!=bottom&&to!=top&&from!=to)edges.add(Edge(from,to,active))
        }
        /** Add the remaining F_legal / identity / receipt restrictions
         * in the approved interval form. Missing conditions must NOT be
         * silently declared satisfied by the boundary adapter. */
        fun requireCondition(c:Predicate) { check(!frozen); guards+=c }
        fun activePose(h:Int)=constant(z(h).le(n))
        /** Implication bound for the i-th ordered Special. */
        fun specialAtLeast(i:Int,slot:Int,whenTrue:Predicate=constant(a.True)) =
            edge(x(slot-1,i),bottom,whenTrue)
        fun specialAtMost(i:Int,slot:Int,whenTrue:Predicate=constant(a.True)) =
            edge(top,x(slot,i),whenTrue)
        fun forbidSlot(i:Int,slot:Int,condition:Predicate=constant(a.True)) =
            edge(x(slot,i),x(slot-1,i),condition)
        private val b=if(input.ordinary>=300)1 else 0
        private val g=IntArray(m+1).also { v ->
            input.specials.forEachIndexed{i,s->v[i+1]=v[i]+kotlin.math.abs((if(s.seconds>=300)1 else 0)-b)}
        }
        private fun inverse(v:Long):Int {
            if(v<=0)return 0
            if(v>g.last())return m+1
            var lo=0;var hi=m
            while(lo<hi){val k=(lo+hi)/2;if(g[k].toLong()>=v)hi=k else lo=k+1}
            return lo
        }
        /** R(v)-R(u)>=d, u/v may also describe a reversed span.
         * fixedResetDifference is the R0 correction across protected slots.
         * All edges act on monotone thresholds, not possible placements. */
        fun resetsAtLeast(u:Int,v:Int,d:Long,active:Predicate=constant(a.True),fixedResetDifference:Long=0) {
            val ordinary=b.toLong()*(maxOf(0,v-input.firstSlot+1)-maxOf(0,u-input.firstSlot+1))
            val shift=d-ordinary-fixedResetDifference
            val from=if(b==0)u else v
            val to=if(b==0)v else u
            for(i in 0..m)edge(x(from,i),x(to,inverse(g[i].toLong()+shift)),active)
        }
        /** Law 25/5 in the represented alternating segment. A cap derives
         * from the old risk AND approval, an exact positive requirement
         * from the already identified exposure receipt. Head is observed/
         * protected evidence supplied by the native boundary; never guessed.
         * Slots r are graph coordinates, not a collection of possible plans. */
        fun capAtPose(h:Int,head:Long,excess:Long,exact:Boolean=false) {
            require(h in 1..input.maxCount && head>=0 && excess>=0 && (!exact||excess>0))
            val limit=z(Big.valueOf(1500)+Big.valueOf(excess))
            val act=activePose(h)
            val headTooLarge=spanGe(z(h),zero,limit-z(head)+one)
            val headTooSmall=spanLe(z(h),zero,limit-z(head)-one)
            if(exact)requireCondition(implies(act,not(headTooSmall)))
            val qualifying=mutableListOf<Predicate>()
            for(r in input.firstSlot until h) {
                val allowed=if(exact)spanEq(z(h),z(r),limit) else spanLe(z(h),z(r),limit)
                qualifying+=allowed
                if(exact) {
                    resetsAtLeast(r-1,r,1,and(act,headTooLarge,allowed))
                    // An impermissibly late reset would lower exact exposure.
                    resetsAtLeast(r,r-1,0,and(act,spanLe(z(h),z(r),limit-one)))
                } else {
                    // The unique first acceptable slot is J_ge. This is an
                    // interval test on its graph coordinate, not a selection
                    // of the last reset or enumeration of placement patterns.
                    val first=if(r==input.firstSlot)constant(a.True) else
                        not(spanLe(z(h),z(r-1),limit))
                    resetsAtLeast(r-1,h-1,1,and(act,headTooLarge,allowed,first))
                }
            }
            requireCondition(implies(and(act,headTooLarge),or(*qualifying.toTypedArray())))
        }
        /** Reuse exact existing A/B record semantics. This is the closed
         * relation constraint for two regular identities in this slice.
         * 'required' means the specific record must occur; 'approved'
         * means the existing exact record may occur but is not required. */
        fun relationB(shortIndex:Int,laterIndex:Int,record:C.Relation?,required:Boolean) {
            require(shortIndex<laterIndex && shortIndex>=1 && laterIndex<=input.maxCount)
            require(!required || record!=null)
            require(record==null||record.key.type=='B'&&record.nominal==input.nominal)
            val actual=and(activePose(laterIndex),not(durationGe(shortIndex,input.nominal)),durationGe(laterIndex,input.nominal))
            val matching=if(record==null)constant(a.False) else
                and(durationEq(shortIndex,record.shortSeconds),durationEq(laterIndex,record.laterSeconds))
            requireCondition(implies(actual,matching))
            if(required)requireCondition(and(actual,matching))
        }
        fun relationA(shortIndex:Int,specialIndex:Int,record:C.Relation?,required:Boolean) {
            require(shortIndex in 1..input.maxCount && specialIndex in 1..m)
            require(!required||record!=null)
            require(record==null||record.key.type=='A'&&record.nominal==input.nominal)
            val s=input.specials[specialIndex-1]
            val actual=and(activePose(shortIndex),not(durationGe(shortIndex,input.nominal)),constant(a.literal(s.genuine)))
            val matching=if(record==null || record.laterSeconds!=s.seconds)constant(a.False)
                else durationEq(shortIndex,record.shortSeconds)
            specialAtMost(specialIndex,shortIndex-1,and(actual,not(matching)))
            if(required){requireCondition(and(actual,matching));specialAtLeast(specialIndex,shortIndex)}
        }
        init {
            requireCondition(constant(a.all(listOf(a.legalCount,one.le(n), (n*z(60)).le(w),
                z(m+1-input.lead).le(n)))))
            // Fixed t for the other ending profiles; Even's end-rule
            // minimum is expressed via the span formula for the first/last
            // tail lengths, without solving other profiles.
            if(input.mode==Mode.EVEN){
                // All tail lengths >= 60 iff the shortest tail is >=60.
                // D<= (P-60)t on a shortened ending. No duration cap.
                val shortMinimum=if(input.nominal==60L)constant(delta.eq(zero))
                    else range(delta.floorDiv(z(input.nominal-60))+a.flag(a.not(delta.mod(z(input.nominal-60)).eq(zero))),n)
                requireCondition(or(constant(elongates),shortMinimum))
            } else {
                requireCondition(Predicate(emptyList()){t->
                    val f=profile(t)
                    if(input.mode==Mode.REMAINDER)z(60).le(f.last)
                    else a.or(a.and(n.eq(one),z(60).le(w)),
                        a.all(listOf(one.lt(n),z(60).le(f.firstCustom),z(60).le(f.secondCustom))))
                })
            }
            for(j in input.firstSlot until input.maxCount)for(i in 1..m) {
                edge(x(j,i+1),x(j,i))
                edge(x(j-1,i),x(j,i))
                edge(x(j,i),x(j-1,i-1))
                edge(top,x(j,i),constant(n.le(z(j+1))))
                val allowed=input.specials[i-1].allowedSlots
                if(allowed!=null&&j !in allowed)forbidSlot(i,j)
            }
        }
        private fun boundaryT():Z=when(input.mode){
            Mode.EVEN -> error("Even has an interval domain")
            Mode.REMAINDER -> one
            Mode.CUSTOM -> n.min(z(2))
        }
        private fun reachable(t:Z,extra:List<Edge> = emptyList()):List<Int> {
            val es=(edges+extra).map{e->Triple(e.from,e.to,e.active.at(t))}
            val reach=MutableList(graphSize){a.False};reach[top]=a.True
            // Boolean transitive closure/least fixed point, not a search
            // over placements. Stable early exit is algebraic equality.
            repeat(graphSize-1) {
                var changed=false
                for((u,v,condition) in es){val next=a.or(reach[v],a.and(reach[u],condition))
                    if(next!=reach[v]){reach[v]=next;changed=true}}
                if(!changed)return reach
            }
            return reach
        }
        private fun feasible(t:Z):Int {
            val tail=a.all(listOf(one.le(t),t.le(n)))
            return a.all(listOf(tail,if(input.mode==Mode.EVEN)a.True else t.eq(boundaryT()),
                a.all(guards.map{it.at(t)}),a.not(reachable(t)[bottom])))
        }
        private fun preferredEnding(t:Z):Int =
            if(input.mode!=Mode.EVEN)a.True else a.not(a.all(listOf(one.lt(n),t.eq(one),a.not(w.eq(n*p)))))
        private data class Extremes(val exists:Int,val low:Z,val high:Z)
        private fun extremes(preferred:Boolean):Extremes {
            val candidates=if(input.mode==Mode.EVEN)
                cuts(listOf(one,n,z(2))+(guards.flatMap{it.cuts}+edges.flatMap{it.active.cuts}).flatMap{listOf(it,it-one)})
                else listOf(boundaryT())
            var exists=a.False
            var low=n+one
            var high=zero
            // ONLY derived algebraic endpoints; no iteration over integers t.
            for(t in candidates){
                val yes=a.and(feasible(t),if(preferred)preferredEnding(t) else a.not(preferredEnding(t)))
                low=a.select(yes,low.min(t),low);high=a.select(yes,high.max(t),high);exists=a.or(exists,yes)
            }
            return Extremes(exists,low,high)
        }
        data class Result internal constructor(
            val domain:Domain, val countPredicate:Int,val countMultiplicity:Big,
            val preferredEnding:Boolean,val utilityNumerator:Big,val denominator:Big,val uniqueCount:Int?
        ) {
            /** All tied counts are kept as G0, not a materialized cohort. */
            fun containsCount(n:Int)=n in 0..domain.input.maxCount&&domain.a.holds(countPredicate,n)
            /** Exact implicit intersection T(n) with the score superlevel
             * (at optimum equality). No arbitrary tie-break. */
            fun containsProfile(n:Int,t:Int):Boolean {
                if(!containsCount(n)||t !in 1..n)return false
                val v=domain.z(t)
                return domain.a.holds(domain.feasible(v),n)&&
                    domain.a.holds(domain.preferredEnding(v),n)==preferredEnding&&
                    domain.a.valueAt(domain.numerator(v),n)==utilityNumerator
            }
            /** Count extrema are algebraic witnesses, not new tie-breaks. */
            fun countBounds():IntRange {
                val a=domain.a;val bits=domain.n.bits.dropLast(1).reversed()
                val lo=checkNotNull(a.lexMax(countPredicate,bits.map(a::not)))
                val hi=checkNotNull(a.lexMax(countPredicate,bits))
                return a.moment(domain.n,lo.all).intValueExact()..a.moment(domain.n,hi.all).intValueExact()
            }
            /** Exact integer threshold inverse of section 8.4. Partition
             * only at constraint endpoints and at the analytically derived
             * maximum of the interpolated L(z)/z. On each side the score
             * is monotone, so isolate the equality boundary logarithmically.
             * Retain every tied interval, not one arbitrary t. */
            fun tailIntervals(n:Int):List<IntRange> {
                require(containsCount(n)&&n>0)
                if(domain.input.mode!=Mode.EVEN){
                    val t=if(domain.input.mode==Mode.REMAINDER)1 else minOf(n,2)
                    return if(containsProfile(n,t))listOf(t..t)else emptyList()
                }
                val a=domain.a
                val boundaries=(listOf(domain.one,domain.z(2),domain.z(n.toLong()+1))+
                    domain.guards.flatMap{it.cuts}+domain.edges.flatMap{it.active.cuts})
                    .map{a.valueAt(it,n).max(Big.ONE).min(Big.valueOf(n.toLong()+1)).intValueExact()}
                    .toMutableSet()
                val p=Big.valueOf(domain.input.nominal)
                val delta=a.valueAt(domain.delta,n)
                if(delta.signum()>0){
                    // floor(P*(8-sqrt(10))/9), exact irrational root
                    // bracket. The ratio of the interpolating line's
                    // endpoints is monotone in each grid cell.
                    val square=p*p*Big.TEN
                    val root=square.sqrt()
                    val ceilRoot=if(root*root==square)root else root+Big.ONE
                    val j=(p*Big.valueOf(8)-ceilRoot).divide(Big.valueOf(9)).max(Big.ONE).min(p)
                    val k=(j+Big.ONE).min(p)
                    fun ratioNumerator(x:Big)=Big.valueOf(6)*x*p*p-Big.valueOf(8)*x*x*p+Big.valueOf(3)*x*x*x
                    val peak=if(ratioNumerator(j)>=ratioNumerator(k))j else k
                    boundaries+=(delta.divide(peak)+Big.ONE).max(Big.ONE).min(Big.valueOf(n.toLong()+1)).intValueExact()
                }
                fun value(t:Int)=a.valueAt(domain.numerator(domain.z(t)),n)
                val out=mutableListOf<IntRange>()
                for((l,end) in boundaries.sorted().zipWithNext()){
                    val r=end-1
                    if(l>r||!a.holds(domain.feasible(domain.z(l)),n)||
                        a.holds(domain.preferredEnding(domain.z(l)),n)!=preferredEnding)continue
                    val lv=value(l);val rv=value(r)
                    if(lv!=utilityNumerator&&rv!=utilityNumerator)continue
                    var lo=l;var hi=r
                    if(lv==utilityNumerator&&rv==utilityNumerator) {out+=l..r;continue}
                    if(lv==utilityNumerator){
                        while(lo<hi){val mid=lo+(hi-lo+1)/2;if(value(mid)==utilityNumerator)lo=mid else hi=mid-1}
                        out+=l..lo
                    }else{
                        while(lo<hi){val mid=lo+(hi-lo)/2;if(value(mid)==utilityNumerator)hi=mid else lo=mid+1}
                        out+=lo..r
                    }
                }
                val merged=mutableListOf<IntRange>()
                for(v in out) {
                    val last=merged.lastOrNull()
                    if(last!=null&&last.last.toLong()+1==v.first.toLong())merged[merged.lastIndex]=last.first..v.last
                    else merged+=v
                }
                return merged
            }
            fun durations(n:Int,t:Int):List<Long>{
                require(containsProfile(n,t))
                // Output the one requested profile, not a search of profiles.
                return (1..n).map{j->domain.a.valueAt(domain.prefix(domain.z(t),domain.z(j))-
                    domain.prefix(domain.z(t),domain.z(j-1)),n).longValueExact()}
            }
            /** A least reachable assignment is a feasibility WITNESS only,
             * never the selected placement or a new tie-break. */
            fun placementFeasibilityWitness(n:Int,t:Int):List<Int>{
                require(containsProfile(n,t))
                val reach=domain.reachable(domain.z(t))
                return (1..domain.m).map{i->
                    var lo=domain.input.firstSlot;var hi=n-1
                    while(lo<hi){val j=(lo+hi)/2
                        if(domain.a.holds(reach[domain.x(j,i)],n))hi=j else lo=j+1}
                    lo
                }
            }
        }
        /** Extract the maximum common-receipt score without evaluating a
         * sequence of counts. No old search call and no generated plan list. */
        internal data class ClosedGraph(val size:Int,val top:Int,val bottom:Int,val implications:List<Pair<Int,Int>>,
                                        val nodeAt:(Int,Int)->Int)
        internal fun closedGraph(count:Int,tail:Int):ClosedGraph {
            require(count in 1..input.maxCount&&tail in 1..count&&a.holds(feasible(z(tail)),count))
            return ClosedGraph(graphSize,top,bottom,edges.filter{a.holds(it.active.at(z(tail)),count)}.map{it.from to it.to},::x)
        }
        fun extract():Result? {
            frozen=true
            val highQuality=extremes(true);val lowQuality=extremes(false)
            val eligible=a.or(highQuality.exists,lowQuality.exists)
            val lo=a.select(highQuality.exists,highQuality.low,lowQuality.low)
            val hi=a.select(highQuality.exists,highQuality.high,lowQuality.high)
            val utility=numerator(lo).max(numerator(hi))
            val score=a.select(eligible,utility,zero)
            // The numerator is nonnegative on E. Quality precedes utility.
            val optimal=a.lexMax(eligible,listOf(highQuality.exists)+score.bits.dropLast(1).reversed())?:return null
            val count=if(optimal.multiplicity==Big.ONE)a.moment(n,optimal.all).intValueExact() else null
            val value=optimal.bitsMostSignificantFirst.drop(1).fold(Big.ZERO){v,b->v.shiftLeft(1)+(if(b)Big.ONE else Big.ZERO)}
            return Result(this,optimal.all,optimal.multiplicity,optimal.bitsMostSignificantFirst.first(),value,nominalFourth,count)
        }
    }
}
