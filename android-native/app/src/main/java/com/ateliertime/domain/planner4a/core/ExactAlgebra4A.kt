package atelier.research.math4a

import java.math.BigInteger

/**
 * Mathematical model §8.5. Each node represents f0+x_i(f1-f0), in the
 * ring Z[x]/(x_i^2-x_i). Arithmetic predicates are exact bit vectors of
 * these polynomials. No domain values, truth tables or plans are generated.
 */
internal class ExactAlgebra4A(val bound: Int, reference: Boolean = false, structuralBits:Int=0, fixedCount:Int?=null) {
    private val length=BigInteger.valueOf(bound.toLong()).bitLength()
    private val variables=Math.addExact(length*(if(reference)2 else 1),structuralBits)
    val variableCount get()=variables
    private data class Node(val i:Int,val lo:Int,val hi:Int)
    private val nodes=mutableListOf(Node(variables,0,0),Node(variables,1,1))
    private val unique=HashMap<Node,Int>()
    private data class Op(val kind:Int,val a:Int,val b:Int)
    private val computed=HashMap<Op,Int>()
    private val integrals=HashMap<Int,BigInteger>()
    val no=0
    val yes=1
    init {require(bound>=0&&structuralBits>=0&&(fixedCount==null||fixedCount in 0..bound))}
    private fun node(i:Int,lo:Int,hi:Int):Int =
        if(lo==hi)lo else unique.getOrPut(Node(i,lo,hi)){nodes.add(Node(i,lo,hi));nodes.lastIndex}
    fun truth(v:Boolean)=if(v)yes else no
    private fun operation(kind:Int,x:Int,y:Int):Int {
        val a=minOf(x,y);val b=maxOf(x,y)
        when(kind){
            0->{if(a==no||a==b)return a;if(a==yes)return b}
            1->{if(a==yes||a==b)return a;if(a==no)return b}
            2->{if(a==no)return b;if(a==b)return no}
        }
        return computed.getOrPut(Op(kind,a,b)){
            val l=nodes[a];val r=nodes[b];val i=minOf(l.i,r.i)
            node(i,operation(kind,if(l.i==i)l.lo else a,if(r.i==i)r.lo else b),
                operation(kind,if(l.i==i)l.hi else a,if(r.i==i)r.hi else b))
        }
    }
    fun and(x:Int,y:Int)=operation(0,x,y)
    fun or(x:Int,y:Int)=operation(1,x,y)
    fun xor(x:Int,y:Int)=operation(2,x,y)
    fun not(x:Int)=xor(x,yes)
    fun all(xs:Iterable<Int>)=xs.fold(yes,::and)
    fun any(xs:Iterable<Int>)=xs.fold(no,::or)
    fun ifThen(g:Int,x:Int,y:Int)=when{g==yes->x;g==no->y;x==y->x;else->or(and(g,x),and(not(g),y))}
    inner class Integer internal constructor(internal val bits:List<Int>){
        val sign get()=bits.last()
        /** Exact substitution whenever the integer is already known. */
        fun constantValue():BigInteger? {
            if(bits.any{it!=no&&it!=yes})return null
            return bits.indices.fold(BigInteger.ZERO){v,i->if(bits[i]==no)v else if(i==bits.lastIndex)v-BigInteger.ONE.shiftLeft(i) else v+BigInteger.ONE.shiftLeft(i)}
        }
        fun bit(i:Int)=bits.getOrElse(i){sign}
        operator fun plus(v:Integer):Integer {
            val c=constantValue();val d=v.constantValue()
            if(c!=null&&d!=null)return number(c+d)
            if(c==BigInteger.ZERO)return v
            if(d==BigInteger.ZERO)return this
            var carry=no
            return canonical(List(maxOf(bits.size,v.bits.size)+1){i->
                val p=bit(i);val q=v.bit(i);val x=xor(p,q)
                val z=xor(x,carry)
                carry=or(and(p,q),and(carry,x));z
            })
        }
        operator fun unaryMinus()=canonical(List(bits.size+1){not(bit(it))})+number(1)
        operator fun minus(v:Integer)=this+(-v)
        fun equal(v:Integer)=all((0 until maxOf(bits.size,v.bits.size)).map{not(xor(bit(it),v.bit(it)))})
        fun less(v:Integer):Int {
            var answer=no
            for(i in 0 until maxOf(bits.size,v.bits.size))answer=ifThen(xor(bit(i),v.bit(i)),v.bit(i),answer)
            return ifThen(xor(sign,v.sign),sign,answer)
        }
        fun atMost(v:Integer)=not(v.less(this))
        fun abs()=choose(sign,-this,this)
        fun min(v:Integer)=choose(atMost(v),this,v)
        fun max(v:Integer)=choose(atMost(v),v,this)
        operator fun times(v:Integer):Integer {
            val c=constantValue();val d=v.constantValue()
            if(c!=null&&d!=null)return number(c*d)
            if(c==BigInteger.ZERO||d==BigInteger.ZERO)return number(0)
            if(c==BigInteger.ONE)return v
            if(d==BigInteger.ONE)return this
            if(c==BigInteger.ONE.negate())return -v
            if(d==BigInteger.ONE.negate())return -this
            if(c!=null&&d==null)return v*this // multiplier is the constant
            val x=abs();val y=v.abs()
            var product=number(0)
            for(i in 0 until y.bits.lastIndex)
                product+=choose(y.bit(i),canonical(List(i){no}+x.bits),number(0))
            return choose(xor(sign,v.sign),-product,product)
        }
        /** floor division; the positive denominator is part of the domain.
         * Outside that domain a sentinel 1 keeps the bit expression total. */
        fun floorDiv(v:Integer):Integer {
            val cv=v.constantValue()?.max(BigInteger.ONE)
            val c=constantValue()
            if(cv==BigInteger.ONE)return this
            if(c!=null&&cv!=null){
                val qr=c.divideAndRemainder(cv)
                return number(if(qr[1].signum()<0)qr[0]-BigInteger.ONE else qr[0])
            }
            if(c==BigInteger.ZERO)return number(0)
            val d=v.max(number(1));val x=abs()
            val q=MutableList(x.bits.size){no}
            var rem=number(0)
            for(i in x.bits.lastIndex-1 downTo 0){
                rem=canonical(listOf(x.bit(i))+rem.bits)
                val enough=d.atMost(rem)
                q[i]=enough;rem=choose(enough,rem-d,rem)
            }
            val value=canonical(q)
            return choose(sign,-value-flag(not(rem.equal(number(0)))),value)
        }
        fun mod(v:Integer)=this-floorDiv(v)*v
        fun msb()=bits.dropLast(1).reversed()
    }
    /**
     * Exact don't-care restriction: on the supplied care predicate the
     * result agrees with the original node. Branches excluded by care
     * need no arithmetic representation. No candidate is chosen.
     */
    inner class Restriction(private val care:Int){
        private val memo=HashMap<Long,Int>()
        private fun apply(p:Int,c:Int):Int{
            if(c==no)return no
            if(p<=yes||c==yes)return p
            val key=(p.toLong() shl 32) or (c.toLong() and 0xffffffffL)
            return memo.getOrPut(key){
                val x=nodes[p];val y=nodes[c];val i=minOf(x.i,y.i)
                val pl=if(x.i==i)x.lo else p;val ph=if(x.i==i)x.hi else p
                val cl=if(y.i==i)y.lo else c;val ch=if(y.i==i)y.hi else c
                when{
                    cl==no->apply(ph,ch)
                    ch==no->apply(pl,cl)
                    else->node(i,apply(pl,cl),apply(ph,ch))
                }
            }
        }
        fun predicate(p:Int)=apply(p,care)
        fun integer(x:Integer)=canonical(x.bits.map(::predicate))
    }
    fun restrict(care:Int)=Restriction(care)

