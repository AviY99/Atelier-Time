package atelier.research.unified

import java.math.BigInteger as Big

/**
 * Section 8.5 of PHASE2_4A_MATHEMATICAL_MODEL_COMPLETE_2026_12_20.
 * Exact factored multilinear Boolean algebra in the bits of n ONLY.
 *
 * A canonical node (i, lo, hi) denotes lo + x_i(hi-lo).
 * This is the multilinear polynomial, kept factored rather than expanded.
 * No table of feasible counts, profiles, placements, or values is built.
 * Lambda evaluates the factored polynomial at 1/2, with the 2^L factor.
 * No numerical approximations, objective weights, or search caps.
 */
internal class Phase4AAlgebra(val maximumCount: Int) {
    init { require(maximumCount >= 0) }
    private val zero = Big.ZERO
    private val one = Big.ONE
    val L = Big.valueOf(maximumCount.toLong()).bitLength()
    private data class Node(val variable: Int, val low: Int, val high: Int)
    private data class Gate(val operation: Int, val a: Int, val b: Int)
    private val nodes = mutableListOf(Node(L, 0, 0), Node(L, 1, 1))
    private val unique = hashMapOf<Node, Int>()
    private val memo = hashMapOf<Gate, Int>()
    private val counts = hashMapOf<Int, Big>()
    val False = 0
    val True = 1
    fun literal(v: Boolean) = if (v) True else False
    private fun node(i: Int, lo: Int, hi: Int): Int {
        if (lo == hi) return lo
        val k = Node(i, lo, hi)
        return unique.getOrPut(k) { nodes.add(k); nodes.lastIndex }
    }
    private fun gate(op: Int, x: Int, y: Int): Int {
        val a = minOf(x, y); val b = maxOf(x, y)
        when (op) {
            0 -> { if (a == False || a == b) return a; if (a == True) return b }
            1 -> { if (a == True || a == b) return a; if (a == False) return b }
            2 -> { if (a == False) return b; if (a == b) return False }
        }
        val key = Gate(op, a, b)
        memo[key]?.let { return it }
        val na = nodes[a]; val nb = nodes[b]
        val i = minOf(na.variable, nb.variable)
        val lo = gate(op, if (na.variable == i) na.low else a, if (nb.variable == i) nb.low else b)
        val hi = gate(op, if (na.variable == i) na.high else a, if (nb.variable == i) nb.high else b)
        return node(i, lo, hi).also { memo[key] = it }
    }
    fun and(a: Int, b: Int) = gate(0, a, b)
    fun or(a: Int, b: Int) = gate(1, a, b)
    fun xor(a: Int, b: Int) = gate(2, a, b)
    fun not(a: Int) = xor(a, True)
    fun choose(g: Int, a: Int, b: Int) = or(and(g, a), and(not(g), b))
    fun implies(a: Int, b: Int) = or(not(a), b)
    fun all(a: Iterable<Int>) = a.fold(True, ::and)
    fun any(a: Iterable<Int>) = a.fold(False, ::or)

