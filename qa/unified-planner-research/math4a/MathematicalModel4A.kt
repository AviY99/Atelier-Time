package atelier.research.math4a

import java.math.BigInteger as Z

/**
 * Direct mathematical quantities in §§1–6 of the approved 4A document.
 * This source is independent of every version of the native planner.
 * Time is integral seconds; balance uses the specified exact scale.
 * No product input is accepted or authorized by a numeric score.
 */
internal object MathematicalModel4A {
    fun z(x:Long)=Z.valueOf(x)
    fun z(x:Int)=z(x.toLong())
    val zero=Z.ZERO
    val one=Z.ONE
    fun floor(x:Z,d:Z):Z {
        require(d>zero)
        val(v,r)=x.divideAndRemainder(d)
        return if(r<zero)v-one else v
    }
    enum class Ending { EVEN, REMAINDER, CUSTOM }
    data class Special(val id:String,val seconds:Long,val genuine:Boolean,val ordinal:Int?=null,
        val allowedSlots:Set<Int>?=null)
    data class Budget(val remaining:Long,val fixed:Long,val nominal:Long,val ordinary:Long,
        val leadingRest:Boolean,val specials:List<Special>){
        init{
            require(remaining>=fixed&&fixed>=0&&nominal>=60&&ordinary>0)
            require(specials.all{it.seconds>0&&it.id.isNotEmpty()})
            require(specials.map{it.id}.distinct().size==specials.size)
            require(specials.all{it.genuine||it.allowedSlots!=null})
        }
        val T=z(remaining)-z(fixed)
        val lead=if(leadingRest)1 else 0
        val C=T+z(ordinary)*z(1-lead)-specials.fold(zero){s,v->s+z(v.seconds)-z(ordinary)}
        val N=floor(C,z(ordinary)+z(60)).max(zero).intValueExact()
        fun W(n:Int)=C-z(ordinary)*z(n)
    }
    data class EndingRule(val mode:Ending,val grid:Long=1,val num:Long=1,val den:Long=2,val customFirst:Long?=null){
        init{require(grid>0&&den>0&&num in 1 until den&& (customFirst==null||customFirst>=60))}
    }
    /** §3.2. Group formula: no individual profile list is needed to score. */
    data class Profile(val n:Int,val k:Int,val t:Int,val W:Z,val P:Z,val mode:Ending,
        val a:Z,val r:Z,val epsilon:Z,val grid:Z,val firstCustom:Z=zero){
        fun Q(j:Int):Z {
            require(j in 0..n)
            val h=(j-k).coerceAtLeast(0)
            return when(mode){
                Ending.EVEN->P*z(minOf(j,k))+a*z(h)+grid*(z(h)-z(t)+r).max(zero)+if(h==t)epsilon else zero
                Ending.REMAINDER->P*z(minOf(j,k))+if(j==n)W-P*z(k) else zero
                Ending.CUSTOM->if(n==1){if(j==1)W else zero}
                    else P*z(minOf(j,k))+(if(j>=n-1)firstCustom else zero)+(if(j==n)W-P*z(k)-firstCustom else zero)
            }
        }
        fun duration(j:Int)=Q(j)-Q(j-1)
        fun numerator(protected:Z=zero):Z {
            val R=W-P*z(k)
            return protected+P.pow(4)*z(k)+when(mode){
                Ending.EVEN->{
                    val L=if(r>zero)a+grid else a
                    (z(t)-r)*utilityNumerator(P,a)+r*utilityNumerator(P,a+grid)+
                        utilityNumerator(P,L+epsilon)-utilityNumerator(P,L)
                }
                Ending.REMAINDER->utilityNumerator(P,R)
                Ending.CUSTOM->if(n==1)utilityNumerator(P,W)
                    else utilityNumerator(P,firstCustom)+utilityNumerator(P,R-firstCustom)
            }
        }
    }
    fun profile(b:Budget,e:EndingRule,n:Int,t:Int):Profile {
        require(n in 1..b.N)
        val p=z(b.nominal);val w=b.W(n)
        val k=when(e.mode){Ending.EVEN->{require(t in 1..n);n-t};Ending.REMAINDER->n-1;Ending.CUSTOM->maxOf(0,n-2)}
        val tail=n-k;val R=w-p*z(k);val g=z(e.grid)
        val a=g*floor(R,g*z(tail));val r=floor(R-z(tail)*a,g);val eps=R-z(tail)*a-r*g
        val first=e.customFirst?.let(::z)?:floor(z(e.num)*R+z(e.den/2),z(e.den))
        return Profile(n,k,tail,w,p,e.mode,a,r,eps,g,first)
    }
    /** §4, not an eligibility filter. */
    fun utilityNumerator(P:Z,d:Z):Z{
        val q=(P-(d-P).abs()).max(zero)
        return q.pow(3)*(z(4)*P-z(3)*q)
    }
    data class Ratio(val n:Z,val d:Z):Comparable<Ratio>{
        init{require(d>zero)}
        override fun compareTo(other:Ratio)=(n*other.d).compareTo(other.n*d)
        operator fun plus(other:Ratio)=Ratio(n*other.d+other.n*d,d*other.d)
        fun encode(Dmax:Z):Z{require(Dmax>=d);return floor((Dmax.pow(2)+one)*n,d)}
    }
    data class Balance(val net:Ratio,val gross:Ratio){val joint get()=net+gross}
    data class Coordinates(val scale:Long,val eta:Long,val gamma:Long,val grossLength:Long,
        val headWork:Long,val headTime:Long,val allWork:Long,val originalOrdinals:Int){
        init{require(scale>0&&grossLength>0&&originalOrdinals>=0)}
    }
    /** §5. F(j) supplied as a protected constant, not re-estimated. */
    fun location(b:Budget,p:Profile,c:Coordinates,i:Int,j:Int,correction:Long=0):Balance{
        val sp=b.specials[i];val ord=z(requireNotNull(sp.ordinal));val s=z(c.scale);val M=z(c.originalOrdinals+1)
        val premium=b.specials.take(i).fold(zero){v,h->v+z(h.seconds)-z(b.ordinary)}
        val L=z(c.headWork)+p.Q(j)
        val A=z(c.headTime)+p.Q(j)+z(b.ordinary)*z(j-1+b.lead)+premium+z(correction)
        val DN=z(c.eta)+s*z(c.allWork);val DG=z(2)*z(c.grossLength)
        return Balance(Ratio(((z(c.eta)+s*L)*M-DN*ord).abs(),DN*M),
            Ratio(((z(2)*z(c.gamma)+z(2)*s*A+s*z(sp.seconds))*M-DG*ord).abs(),DG*M))
    }
    fun relationA(d:Long,P:Long,h:Int,j:Int,genuine:Boolean)=d<P&&h<=j&&genuine
    fun relationB(d:Long,later:Long,P:Long,h:Int,v:Int)=h<v&&d<P&&later>=P
    fun exposure(work:Z)= (work-z(1500)).max(zero)
    fun cap(previous:Z,approved:Z)=previous.min(approved)
    enum class PhaseKind { POSE, ORDINARY_REST, SPECIAL, OTHER }
    data class Fragment(val kind:PhaseKind,val seconds:Long,val observed:Boolean=true)
    /** §6.3: unknown time neither increments work nor resets it. */
    fun observedWork(history:List<Fragment>):Z=history.fold(zero){w,p->
        require(p.seconds>=0)
        if(!p.observed)w else when(p.kind){
            PhaseKind.POSE->w+z(p.seconds)
            PhaseKind.ORDINARY_REST,PhaseKind.SPECIAL->if(p.seconds>=300)zero else w
            else->w
        }
    }
    fun replay(history:List<Fragment>,target:Fragment)=if(target.kind==PhaseKind.POSE)exposure(observedWork(history)+z(target.seconds))else zero
    /** Reentry future includes the complete replay and the complete fresh attempt. */
    fun reentry(history:List<Fragment>,futureThroughReentry:List<Fragment>)=
        exposure(futureThroughReentry.fold(observedWork(history)){w,p->
            when(p.kind){
                PhaseKind.POSE->w+z(p.seconds)
                PhaseKind.ORDINARY_REST,PhaseKind.SPECIAL->if(p.seconds>=300)zero else w
                else->w
            }
        })
}