    /**
     * Compact exact integer arithmetic: a reduced, multi-terminal
     * decision DAG represents a whole signed integer function.
     * APPLY combines two such DAGs on shared coordinate cofactors.
     * Only terminal pairs perform BigInteger arithmetic. The result
     * is encoded back to the existing exact predicates; no enumeration
     * of schedules, count/tail pairs or placement vectors is performed.
     * Local tables are released when the operation returns.
     */
    private fun integerApply(left:Integer,right:Integer,op:(BigInteger,BigInteger)->BigInteger):Integer{
        data class NumericNode(val variable:Int,val lo:Int,val hi:Int,val value:BigInteger?)
        val graph=mutableListOf<NumericNode>()
        val unique=HashMap<NumericNode,Int>()
        fun intern(v:NumericNode)=unique.getOrPut(v){graph.add(v);graph.lastIndex}
        fun terminal(v:BigInteger)=intern(NumericNode(variables,0,0,v))
        fun fork(i:Int,l:Int,h:Int)=if(l==h)l else intern(NumericNode(i,l,h,null))
        val encoded=HashMap<List<Int>,Int>()
        fun trimmed(xs:List<Int>):List<Int>{
            var k=xs.size
            while(k>1&&xs[k-1]==xs[k-2])k--
            return xs.take(k)
        }
        fun encode(xs:List<Int>):Int=encoded.getOrPut(xs){
            val i=xs.minOf{nodes[it].i}
            if(i==variables){
                val v=xs.indices.fold(BigInteger.ZERO){v,j->
                    if(xs[j]==no)v else if(j==xs.lastIndex)v-BigInteger.ONE.shiftLeft(j) else v+BigInteger.ONE.shiftLeft(j)
                }
                terminal(v)
            }else{
                val lo=trimmed(xs.map{if(nodes[it].i==i)nodes[it].lo else it})
                val hi=trimmed(xs.map{if(nodes[it].i==i)nodes[it].hi else it})
                fork(i,encode(lo),encode(hi))
            }
        }
        val applied=HashMap<Long,Int>()
        fun apply(x:Int,y:Int):Int{
            val key=(x.toLong() shl 32) or (y.toLong() and 0xffffffffL)
            return applied.getOrPut(key){
                val l=graph[x];val r=graph[y]
                if(l.value!=null&&r.value!=null)terminal(op(l.value,r.value))
                else{
                    val i=minOf(l.variable,r.variable)
                    val lo=apply(if(l.variable==i)l.lo else x,if(r.variable==i)r.lo else y)
                    val hi=apply(if(l.variable==i)l.hi else x,if(r.variable==i)r.hi else y)
                    fork(i,lo,hi)
                }
            }
        }
        val decoded=HashMap<Int,Integer>()
        fun decode(x:Int):Integer=decoded.getOrPut(x){
            val p=graph[x]
            if(p.value!=null)number(p.value)
            else{
                val lo=decode(p.lo);val hi=decode(p.hi)
                canonical(List(maxOf(lo.bits.size,hi.bits.size)){i->node(p.variable,lo.bit(i),hi.bit(i))})
            }
        }
        return decode(apply(encode(left.bits),encode(right.bits)))
    }
    fun compactProduct(x:Integer,y:Integer):Integer{
        val c=x.constantValue();val d=y.constantValue()
        if(c==BigInteger.ZERO||d==BigInteger.ZERO)return number(0)
        if(c==BigInteger.ONE)return y
        if(d==BigInteger.ONE)return x
        if(c!=null&&d!=null)return number(c*d)
        return integerApply(x,y){u,v->u*v}
    }
    fun compactFloorDiv(x:Integer,y:Integer):Integer{
        return integerApply(x,y){u,v->
            val divisor=v.max(BigInteger.ONE)
            val qr=u.divideAndRemainder(divisor)
            if(qr[1].signum()<0)qr[0]-BigInteger.ONE else qr[0]
        }
    }
    private fun canonical(xs:List<Int>):Integer {
        var k=xs.size
        while(k>1&&xs[k-1]==xs[k-2])k--
        return Integer(xs.take(k))
    }
    fun number(n:BigInteger)=canonical(List(n.bitLength()+1){truth(n.testBit(it))})
    fun number(n:Long)=number(BigInteger.valueOf(n))
    fun number(n:Int)=number(n.toLong())
    fun flag(b:Int)=canonical(listOf(b,no))
    fun choose(c:Int,x:Integer,y:Integer)=when{c==yes||x.bits==y.bits->x;c==no->y;else->canonical(List(maxOf(x.bits.size,y.bits.size)){ifThen(c,x.bit(it),y.bit(it))})}
    private val rawN=canonical(List(length){node(it,no,yes)}+no)
    val n=fixedCount?.let(::number)?:rawN
    /** Only the independent reference relation has this second scalar.
     * §8.5 Optimize uses n alone, eliminating t at interval boundaries. */
    val referenceTail=if(reference)canonical(List(length){node(length+it,no,yes)}+no)else number(0)
    val countBound=and(rawN.atMost(number(bound)),fixedCount?.let{rawN.equal(number(it))}?:yes)
    private fun lambdaAt(p:Int,level:Int):BigInteger {
        if(p==no)return BigInteger.ZERO
        if(p==yes)return BigInteger.ONE.shiftLeft(variables-level)
        val q=nodes[p]
        return integrals.getOrPut(p){lambdaAt(q.lo,q.i+1)+lambdaAt(q.hi,q.i+1)}.shiftLeft(q.i-level)
    }
    fun lambda(p:Int)=lambdaAt(p,0)
    fun moment(v:Integer,p:Int)=v.bits.indices.fold(BigInteger.ZERO){s,i->
        val x=lambda(and(p,v.bit(i))).shiftLeft(i)
        if(i==v.bits.lastIndex)s-x else s+x
    }
    data class Maximum(val predicate:Int,val score:List<Boolean>,val multiplicity:BigInteger)
    /** epsilon_j and G_j, exactly as in §8.5. Retain equality, not one winner. */
    fun maximum(eligible:Int,msb:List<Int>):Maximum? {
        var g=and(eligible,countBound)
        if(lambda(g)==BigInteger.ZERO)return null
        val score=mutableListOf<Boolean>()
        for(b in msb){
            val epsilon=lambda(and(g,b))>BigInteger.ZERO
            g=and(g,if(epsilon)b else not(b));score+=epsilon
        }
        return Maximum(g,score,lambda(g))
    }
    /** Section 9's named structural-key relation only. Section 8.5
     * continues to use the original n-only instance without these bits. */
    fun variable(i:Int):Int {require(i in 0 until variables);return node(i,no,yes)}
    /** Exact numeric interpretation; stride changes only the named
     * coordinate order, never the positional significance of a bit. */
    fun unsigned(offset:Int,width:Int,stride:Int=1):Integer{
        require(offset>=0&&width>=0&&stride>0&&offset<=variables&&
            (width==0||offset.toLong()+(width-1L)*stride<variables))
        return canonical(List(width){variable(offset+it*stride)}+no)
    }
    /** Substitution of the existing polynomial in coordinate bits.
     * No truth table is constructed. */
    inner class Translation(private val source:ExactAlgebra4A,private val bits:IntArray){
        private val mapped=HashMap<Int,Int>()
        init{require(bits.size==source.variableCount)}
        fun predicate(p:Int):Int{
            if(p<=yes)return p
            return mapped.getOrPut(p){
                val q=source.nodes[p]
                ifThen(bits[q.i],predicate(q.hi),predicate(q.lo))
            }
        }
        fun integer(x:Integer)=canonical(x.bits.map(::predicate))
    }
    fun translate(source:ExactAlgebra4A,bits:IntArray)=Translation(source,bits)
    /** The literal existential operator of §9:
     * E_y[f]=f(y_i=0) OR f(y_i=1), folded over named witness bits.
     * This is an algebraic operation on factored polynomials, not a
     * traversal of values of a structural key or a generated plan. */
    fun exists(p:Int,remove:IntProgression):Int{
        val memo=HashMap<Int,Int>()
        fun e(x:Int):Int{
            if(x<=yes)return x
            return memo.getOrPut(x){
                val q=nodes[x]
                val l=e(q.lo);val h=e(q.hi)
                if(q.i in remove)or(l,h)else node(q.i,l,h)
            }
        }
        return e(p)
    }
    fun read(p:Int,values:BooleanArray):Boolean{
        require(values.size==variables)
        var x=p
        while(x>yes){val q=nodes[x];x=if(values[q.i])q.hi else q.lo}
        return x==yes
    }
    fun read(v:Integer,values:BooleanArray):BigInteger=v.bits.indices.fold(BigInteger.ZERO){s,i->
        if(!read(v.bit(i),values))s else if(i==v.bits.lastIndex)s-BigInteger.ONE.shiftLeft(i) else s+BigInteger.ONE.shiftLeft(i)
    }
    fun holds(p:Int,count:Int,tail:Int=0):Boolean {
        require(count in 0..bound&&tail in 0..bound)
        var x=p
        while(x>yes){val v=nodes[x];val bit=if(v.i<length)(count ushr v.i)and 1 else (tail ushr (v.i-length))and 1
            x=if(bit==0)v.lo else v.hi}
        return x==yes
    }
    fun value(v:Integer,count:Int,tail:Int=0):BigInteger=v.bits.indices.fold(BigInteger.ZERO){s,i->
        if(!holds(v.bit(i),count,tail))s else if(i==v.bits.lastIndex)s-BigInteger.ONE.shiftLeft(i) else s+BigInteger.ONE.shiftLeft(i)
    }
}

