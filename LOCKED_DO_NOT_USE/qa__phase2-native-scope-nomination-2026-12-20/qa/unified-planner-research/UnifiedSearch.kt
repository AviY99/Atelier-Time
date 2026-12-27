package atelier.research.unified

import atelier.research.consent.ScopedConsent as C
import atelier.research.consent.ScopedFeasibility as F
import java.math.BigInteger as B

/** Exact joint research search over supplied finite topology domain. No cross-count product ranking. */
object UnifiedSearch {
    enum class Risk { SAFE, NO_INCREASE, ANY }
    enum class Structure { CLEAN, RETAINED, ANY }
    enum class Policy { MODE, PLACEMENT, BAND }
    enum class Mode { EVEN, CUSTOM, REMAINDER }
    data class Phase(val id:String,val kind:C.Kind,val lo:Long,val hi:Long=lo,
        val source:C.Source=C.Source.NONE,val genuine:Boolean=false,val ordinal:Int?=null,
        val modeAdjustable:Boolean=true)
    data class Topology(val key:String,val phases:List<Phase>)
    data class Context(val seconds:Long,val nominal:Long,val mode:Mode,val num:Long=1,val den:Long=2,
        val netBefore:Long=0,val grossBefore:Long=0,val grossTotal:Long=seconds,val totalOrdinals:Int=0,
        val forecast:Long?=null,val runtime:Boolean=true,val policy:Policy=Policy.MODE,val band:Int=4,val budget:Long=100000,
        // Adapter must establish automatic, genuine, strictly future and action eligibility.
        val stabilizeSingle:Boolean=false,
        // Durations stay in seconds; affine scoring coordinates may be milliseconds.
        val scoreScale:Long=1,
        // Editor: each adjustable pose except the last lies on whole minutes;
        // the final pose carries the exact residue from fixed preparation.
        val editorMinuteGrid:Boolean=false,
        val editorCustomFirst:Long?=null)
    data class Stratum(val count:Int,val work:Long)
    data class Score(val loss:B,val single:Int,val tail:Int,val net:B,val gross:B,val joint:B,val shift:B)
    data class Plan(val topology:String,val phases:List<C.Phase>,val score:Score,val report:C.Report)
    data class Point(val stratum:Stratum,val status:String,val plan:Plan?)
    data class Result(val status:String,val points:List<Point>,val nodes:Long)
    // Research certificate only: expanded endpoint domains contain all feasible
    // candidates at any intervening millisecond. Never expose relaxed winners.
    class ClockAudit(val spanMs:Long,val selected:Stratum,val direction:Int=0,val project:Boolean=true){
        init { require(spanMs>=0&&direction in -1..1) }
        var valid=true; internal set
        val passes=mutableListOf<Plan?>()
        val flags=mutableListOf<Boolean>()
        internal fun record(p:Plan?){passes+=p?.copy(score=p.score.copy(gross=B.ZERO,joint=B.ZERO,shift=B.ZERO))}
        fun agrees(other:ClockAudit)=valid&&other.valid&&selected==other.selected&&spanMs==other.spanMs&&project==other.project&&passes==other.passes&&flags==other.flags
    }
    private fun b(x:Long)=B.valueOf(x)
    private val z=B.ZERO
    private fun sum(v:Iterable<Long>)=v.fold(z){a,x->a+b(x)}
    private fun Phase.pose()=kind==C.Kind.POSE
    private fun Phase.regular()=pose()&&source==C.Source.REGULAR
    private fun Phase.adjustable()=regular()&&modeAdjustable
    private enum class StableRank { JOINT, SHIFT }
    private data class Stabilizing(val raw:Plan,val rank:StableRank,val bestJoint:Plan?=null)
    internal data class Profile(val targets:List<B>,val single:Int,val tail:Int)
    private data class Box(val lo:List<Long>,val hi:List<Long>,val prefix:Map<Int,LongRange> = emptyMap())
    private fun floor(a:B,d:B):B { val q=a.divideAndRemainder(d);return if(q[1].signum()<0)q[0]-B.ONE else q[0] }
    private fun profiles(c:Context,n:Int,w:Long,exactMin:Boolean=false):List<Profile>{
        if(n==0)return listOf(Profile(emptyList(),0,0))
        val ks=when(c.mode){
            Mode.EVEN->{
                // In an EXACT runtime profile with prefix k at nominal P,
                // the remaining n-k durations have total w-k*P.
                // Thus k(P-60) <= w-60n iff the balanced tail is >=60.
                // Do not eliminate target profiles in nonzero-loss search.
                val limit=if(exactMin)feasibleEvenPrefixLimit(n,w,c.nominal)else n-1
                (0..limit).toList()
            }
            Mode.CUSTOM->listOf(maxOf(0,n-2))
            Mode.REMAINDER->listOf(n-1)
        }
        return ks.map{k->val t=n-k;val rem=b(w)-b(c.nominal)*b(k.toLong());val m=b(t.toLong())
            val tail=when(c.mode){
                Mode.EVEN->if(c.editorMinuteGrid){
                    val minute=b(60);val q=floor(rem,m*minute)*minute
                    val residue=rem-q*m;val extra=(residue/minute).toInt();val seconds=residue%minute
                    List(t){j->q+(if(j>=t-extra)minute else z)+(if(j==t-1)seconds else z)}
                }else{val q=floor(rem,m);val r=(rem-q*m).toInt();List(t){j->q+if(j>=t-r)B.ONE else z}}
                Mode.CUSTOM->if(t==1)listOf(rem)else{val first=c.editorCustomFirst?.let(::b)?:floor(rem*b(c.num)+b(c.den/2),b(c.den));listOf(first,rem-first)}
                Mode.REMAINDER->listOf(rem)
            }
            Profile(List(k){b(c.nominal)}+tail,if(c.mode==Mode.EVEN&&n>1&&t==1&&rem!=b(c.nominal))1 else 0,if(tail.all{it==b(c.nominal)})0 else t)
        }
    }
    internal fun feasibleEvenPrefixLimit(n:Int,w:Long,nominal:Long):Int{
        require(n>0&&nominal>=60)
        val slack=b(w)-b(60)*b(n.toLong())
        if(slack.signum()<0)return -1
        if(nominal==60L)return n-1
        return (slack/b(nominal-60)).min(b(n.toLong()-1)).intValueExact()
    }
    /** Pure exact canonical profile targets for runtime alternating domain
     * compression; same function as search, no new ending formula. */
    internal fun zeroLossTargets(n:Int,w:Long,mode:Mode,nominal:Long,num:Long,den:Long):List<List<B>> =
        profiles(Context(w,nominal,mode,num,den),n,w).map{it.targets}.distinct()
    internal fun exactProfiles(c:Context,n:Int,w:Long,exactMin:Boolean=false):List<Profile> =
        profiles(c,n,w,exactMin).groupBy{it.targets}.values.map{same->same.minWithOrNull(compareBy({it.single},{it.tail}))!!}
    fun solve(c:Context,domain:List<Topology>,before:List<C.Phase>,risk:Risk,structure:Structure,
        approvedRisk:Map<String,Long> = emptyMap(),approvedRelations:Set<C.Relation> = emptySet(),clockAudit:ClockAudit?=null,
        exactScope:ExactExposure33?=null,topologyWinners:Boolean=false,profileWinners:Boolean=false,
        directProfiles:Boolean=java.lang.Boolean.getBoolean("atelier.research.directProfiles"),fixedArithmeticProof:Boolean=false):Result {
        // Scope-constrained search is a fresh exact reference, not a relaxed
        // clock proof or a new risk/structure tier.
        require(exactScope==null||clockAudit==null)
        // Nomination needs a witness for every topology, not merely the best
        // placement among equal counts. Existing stabilization remains a
        // separate per-stratum search, not a per-topology reinterpretation.
        require(!topologyWinners||clockAudit==null&&
            (exactScope?.modeDeviation==false||profileWinners&&exactScope==null)&&c.policy==Policy.MODE&&!c.stabilizeSingle)
        require(!profileWinners||topologyWinners)
        require(clockAudit==null||c.scoreScale==1000L&&c.runtime)
        require(!c.editorMinuteGrid||!c.runtime&&clockAudit==null&&!c.stabilizeSingle)
        require(c.editorCustomFirst==null||c.editorMinuteGrid&&c.mode==Mode.CUSTOM&&c.editorCustomFirst>=60&&c.editorCustomFirst%60==0L)
        require(c.seconds>=0&&c.nominal>=60&&c.den>0&&c.num in 1 until c.den&&c.grossTotal>0&&c.scoreScale>0&&(c.scoreScale!=1L||c.netBefore>=0&&c.grossBefore>=0)&&c.totalOrdinals>=0&&c.budget>0&&c.band in 0..100)
        require(domain.map{it.key}.distinct().size==domain.size)
        val oldRisk=C.exposure(before);val oldRelations=C.relations(before,c.nominal)
        // A general structural comparison must not lose a valid exact
        // duration profile solely because another profile of the same count
        // won the former mode/tail score. Keep the original topology key
        // for native materialization and the full canonical mode check.
        val groups=linkedMapOf<Triple<Stratum,String?,List<B>?>,MutableList<Topology>>()
        // Share only pure arithmetic for this immutable search context.
        val profileCache=mutableMapOf<Pair<Int,Long>,List<Profile>>()
        val tupleCache=mutableMapOf<Pair<Int,Long>,Map<List<B>,Profile>>()
        // Only the pre-existing direct, exact runtime path may use the
        // arithmetic prefix bound and vector index. All nonzero-loss,
        // Editor, clock/band/stabilization routes stay unchanged.
        val directExact=directProfiles&&c.runtime&&!c.editorMinuteGrid&&!c.stabilizeSingle&&clockAudit==null&&c.policy!=Policy.BAND&&
            (profileWinners||exactScope?.modeDeviation==false)
        val fixedArithmetic=directExact&&(fixedArithmeticProof||java.lang.Boolean.getBoolean("atelier.research.fixedProfileArithmetic35"))
        val byTargetsCache=mutableMapOf<Pair<Int,Long>,Map<List<B>,List<Profile>>>()
        fun canonicalProfiles(n:Int,w:Long)=profileCache.getOrPut(n to w){profiles(c,n,w,exactMin=fixedArithmetic)}
        fun byTargets(n:Int,w:Long)=byTargetsCache.getOrPut(n to w){canonicalProfiles(n,w).groupBy{it.targets}}
        for(t in domain){
            require(t.phases.map{it.id}.distinct().size==t.phases.size)
            require(t.phases.all{it.lo>=0&&it.hi>=it.lo&&(if(it.pose())it.lo>=60 else it.lo==it.hi)&&(!it.pose()||it.adjustable()||it.lo==it.hi)})
            val ord=t.phases.mapNotNull{it.ordinal};require(ord.zipWithNext().all{(a,d)->a<d}&&ord.all{it in 1..c.totalOrdinals}&&t.phases.all{it.ordinal==null||it.kind==C.Kind.SPECIAL_BREAK})
            val w=b(c.seconds)-sum(t.phases.filter{!it.pose()}.map{it.lo})
            if(w.signum()>=0){
                val n=t.phases.count{it.adjustable()};val stratum=Stratum(n,w.toLong())
                if(profileWinners){
                    val rw=w-sum(t.phases.filter{it.pose()&&!it.adjustable()}.map{it.lo})
                    if(rw.signum()>=0)for(targets in canonicalProfiles(n,rw.toLong()).map{it.targets}.distinct()){
                        if(targets.all{it>=b(60)&&it<=b(c.seconds)})
                            groups.getOrPut(Triple(stratum,t.key,targets)){mutableListOf()}.add(t)
                    }
                }else groups.getOrPut(Triple(stratum,if(topologyWinners)t.key else null,null)){mutableListOf()}.add(t)
            }
        }
        var nodes=0L;var limited=false
        fun step():Boolean{if(nodes>=c.budget){limited=true;return false};nodes++;return true}
        val points=mutableListOf<Point>()
        val ordered=groups.entries.sortedWith(compareBy({it.key.first.count},{it.key.first.work},{it.key.second},{it.key.third?.joinToString(",")}))
        // For exact zero-loss profiles each adjustable regular duration is
        // fixed, each other phase is already fixed (validated above).
        // With no band/clock/stabilization there is no interval to optimize.
        // Check the same singleton network, scope, canonical tuple and
        // comparator directly; preserve group ordering and search charges.
        if(directExact){
            for((key,topologies) in ordered){
                val stratum=key.first;val scale=b(c.scoreScale)
                val tw=b(c.netBefore)+b(stratum.work)*scale;require(tw.signum()>=0)
                val tg=b(c.grossTotal)*B.TWO;val f=b(c.totalOrdinals.toLong()+1)
                var best:Plan?=null
                fun cmp(a:Score,d:Score):Int{
                    val m=compareValuesBy(a,d,{it.loss},{it.single},{it.tail})
                    val p=compareValuesBy(a,d,{it.net},{it.joint})
                    val first=if(c.policy==Policy.PLACEMENT){if(p!=0)p else m}else if(m!=0)m else p
                    return if(first!=0)first else a.shift.compareTo(d.shift)
                }
                for(t in topologies){
                    val p=t.phases
                    val rw=b(stratum.work)-sum(p.filter{it.pose()&&!it.adjustable()}.map{it.lo})
                    if(rw.signum()<0)continue
                    val regular=p.indices.filter{p[it].adjustable()}
                    val poses=p.indices.filter{p[it].pose()}
                    val allProfiles=canonicalProfiles(regular.size,rw.toLong())
                    // The canonical zero-loss tuple is the best tuple among
                    // profiles with exactly these durations; all other
                    // profiles have strictly positive loss.
                    val canonical=tupleCache.getOrPut(regular.size to rw.toLong()){
                        (if(fixedArithmetic)byTargets(regular.size,rw.toLong())else allProfiles.groupBy{it.targets}).mapValues{(_,same)->same.minWithOrNull(compareBy({it.single},{it.tail}))!!}
                    }
                    val baseCaps=when(risk){Risk.SAFE->emptyMap();Risk.NO_INCREASE->oldRisk;Risk.ANY->poses.associate{p[it].id to c.seconds}}
                    val caps=if(exactScope==null)baseCaps else poses.associate{i->
                        val id=p[i].id;id to minOf(baseCaps[id]?:0L,exactScope.cap(id,oldRisk,approvedRisk))
                    }
                    if(exactScope!=null&&!exactScope.requiredIds.all{id->p.any{it.id==id}})continue
                    val low=p.map{maxOf(it.lo,exactScope?.duration(it.id)?:it.lo)}
                    val high=p.map{minOf(it.hi,c.seconds,exactScope?.duration(it.id)?:c.seconds)}
                    if(low.indices.any{low[it]>high[it]})continue
                    // An already fixed exact vector is an index key, not
                    // a new search over unrelated nominal-prefix profiles.
                    // Keep all duplicate tuples in original order to retain
                    // the old exact score, tie behaviour and node charges.
                    val selectedProfiles=if(fixedArithmetic&&key.third!=null)
                        byTargets(regular.size,rw.toLong())[key.third].orEmpty() else allProfiles
                    for(profile in selectedProfiles){
                        if(key.third!=null&&profile.targets!=key.third)continue
                        if(profile.targets.any{it<b(60)||it>b(c.seconds)})continue
                        val d=low.toMutableList()
                        for((j,i) in regular.withIndex())d[i]=profile.targets[j].toLong()
                        if(d.indices.any{d[it]<low[it]||d[it]>high[it]})continue
                        if(!step())return Result("SEARCH_LIMIT",points,nodes)
                        if(sum(d)!=b(c.seconds))continue
                        if(FixedPrefixFeasibility35.solve(p,d,stratum.work,caps,emptyMap(),exactScope?.requiredRisk?:emptyMap())==null)continue
                        val preferred=canonical.getValue(profile.targets)
                        if(profile.single!=preferred.single||profile.tail!=preferred.tail)continue
                        var pose=z;var time=z;var net=z;var gross=z;var shift=z
                        val scored=p.count{it.ordinal!=null}
                        for(i in p.indices){
                            val phase=p[i];val dur=b(d[i])*scale
                            if(phase.ordinal!=null){
                                val ord=b(phase.ordinal.toLong())
                                net+=((b(c.netBefore)+pose)*f-tw*ord).abs()
                                gross+=((b(c.grossBefore)*B.TWO+time*B.TWO+dur)*f-tg*ord).abs()
                                if(scored==1&&c.forecast!=null)shift=(b(c.grossBefore)+time-b(c.forecast)).abs()
                            }
                            if(phase.pose())pose+=dur
                            time+=dur
                        }
                        val s=Score(z,profile.single,profile.tail,net,gross,net*tg+gross*tw,shift)
                        val old=best
                        if(old!=null&&cmp(s,old.score)>0)continue
                        val phases=p.indices.map{i->C.Phase(p[i].id,p[i].kind,d[i],p[i].source,p[i].genuine)}
                        if(structure!=Structure.ANY){
                            val rs=C.relations(phases,c.nominal)
                            if(structure==Structure.CLEAN&&rs.isNotEmpty()||structure==Structure.RETAINED&&rs.values.any{oldRelations[it.key]!=it})continue
                        }
                        val plan=Plan(t.key,phases,s,C.compare(before,phases,c.nominal,approvedRisk,approvedRelations))
                        if(exactScope?.matches(plan)==false)continue
                        val lex=poses.joinToString(","){d[it].toString()}
                        val oldLex=old?.phases?.filter{it.kind==C.Kind.POSE}?.joinToString(","){it.seconds.toString()}
                        if(old==null||cmp(s,old.score)<0||cmp(s,old.score)==0&&(lex<oldLex!!||lex==oldLex&&t.key<old.topology))best=plan
                    }
                }
                points+=Point(stratum,if(best==null)"NO_WITNESS_IN_TIER" else "OPTIMAL",best)
            }
            return Result("COMPLETE",points,nodes)
        }
        for((key,topologies) in ordered) {
            val stratum=key.first
            if(clockAudit!=null&&stratum!=clockAudit.selected)continue
            val scale=b(c.scoreScale);val tw=b(c.netBefore)+b(stratum.work)*scale;require(tw.signum()>=0);val tg=b(c.grossTotal)*B.TWO;val f=b(c.totalOrdinals.toLong()+1)
            val nd=tw*f;val gd=tg*f;val jd=tw*tg*f
            fun search(policy:Policy,anchorPlan:Plan?,stable:Stabilizing?=null):Plan?{
                var best:Plan?=null
                fun place(s:Score)=if(c.runtime)s.net else s.gross
                fun cmp(a:Score,d:Score):Int{
                    val m=compareValuesBy(a,d,{it.loss},{it.single},{it.tail});val p=compareValuesBy(a,d,{place(it)},{it.joint})
                    if(stable!=null){
                        if(m!=0)return m
                        val v=if(stable.rank==StableRank.JOINT)compareValuesBy(a,d,{it.joint},{place(it)},{it.shift})
                            else compareValuesBy(a,d,{it.shift},{it.joint},{place(it)})
                        return v
                    }
                    val first=if(policy==Policy.PLACEMENT){if(p!=0)p else m}else if(m!=0)m else p
                    return if(first!=0)first else a.shift.compareTo(d.shift)
                }
                val limits=mutableListOf<B?>(null,null,null)
                val exact=mutableListOf<B?>(null,null,null)
                // Keep each original affine cap, not just its minimum.
                val projectedCaps=mutableListOf<Triple<Int,B,B>>()
                // Reference gross difference is exact on the certified affine interval.
                // Candidate decrease in the inward direction is at most 2*f*N*d.
                fun grossChange(ref:Plan):B {
                    val audit=clockAudit?:return z
                    val span=b(audit.spanMs)
                    val t=topologies.single{it.key==ref.topology}
                    var prefix=z;var change=z
                    for(i in t.phases.indices){
                        val phase=t.phases[i];val ord=phase.ordinal
                        if(ord!=null){
                            val signed=(b(c.grossBefore)*B.TWO+prefix*scale*B.TWO+b(phase.lo)*scale)*f-tg*b(ord.toLong())
                            change+=(signed+b(audit.direction.toLong())*span*B.TWO*f).abs()-signed.abs()
                        }
                        prefix+=b(ref.phases[i].seconds)
                    }
                    return change
                }
                fun constrain(i:Int,v:B,ref:Plan){
                    exact[i]=exact[i]?.let{minOf(it,v)}?:v
                    val audit=clockAudit
                    val maxChange=if(audit==null)z else b(2)*f*b(c.totalOrdinals.toLong())*b(audit.spanMs)
                    val change=if(audit!=null&&audit.direction!=0)grossChange(ref)else z
                    val grossMargin=if(audit?.direction==0)maxChange*B.TWO else (maxChange+change).max(z)
                    val margin=when(i){1->grossMargin;2->grossMargin*tw;else->z}
                    if(audit!=null&&audit.project&&audit.direction!=0)
                        projectedCaps+=Triple(i,v,when(i){1->change;2->change*tw;else->z})
                    val expanded=v+margin
                    limits[i]=limits[i]?.let{minOf(it,expanded)}?:expanded
                }
                if(anchorPlan!=null){val anchor=anchorPlan.score;constrain(0,anchor.net+b(c.band.toLong())*nd/b(100),anchorPlan);constrain(1,anchor.gross+b(c.band.toLong())*gd/b(100),anchorPlan);constrain(2,anchor.joint+b(c.band.toLong())*jd/b(100),anchorPlan)}
                if(stable?.rank==StableRank.SHIFT){constrain(0,stable.raw.score.net+b(4)*nd/b(100),stable.raw);constrain(1,stable.raw.score.gross+b(4)*gd/b(100),stable.raw);stable.bestJoint?.let{constrain(2,it.score.joint+b(8)*jd/b(100),it)}}
                val exactLimits=exact.toList()
                fun band(s:Score)=listOf(s.net,s.gross,s.joint).indices.all{i->limits[i]?.let{listOf(s.net,s.gross,s.joint)[i]<=it}?:true}
                fun distance(l:B,h:B)=if(l.signum()>0)l else if(h.signum()<0)-h else z
                for(t in topologies){
                    val p=t.phases;val regular=p.indices.filter{p[it].adjustable()};val poses=p.indices.filter{p[it].pose()}
                    val rw=b(stratum.work)-sum(p.filter{it.pose()&&!it.adjustable()}.map{it.lo});if(rw.signum()<0)continue
                    // Exact congruences are enforced inside optimization, not
                    // via rounding the selected witness. PrefixFlow remains a
                    // relaxation with a proven lower bound. A non-grid winner
                    // partitions the box at its adjacent grid values.
                    val grid=if(c.editorMinuteGrid)regular.associateWith{i->if(i==regular.last())rw.mod(b(60)).toLong() else 0L}else emptyMap()
                    fun gridFloor(v:Long,residue:Long)=v-Math.floorMod(v-residue,60L)
                    fun gridCeil(v:Long,residue:Long)=v+Math.floorMod(residue-v,60L)
                    fun offGrid(d:List<Long>)=grid.keys.firstOrNull{i->Math.floorMod(d[i]-grid.getValue(i),60L)!=0L}
                    val baseCaps=when(risk){Risk.SAFE->emptyMap();Risk.NO_INCREASE->oldRisk;Risk.ANY->poses.associate{p[it].id to c.seconds}}
                    val scopedCaps=if(exactScope==null)baseCaps else poses.associate { i ->
                        val id=p[i].id
                        id to minOf(baseCaps[id]?:0L,exactScope.cap(id,oldRisk,approvedRisk))
                    }
                    if(exactScope!=null&&!exactScope.requiredIds.all{ id->p.any{it.id==id} })continue
                    val caps=if(stable==null)scopedCaps else {val reference=C.exposure(stable.raw.phases);poses.associate{val id=p[it].id;id to minOf(scopedCaps[id]?:0L,reference[id]?:0L)}}
                    val offsets=mutableListOf<B>();var rest=z;for(x in p){offsets+=rest;if(!x.pose())rest+=b(x.lo)}
                    val scored=p.indices.filter{p[it].ordinal!=null}
                    fun score(profile:Profile,lo:List<Long>,hi:List<Long>):Score{
                        val clipped=regular.indices.map{j->val i=regular[j];profile.targets[j].coerceIn(b(lo[i]),b(hi[i]))}
                        val loss=regular.indices.fold(z){a,j->a+(clipped[j]-profile.targets[j]).abs()}+(rw-clipped.fold(z,B::add)).abs()
                        val low=Array(p.size+1){z};val high=Array(p.size+1){z}
                        for(i in p.indices){low[i+1]=low[i]+if(p[i].pose())b(lo[i]) else z;high[i+1]=high[i]+if(p[i].pose())b(hi[i]) else z}
                        var net=z;var gross=z;var shift=z
                        for(i in scored){val l=maxOf(low[i],b(stratum.work)-(high.last()-high[i]));val h=minOf(high[i],b(stratum.work)-(low.last()-low[i]));val ord=b(p[i].ordinal!!.toLong());val offset=b(c.grossBefore)+offsets[i]*scale
                            net+=distance((b(c.netBefore)+l*scale)*f-tw*ord,(b(c.netBefore)+h*scale)*f-tw*ord)
                            gross+=distance(((offset+l*scale)*B.TWO+b(p[i].lo)*scale)*f-tg*ord,((offset+h*scale)*B.TWO+b(p[i].lo)*scale)*f-tg*ord)
                            if(scored.size==1&&c.forecast!=null)shift=distance(offset+l*scale-b(c.forecast),offset+h*scale-b(c.forecast))
                        }
                        return Score(loss,profile.single,profile.tail,net,gross,net*tg+gross*tw,shift)
                    }
                    // Exact projection at a complete witness. Widened bounds still
                    // prune boxes, but a witness must satisfy all caps at ONE integer
                    // millisecond in the interval. No enumeration of time samples.
                    fun projected(profile:Profile,d:List<Long>):Boolean {
                        val s=score(profile,d,d)
                        if(!band(s))return false
                        if(projectedCaps.isEmpty())return true
                        val audit=clockAudit!!;val span=b(audit.spanMs)
                        var prefix=z;var change=z
                        for(i in p.indices){
                            val ord=p[i].ordinal
                            if(ord!=null){
                                val signed=(b(c.grossBefore)*B.TWO+prefix*scale*B.TWO+b(p[i].lo)*scale)*f-tg*b(ord.toLong())
                                change+=(signed+b(audit.direction.toLong())*span*B.TWO*f).abs()-signed.abs()
                            }
                            prefix+=b(d[i])
                        }
                        var first=z;var last=span
                        val scores=listOf(s.net,s.gross,s.joint)
                        for((i,limit,refChange) in projectedCaps){
                            val gap=scores[i]-limit
                            if(span==z){if(gap>z)return false;continue}
                            val diff=when(i){1->change;2->change*tw;else->z}-refChange
                            val qr=diff.divideAndRemainder(span);check(qr[1]==z)
                            val slope=qr[0]
                            when(slope.signum()){
                                0->if(gap>z)return false
                                1->last=minOf(last,floor(-gap,slope))
                                -1->first=maxOf(first,-floor(-gap,-slope))
                            }
                            if(first>last)return false
                        }
                        return true
                    }
                    // Exact lexicographic scalarization with proven variation bounds.
                    val W=b(stratum.work)
                    val sv=W*scale;val nv=f*sv*b(scored.size.toLong());val gv=nv*B.TWO;val jv=nv*tg+gv*tw
                    val jointWeight=sv+B.ONE
                    val primaryWeight=jointWeight*(jv+B.ONE)
                    val modeWeight=primaryWeight*((if(c.runtime)nv else gv)+B.ONE)
                    val plWeight=(sv+B.ONE)*(W*B.TWO+B.ONE)
                    val plPrimary=plWeight*(jv+B.ONE)
                    val independent=exactScope==null&&!c.editorMinuteGrid&&scored.isEmpty()&&structure==Structure.ANY&&IndependentAllocation.applies(p,poses)
                    fun flow(profile:Profile,lo:List<Long>,hi:List<Long>,prefix:Map<Int,LongRange>,tie:Int=-1,sign:Int=0):List<Long>?{
                        if(independent&&prefix.isEmpty()&&tie<0)return IndependentAllocation.solve(p,poses,regular,profile.targets,lo,hi,stratum.work,caps)
                        // Singleton duration box cannot benefit from min-cost flow:
                        // the one vector passes exactly the same network constraints.
                        // Scope, risk reports, projected bands and mode checks remain below.
                        if(FixedPrefixFeasibility35.enabled&&lo==hi)
                            return FixedPrefixFeasibility35.solve(p,lo,stratum.work,caps,prefix,exactScope?.requiredRisk?:emptyMap())
                        // Proven variation bounds: preserve mode tuple first, then
                        // joint/primary/shift or shift/joint/primary in stabilization.
                        val pv=if(c.runtime)nv else gv
                        val (modeW,primaryW,jointW,shiftW)=when(stable?.rank){
                            StableRank.JOINT->{val pw=sv+B.ONE;val jw=pw*(pv+B.ONE);listOf(jw*(jv+B.ONE),pw,jw,B.ONE)}
                            StableRank.SHIFT->{val jw=pv+B.ONE;val sw=jw*(jv+B.ONE);listOf(sw*(sv+B.ONE),B.ONE,jw,sw)}
                            null->listOf(if(policy==Policy.PLACEMENT)sv+B.ONE else modeWeight,if(policy==Policy.PLACEMENT)plPrimary else primaryWeight,if(policy==Policy.PLACEMENT)plWeight else jointWeight,B.ONE)
                        }
                        val pc=regular.indices.associate{j->regular[j] to listOf(PrefixFlow.Term(B.ONE,-profile.targets[j],modeW))}
                        val sc=scored.associateWith{i->val ord=b(p[i].ordinal!!.toLong());val off=b(c.grossBefore)+offsets[i]*scale
                            val terms=mutableListOf(PrefixFlow.Term(f*scale,b(c.netBefore)*f-tw*ord,jointW*tg+if(c.runtime)primaryW else z),
                                PrefixFlow.Term(f*B.TWO*scale,(off*B.TWO+b(p[i].lo)*scale)*f-tg*ord,jointW*tw+if(!c.runtime)primaryW else z))
                            if(scored.size==1&&c.forecast!=null)terms+=PrefixFlow.Term(scale,off-b(c.forecast),shiftW);terms.toList()}
                        return PrefixFlow.solve(p,lo,hi,stratum.work,caps,prefix,pc,sc,tie,sign,exactScope?.requiredRisk?:emptyMap())?.durations
                    }
                    // Optimal integral network-flow face projects to an integer interval.
                    fun lexical(a:Long,h:Long):Long{
                        var best=a;var scale=B.ONE
                        while(scale<=b(h)){
                            val q=(b(a)+scale-B.ONE)/scale*scale
                            if(q<=b(h)&&q.toString()<best.toString())best=q.toLong()
                            scale*=b(10)
                        };return best
                    }
                    fun canonical(profile:Profile,lo:List<Long>,hi:List<Long>,prefix:Map<Int,LongRange>,first:List<Long>):List<Long>{
                        val l=lo.toMutableList();val h=hi.toMutableList();var d=first
                        val optimum=score(profile,d,d)
                        if(independent&&prefix.isEmpty()||optimum.loss==z)return first
                        for(i in poses)if(l[i]!=h[i]){
                            val a=flow(profile,l,h,prefix,i,1)?:error("lost optimal face")
                            val v=flow(profile,l,h,prefix,i,-1)?:error("lost optimal face")
                            check(cmp(score(profile,a,a),optimum)==0&&cmp(score(profile,v,v),optimum)==0)
                            val pick=lexical(a[i],v[i]);l[i]=pick;h[i]=pick
                            d=when(pick){a[i]->a;v[i]->v;else->flow(profile,l,h,prefix)?:error("nonintegral projection")}
                            check(cmp(score(profile,d,d),optimum)==0)
                        };return d
                    }
                    // BAND limits are sums of convex absolute deviations of global prefixes.
                    // Project each sum constraint onto each prefix using independent minima
                    // of the other terms. This is necessary (exact for a single boundary).
                    fun narrow(lo:List<Long>,hi:List<Long>,old:Map<Int,LongRange>):Map<Int,LongRange>?{
                        if(limits.all{it==null})return old
                        val lower=Array(p.size+1){z};val upper=Array(p.size+1){z}
                        for(i in p.indices){lower[i+1]=lower[i]+if(p[i].pose())b(lo[i]) else z;upper[i+1]=upper[i]+if(p[i].pose())b(hi[i]) else z}
                        val rs=linkedMapOf<Int,LongRange>()
                        for(i in scored){val a=maxOf(lower[i],W-(upper.last()-upper[i]),b(old[i]?.first?:0));val h=minOf(upper[i],W-(lower.last()-lower[i]),b(old[i]?.last?:stratum.work));if(a>h)return null;rs[i]=a.toLong()..h.toLong()}
                        fun value(i:Int,x:Long,which:Int):B{
                            val ord=b(p[i].ordinal!!.toLong());val off=b(c.grossBefore)+offsets[i]*scale
                            val ne=((b(c.netBefore)+b(x)*scale)*f-tw*ord).abs();val ge=((off+b(x)*scale)*B.TWO*f+b(p[i].lo)*scale*f-tg*ord).abs()
                            return when(which){0->ne;1->ge;else->ne*tg+ge*tw}
                        }
                        fun minimum(i:Int,r:LongRange,k:Int):Long{
                            var a=r.first;var h=r.last
                            while(a<h){val m=a+(h-a)/2;if(value(i,m,k)<=value(i,m+1,k))h=m else a=m+1};return a
                        }
                        for(k in limits.indices){val limit=limits[k]?:continue
                            val mins=rs.mapValues{(i,r)->value(i,minimum(i,r,k),k)};val total=mins.values.fold(z,B::add)
                            if(total>limit)return null
                            for(i in scored){val r=rs.getValue(i);val m=minimum(i,r,k);val cap=limit-total+mins.getValue(i);if(value(i,m,k)>cap)return null
                                var a=r.first;var h=m
                                while(a<h){val q=a+(h-a)/2;if(value(i,q,k)<=cap)h=q else a=q+1};val left=a
                                a=m;h=r.last
                                while(a<h){val q=a+(h-a)/2+(h-a)%2;if(value(i,q,k)<=cap)a=q else h=q-1};rs[i]=left..a
                            }
                        }
                        return rs
                    }
                    val modeProfiles=canonicalProfiles(regular.size,rw.toLong())
                    // Exact changed relation amounts fix their endpoint durations.
                    // Any inconsistency makes only this topology incomparable.
                    val scopeLo=p.map{it.lo}.toMutableList();val scopeHi=p.map{minOf(it.hi,c.seconds)}.toMutableList()
                    if(exactScope!=null){
                        for(i in p.indices)exactScope.duration(p[i].id)?.let{d->
                            scopeLo[i]=maxOf(scopeLo[i],d);scopeHi[i]=minOf(scopeHi[i],d)
                        }
                        if(scopeLo.indices.any{scopeLo[it]>scopeHi[it]})continue
                    }
                    for(profile in modeProfiles){
                        if(key.third!=null&&profile.targets!=key.third)continue
                        val low=scopeLo.toMutableList();val high=scopeHi.toMutableList()
                        if(profileWinners||exactScope?.modeDeviation==false){
                            if(profile.targets.any{it<b(60)||it>b(c.seconds)})continue
                            for((j,i) in regular.withIndex()){
                                val d=profile.targets[j].toLong();low[i]=maxOf(low[i],d);high[i]=minOf(high[i],d)
                            }
                            if(low.indices.any{low[it]>high[it]})continue
                        }
                        val stack=ArrayDeque<Box>();stack.add(Box(low,high))
                        while(stack.isNotEmpty()){
                            if(!step())return null
                            val box=stack.removeLast();val lo=box.lo.toMutableList();val hi=box.hi.toMutableList()
                            if(lo.indices.any{lo[it]>hi[it]})continue
                            val lsum=sum(lo);val hsum=sum(hi);val total=b(c.seconds)
                            if(total<lsum||total>hsum)continue
                            for(i in poses){val l=maxOf(b(lo[i]),total-hsum+b(hi[i]));val h=minOf(b(hi[i]),total-lsum+b(lo[i]));lo[i]=l.toLong();hi[i]=h.toLong()}
                            for((i,residue) in grid){lo[i]=gridCeil(lo[i],residue);hi[i]=gridFloor(hi[i],residue)}
                            if(lo.indices.any{lo[it]>hi[it]}||total<sum(lo)||total>sum(hi))continue
                            if(structure!=Structure.ANY){
                                var impossible=false
                                for(i in p.indices.filter{p[it].regular()})if(hi[i]<c.nominal)for(j in i+1 until p.size){
                                    val type=when{p[j].kind==C.Kind.SPECIAL_BREAK&&p[j].genuine->'A';p[j].regular()&&lo[j]>=c.nominal->'B';else->null}?:continue
                                    val previous=oldRelations[C.Key(type,p[i].id,p[j].id)]
                                    if(structure==Structure.CLEAN||previous==null||previous.shortSeconds !in lo[i]..hi[i]||previous.laterSeconds !in lo[j]..hi[j])impossible=true
                                }
                                if(impossible)continue
                            }
                            // Feasibility (including per-ID prefix allowances) is inside the search.
                            val bound=score(profile,lo,hi);if(!band(bound)||best?.let{cmp(bound,it.score)>0}==true)continue
                            val prefix=narrow(lo,hi,box.prefix)?:continue
                            var d=flow(profile,lo,hi,prefix)?:continue
                            val exact=score(profile,d,d)
                            if(best?.let{cmp(exact,it.score)>0}==true)continue
                            fun splitGrid(v:List<Long>):Boolean{
                                val i=offGrid(v)?:return false
                                val residue=grid.getValue(i);val left=gridFloor(v[i],residue);val right=gridCeil(v[i],residue)
                                if(right<=hi[i])stack.add(Box(lo.toMutableList().also{it[i]=right},hi,prefix))
                                if(left>=lo[i])stack.add(Box(lo,hi.toMutableList().also{it[i]=left},prefix))
                                return true
                            }
                            if(splitGrid(d))continue
                            fun candidate(v:List<Long>)=p.indices.map{i->C.Phase(p[i].id,p[i].kind,v[i],p[i].source,p[i].genuine)}
                            fun scopePermits(v:List<Long>):Boolean{
                                val match=exactScope
                                if(match==null&&!profileWinners)return true
                                val phases=candidate(v)
                                val s=score(profile,v,v)
                                // A different profile cannot label an exactly
                                // honored ending as a mode deviation. Canonical
                                // mode tuple is placement-independent for a fixed timeline.
                                val mode=modeProfiles.map{score(it,v,v)}.minWithOrNull(compareBy({it.loss},{it.single},{it.tail}))!!
                                if(listOf(s.loss,s.single,s.tail)!=listOf(mode.loss,mode.single,mode.tail))return false
                                return match?.matches(Plan(t.key,phases,s,C.compare(before,phases,c.nominal,approvedRisk,approvedRelations)))?:true
                            }
                            fun permitted(v:List<Long>):Boolean{
                                val rs=C.relations(candidate(v),c.nominal)
                                return projected(profile,v)&&scopePermits(v)&&when(structure){Structure.CLEAN->rs.isEmpty();Structure.RETAINED->rs.values.all{oldRelations[it.key]==it};Structure.ANY->true}
                            }
                            var closed=false
                            if(permitted(d)){
                                d=canonical(profile,lo,hi,prefix,d)
                                if(splitGrid(d))continue
                                closed=permitted(d)
                            }
                            val candidate=p.indices.map{i->C.Phase(p[i].id,p[i].kind,d[i],p[i].source,p[i].genuine)}
                            val relations=C.relations(candidate,c.nominal)
                            val ok=when(structure){Structure.CLEAN->relations.isEmpty();Structure.RETAINED->relations.values.all{oldRelations[it.key]==it};Structure.ANY->true}
                            if(ok){val s=score(profile,d,d);val old=best
                                val lex=poses.joinToString(","){d[it].toString()};val oldLex=old?.phases?.filter{it.kind==C.Kind.POSE}?.joinToString(","){it.seconds.toString()}
                                if(projected(profile,d)&&scopePermits(d)&&(old==null||cmp(s,old.score)<0||cmp(s,old.score)==0&&(lex<oldLex!!||lex==oldLex&&t.key<old.topology)))best=Plan(t.key,candidate,s,C.compare(before,candidate,c.nominal,approvedRisk,approvedRelations))
                            }
                            if(closed)continue
                            if(!projected(profile,d)){
                                val i=prefix.keys.maxByOrNull{prefix.getValue(it).last-prefix.getValue(it).first}?:continue
                                val r=prefix.getValue(i);if(r.first==r.last)continue
                                val mid=r.first+(r.last-r.first)/2
                                stack.add(Box(lo,hi,prefix+(i to (mid+1..r.last))))
                                stack.add(Box(lo,hi,prefix+(i to (r.first..mid))))
                                continue
                            }
                            // A disallowed witness does not discard the box; split until proof or singleton.
                            val i=poses.maxByOrNull{hi[it]-lo[it]}?:-1;if(i<0||hi[i]==lo[i])continue
                            val mid=lo[i]+(hi[i]-lo[i])/2;val left=Box(lo,hi.toMutableList().also{it[i]=mid},prefix);val right=Box(lo.toMutableList().also{it[i]=mid+1},hi,prefix)
                            val j=regular.indexOf(i);val target=if(j>=0)profile.targets[j] else b(d[i]);if(target<=b(mid)){stack.add(right);stack.add(left)}else{stack.add(left);stack.add(right)}
                        }
                    }
                }
                if(clockAudit!=null){
                    best?.let{p->if(listOf(p.score.net,p.score.gross,p.score.joint).indices.any{i->exactLimits[i]?.let{listOf(p.score.net,p.score.gross,p.score.joint)[i]>it}?:false})clockAudit.valid=false}
                    clockAudit.record(best)
                }
                return best
            }
            val anchor=if(c.policy==Policy.BAND)search(Policy.PLACEMENT,null)else null
            val raw=if(limited||c.policy==Policy.BAND&&anchor==null)null else search(c.policy,anchor)
            var plan=raw
            val oldSpecial=before.filter{it.kind==C.Kind.SPECIAL_BREAK}.singleOrNull()
            val eligible=c.stabilizeSingle&&c.runtime&&c.policy!=Policy.PLACEMENT&&c.forecast!=null&&c.totalOrdinals==1&&tw.signum()>0&&oldSpecial?.genuine==true&&oldSpecial.planned&&topologies.all{t->
                val s=t.phases.filter{it.kind==C.Kind.SPECIAL_BREAK}.singleOrNull();s?.genuine==true&&s.ordinal==1&&s.id==oldSpecial.id
            }
            // Exact inclusive D169 trigger in seconds; no rounded-down 80% threshold.
            val triggered=!limited&&eligible&&raw!=null&&raw.score.shift*b(5)>=minOf(b(6000),b(c.nominal)*b(4))*scale
            clockAudit?.flags?.addAll(listOf(eligible,triggered))
            if(triggered&&raw!=null){
                val joint=search(c.policy,anchor,Stabilizing(raw,StableRank.JOINT))
                if(!limited&&joint!=null){
                    val stable=search(c.policy,anchor,Stabilizing(raw,StableRank.SHIFT,joint))
                    // Same mode quality; strictly reduce forecast movement; no risk increase vs raw.
                    if(stable!=null&&listOf(stable.score.loss,stable.score.single,stable.score.tail)==listOf(raw.score.loss,raw.score.single,raw.score.tail)&&stable.score.shift<raw.score.shift)plan=stable
                }
            }
            clockAudit?.flags?.add(plan!=raw)
            if(limited)return Result("SEARCH_LIMIT",points,nodes)
            points+=Point(stratum,if(plan==null)"NO_WITNESS_IN_TIER" else "OPTIMAL",plan)
        }
        return Result("COMPLETE",points,nodes)
    }
}

