package atelier.research.math4a

import atelier.research.math4a.ExactAlgebra4A.Integer as I

/**
 * Representation only: an existing native identity is either a leading
 * ordinal or an ordinal measured from the end. The caller owns which IDs
 * are retained. Never generate or compare lesson candidates here.
 *
 * Prefix slots cease before the end roles. When n < endIds.size only the
 * rightmost n end IDs are active, preserving NativeInitialFinish32's rule
 * that a one-session plan retains the original last session.
 */
internal object IdentityCoordinates4A {
    data class Work(val id:String,val rank:Int?,val offsetFromEnd:Int?,val endSize:Int) {
        init{require((rank==null)!=(offsetFromEnd==null))}
        fun at(a:ExactAlgebra4A,n:I):I=rank?.let{a.number(it)}?:n-a.number(checkNotNull(offsetFromEnd))
        fun present(a:ExactAlgebra4A,n:I):Int=if(rank!=null)
            a.number(rank+endSize).atMost(n)
            else a.number(checkNotNull(offsetFromEnd)+1).atMost(n)
    }
    fun roles(prefixIds:List<String>,endIds:List<String>,maxCount:Int):List<Work>{
        require(maxCount>=0)
        require((prefixIds+endIds).distinct().size==prefixIds.size+endIds.size)
        return prefixIds.take((maxCount-endIds.size).coerceAtLeast(0)).mapIndexed{i,id->
            Work(id,i+1,null,endIds.size)
        }+endIds.takeLast(maxCount).mapIndexed{i,id->
            Work(id,null,minOf(maxCount,endIds.size)-i-1,endIds.size)
        }
    }
    fun workId(prefixIds:List<String>,endIds:List<String>,n:Int,h:Int):String{
        require(h in 1..n)
        val offset=n-h
        return if(offset<endIds.size)endIds[endIds.lastIndex-offset] else prefixIds[h-1]
    }
    data class Run(val first:I,val last:I,val present:Int)
    /** Active ranks in a contiguous role run form a contiguous rank run.
     * Get its exact endpoints directly; no loop over counts or layouts. */
    fun run(a:ExactAlgebra4A,n:I,roles:List<Work>,lo:Int,hi:Int):Run{
        require(lo in roles.indices&&hi in lo until roles.size)
        val zero=a.number(0);val one=a.number(1)
        val first=roles[lo];val last=roles[hi]
        val leadCount=n-a.number(first.endSize)
        val prefixPresent=if(first.rank==null)a.no else a.number(first.rank).atMost(leadCount)
        val prefixLast=if(last.rank==null)leadCount else leadCount.min(a.number(last.rank))
        val endPresent=if(last.offsetFromEnd==null)a.no else
            a.number(last.offsetFromEnd+1).atMost(n)
        val firstEnd=if(first.offsetFromEnd!=null)first.at(a,n).max(one) else (leadCount+one).max(one)
        val l=a.choose(prefixPresent,first.at(a,n),firstEnd)
        val u=a.choose(endPresent,last.at(a,n),prefixLast)
        val present=a.and(a.or(prefixPresent,endPresent),l.atMost(u))
        return Run(a.choose(present,l,zero),a.choose(present,u,zero),present)
    }
}
