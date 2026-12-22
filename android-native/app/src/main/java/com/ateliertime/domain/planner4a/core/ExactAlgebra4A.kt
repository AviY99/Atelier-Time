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
    /**
     * Exact node interning with stable, append-only integer identifiers.
     * Three primitive words per node; the open-addressed unique table
     * contains identifiers only. Full tuple equality resolves collisions.
     * Chunked storage avoids copying the entire live node arena on growth.
     */
    private class Nodes(terminalVariable:Int) {
        private val blocks=ArrayList<IntArray>()
        private var size=0
        private var table=IntArray(1024)
        private fun offset(id:Int)=(id and 4095)*3
        private fun block(id:Int)=blocks[id ushr 12]
        fun variable(id:Int)=block(id)[offset(id)]
        fun low(id:Int)=block(id)[offset(id)+1]
        fun high(id:Int)=block(id)[offset(id)+2]
        private fun append(i:Int,lo:Int,hi:Int):Int {
            val id=size
            if((id and 4095)==0)blocks.add(IntArray(4096*3))
            val b=block(id);val p=offset(id)
            b[p]=i;b[p+1]=lo;b[p+2]=hi
            size=Math.addExact(id,1)
            return id
        }
        init {
            append(terminalVariable,0,0)
            append(terminalVariable,1,1)
        }
        private fun mix(x:Int):Int {
            var h=x
            h=(h xor (h ushr 16))*0x7feb352d
            h=(h xor (h ushr 15))*0x846ca68b.toInt()
            return h xor (h ushr 16)
        }
        private fun slot(i:Int,lo:Int,hi:Int):Int {
            val mask=table.size-1
            var p=mix(mix(i) xor java.lang.Integer.rotateLeft(mix(lo),11) xor java.lang.Integer.rotateLeft(mix(hi),22)) and mask
            while(true){
                val id=table[p]
                if(id==0||(variable(id)==i&&low(id)==lo&&high(id)==hi))return p
                p=(p+1) and mask
            }
        }
        private fun grow() {
            table=IntArray(Math.multiplyExact(table.size,2))
            for(id in 2 until size) table[slot(variable(id),low(id),high(id))]=id
        }
        fun intern(i:Int,lo:Int,hi:Int):Int {
            if(lo==hi)return lo
            var p=slot(i,lo,hi)
            val old=table[p]
            if(old!=0)return old
            if(size-2>=table.size-table.size/4){
                grow()
                p=slot(i,lo,hi)
            }
            val id=append(i,lo,hi)
            table[p]=id
            return id
        }
    }

    /**
     * Exact-key disposable operation memo. A miss (including a collision
     * or an evicted entry) repeats the SAME algebraic operation; every
     * produced node still goes through the complete unique table above.
     * This storage bound limits memo space, never the mathematical domain.
     */
    private class OperationMemo {
        private var keys=LongArray(1024)
        private var values=IntArray(1024) // zero means empty; otherwise result+1
        private var used=0
        private fun key(kind:Int,a:Int,b:Int)=
            (kind.toLong() shl 62) or (a.toLong() shl 31) or b.toLong()
        private fun slot(k:Long,mask:Int):Int {
            var h=k
            h=(h xor (h ushr 33))*(-49064778989728563L)
            h=(h xor (h ushr 33))*(-4265267296055464877L)
            return (h xor (h ushr 33)).toInt() and mask
        }
        fun get(kind:Int,a:Int,b:Int):Int {
            val k=key(kind,a,b);val p=slot(k,keys.size-1)
            return if(values[p]!=0&&keys[p]==k)values[p]-1 else -1
        }
        private fun place(k:Long,encoded:Int){
            val p=slot(k,keys.size-1)
            if(values[p]==0)used++
            keys[p]=k;values[p]=encoded
        }
        private fun grow() {
            val oldKeys=keys;val oldValues=values
            keys=LongArray(oldKeys.size*2);values=IntArray(keys.size);used=0
            for(p in oldValues.indices)if(oldValues[p]!=0)place(oldKeys[p],oldValues[p])
        }
        fun put(kind:Int,a:Int,b:Int,result:Int){
            // At most 2^19 memo slots (6 MiB of primitive payload).
            // Only recomputable results can be displaced, never nodes.
            if(keys.size<(1 shl 19)&&used>=keys.size-keys.size/4)grow()
            place(key(kind,a,b),result+1)
        }
    }
    private val nodes=Nodes(variables)
    private val computed=OperationMemo()
    private val integrals=HashMap<Int,BigInteger>()
    val no=0
    val yes=1
    init {require(bound>=0&&structuralBits>=0&&(fixedCount==null||fixedCount in 0..bound))}
    private fun node(i:Int,lo:Int,hi:Int):Int = nodes.intern(i,lo,hi)
    fun truth(v:Boolean)=if(v)yes else no
    private fun operation(kind:Int,x:Int,y:Int):Int {
        val a=minOf(x,y);val b=maxOf(x,y)
        when(kind){
            0->{if(a==no||a==b)return a;if(a==yes)return b}
            1->{if(a==yes||a==b)return a;if(a==no)return b}
            2->{if(a==no)return b;if(a==b)return no}
        }
        val cached=computed.get(kind,a,b)
        if(cached>=0)return cached
        val li=nodes.variable(a);val ri=nodes.variable(b);val i=minOf(li,ri)
        val result=node(i,operation(kind,if(li==i)nodes.low(a) else a,if(ri==i)nodes.low(b) else b),
            operation(kind,if(li==i)nodes.high(a) else a,if(ri==i)nodes.high(b) else b))
        computed.put(kind,a,b,result)
        return result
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
                val xi=nodes.variable(p);val yi=nodes.variable(c);val i=minOf(xi,yi)
                val pl=if(xi==i)nodes.low(p) else p;val ph=if(xi==i)nodes.high(p) else p
                val cl=if(yi==i)nodes.low(c) else c;val ch=if(yi==i)nodes.high(c) else c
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
            val i=xs.minOf{nodes.variable(it)}
            if(i==variables){
                val v=xs.indices.fold(BigInteger.ZERO){v,j->
                    if(xs[j]==no)v else if(j==xs.lastIndex)v-BigInteger.ONE.shiftLeft(j) else v+BigInteger.ONE.shiftLeft(j)
                }
                terminal(v)
            }else{
                val lo=trimmed(xs.map{if(nodes.variable(it)==i)nodes.low(it) else it})
                val hi=trimmed(xs.map{if(nodes.variable(it)==i)nodes.high(it) else it})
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
        val i=nodes.variable(p)
        return integrals.getOrPut(p){lambdaAt(nodes.low(p),i+1)+lambdaAt(nodes.high(p),i+1)}.shiftLeft(i-level)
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
                ifThen(bits[source.nodes.variable(p)],predicate(source.nodes.high(p)),predicate(source.nodes.low(p)))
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
                val i=nodes.variable(x)
                val l=e(nodes.low(x));val h=e(nodes.high(x))
                if(i in remove)or(l,h)else node(i,l,h)
            }
        }
        return e(p)
    }
    fun read(p:Int,values:BooleanArray):Boolean{
        require(values.size==variables)
        var x=p
        while(x>yes){x=if(values[nodes.variable(x)])nodes.high(x) else nodes.low(x)}
        return x==yes
    }
    fun read(v:Integer,values:BooleanArray):BigInteger=v.bits.indices.fold(BigInteger.ZERO){s,i->
        if(!read(v.bit(i),values))s else if(i==v.bits.lastIndex)s-BigInteger.ONE.shiftLeft(i) else s+BigInteger.ONE.shiftLeft(i)
    }
    fun holds(p:Int,count:Int,tail:Int=0):Boolean {
        require(count in 0..bound&&tail in 0..bound)
        var x=p
        while(x>yes){val i=nodes.variable(x);val bit=if(i<length)(count ushr i)and 1 else (tail ushr (i-length))and 1
            x=if(bit==0)nodes.low(x) else nodes.high(x)}
        return x==yes
    }
    fun value(v:Integer,count:Int,tail:Int=0):BigInteger=v.bits.indices.fold(BigInteger.ZERO){s,i->
        if(!holds(v.bit(i),count,tail))s else if(i==v.bits.lastIndex)s-BigInteger.ONE.shiftLeft(i) else s+BigInteger.ONE.shiftLeft(i)
    }
}