    // Signed, exact two's-complement integers; sign extension is explicit.
    // A leading redundant sign bit is removed only if its Boolean function
    // is identical. The bit width follows the arithmetic, never a time cap.
    inner class Z internal constructor(internal val bits: List<Int>) {
        val sign get() = bits.last()
        fun at(index: Int): Int = bits.getOrElse(index) { sign }
        operator fun plus(other: Z) = add(this, other)
        operator fun minus(other: Z) = this + -other
        operator fun unaryMinus() = negate(this)
        operator fun times(other: Z) = multiply(this, other)
        fun eq(other: Z): Int = equal(this, other)
        fun lt(other: Z): Int = less(this, other)
        fun le(other: Z): Int = not(other.lt(this))
        fun abs() = select(sign, -this, this)
        fun min(other: Z) = select(le(other), this, other)
        fun max(other: Z) = select(le(other), other, this)
        fun floorDiv(positive: Z) = quotient(this, positive)
        fun mod(positive: Z) = this - floorDiv(positive) * positive
    }
    private fun normalized(b: List<Int>): Z {
        var n = b.size
        while (n > 1 && b[n-1] == b[n-2]) n--
        return Z(b.take(n))
    }
    fun number(x: Big): Z = normalized(List(x.bitLength() + 1) { literal(x.testBit(it)) })
    fun number(x: Long): Z = number(Big.valueOf(x))
    fun number(x: Int): Z = number(x.toLong())
    fun flag(x: Int) = normalized(listOf(x, False))
    val n = normalized(List(L) { node(it, False, True) } + False)
    val legalCount = n.le(number(maximumCount))
    fun select(g: Int, yes: Z, no: Z): Z =
        normalized(List(maxOf(yes.bits.size, no.bits.size)) { choose(g, yes.at(it), no.at(it)) })
    private fun add(a: Z, b: Z): Z {
        var carry = False
        return normalized(List(maxOf(a.bits.size, b.bits.size) + 1) { j ->
            val x = a.at(j); val y = b.at(j); val d = xor(x,y)
            val v = xor(d,carry)
            carry = or(and(x,y),and(carry,d))
            v
        })
    }
    private fun negate(a: Z): Z = add(normalized(List(a.bits.size+1) { not(a.at(it)) }), number(1))
    private fun equal(a: Z,b: Z) =
        all((0 until maxOf(a.bits.size,b.bits.size)).map { not(xor(a.at(it),b.at(it))) })
    private fun less(a: Z,b: Z): Int {
        var smaller = False
        for (j in 0 until maxOf(a.bits.size,b.bits.size)) {
            smaller = choose(xor(a.at(j),b.at(j)),b.at(j),smaller)
        }
        return choose(xor(a.sign,b.sign),a.sign,smaller)
    }
    private fun multiply(a: Z,b: Z): Z {
        val aa = a.abs(); val bb = b.abs()
        var positive = number(0)
        for (j in 0 until bb.bits.size-1) {
            val part = normalized(List(j){False} + aa.bits)
            positive += select(bb.at(j),part,number(0))
        }
        return select(xor(a.sign,b.sign),-positive,positive)
    }
    /** Euclidean floor, not JVM truncation. Division always has a safe
     * positive denominator on the expression; invalid model inputs are
     * excluded by E, not accidentally admitted by substituting 1. */
    private fun quotient(a: Z,b: Z): Z {
        val d = select(b.le(number(0)),number(1),b)
        val magnitude = a.abs()
        var rem = number(0)
        val out = MutableList(magnitude.bits.size) { False }
        for (j in magnitude.bits.size-2 downTo 0) {
            rem = normalized(listOf(magnitude.at(j)) + rem.bits)
            val enough = d.le(rem)
            out[j] = enough
            rem = select(enough,rem-d,rem)
        }
        val q = normalized(out)
        return select(a.sign,-q-flag(not(rem.eq(number(0)))),q)
    }
    private fun weighted(id: Int, level: Int): Big {
        if (id == False) return zero
        if (id == True) return one.shiftLeft(L-level)
        val v = nodes[id]
        // Integrating lo+x(hi-lo) at 1/2 yields the mean of its two
        // coefficient branches. Missing variables provide powers of two.
        val within = counts.getOrPut(id) {
            weighted(v.low,v.variable+1) + weighted(v.high,v.variable+1)
        }
        return within.shiftLeft(v.variable-level)
    }
    fun lambda(predicate: Int): Big = weighted(predicate,0)
    fun moment(value: Z,predicate: Int): Big {
        var total = zero
        for (j in value.bits.indices) {
            val term = lambda(and(value.at(j),predicate)).shiftLeft(j)
            total = if (j==value.bits.lastIndex) total-term else total+term
        }
        return total
    }
    data class Optimum(val all: Int,val bitsMostSignificantFirst: List<Boolean>,val multiplicity: Big)
    /** Eqs. epsilon_j and G_j. All maximum-score counts are retained. */
    fun lexMax(eligible: Int, higherIsBetterMsbFirst: List<Int>): Optimum? {
        var g = and(eligible,legalCount)
        if (lambda(g)==zero) return null
        val score = mutableListOf<Boolean>()
        for (bit in higherIsBetterMsbFirst) {
            val yes = and(g,bit)
            val e = lambda(yes)>zero
            g = if (e) yes else and(g,not(bit))
            score += e
        }
        return Optimum(g,score,lambda(g))
    }
    fun valueAt(value: Z,count: Int): Big {
        require(count in 0..maximumCount)
        var result = zero
        for (j in value.bits.indices) if (holds(value.bits[j],count)) {
            val term = one.shiftLeft(j)
            result = if(j==value.bits.lastIndex) result-term else result+term
        }
        return result
    }
    fun holds(predicate: Int,count: Int): Boolean {
        require(count in 0..maximumCount)
        var p = predicate
        while(p>True) {
            val v=nodes[p]
            p=if(((count ushr v.variable) and 1)==1) v.high else v.low
        }
        return p==True
    }
}
