package atelier.research.unified

import java.math.BigInteger as B
import kotlin.random.Random

fun main(){
    val rng=Random(3504);var total=0;var paths=0
    repeat(420){case->
        val gs=List(1+rng.nextInt(4)){id->
            val n=2+rng.nextInt(6);val m=1+rng.nextInt(n)
            val table=Array(m){Array(n+1){IntArray(n){rng.nextInt(3)}}}
            val last=IntArray(n){rng.nextInt(3)}
            ReceiptGraphIndex35.Graph(id,n,m,setOf("base:"+rng.nextInt(2)),
                {i,prev,j->setOf("i:"+i+":"+table[i][prev+1][j])},{p->setOf("tail:"+last[p])})
        }
        val expected=mutableSetOf<Set<String>>()
        fun enumerate(g:ReceiptGraphIndex35.Graph<String>,i:Int,last:Int,scope:Set<String>){
            if(i==g.specials){paths++;expected+=scope+g.tail(last);return}
            for(j in last+1..g.slots-(g.specials-i))enumerate(g,i+1,j,scope+g.edge(i,last,j))
        }
        for(g in gs)enumerate(g,0,-1,g.base)
        val index=ReceiptGraphIndex35(gs)
        check(index.receipts==B.valueOf(expected.size.toLong())){"count case=$case"}
        val actual=mutableSetOf<Set<String>>()
        for(i in expected.indices){
            val got=index.at(B.valueOf(i.toLong()));check(actual.add(got.receipt))
            val g=gs.single{it.id==got.id};var prev=-1;var labels=g.base
            for((k,j) in got.slots.withIndex()){labels+=g.edge(k,prev,j);prev=j}
            check(labels+g.tail(prev)==got.receipt)
        }
        check(actual==expected);total+=actual.size
    }
    fun choose(n:Int,k:Int):B=(1..k).fold(B.ONE){a,i->a*B.valueOf((n-i+1).toLong())/B.valueOf(i.toLong())}
    val big=ReceiptGraphIndex35(listOf(ReceiptGraphIndex35.Graph(0,32,8,emptySet<String>(),
        {i,_,j->setOf("i:"+i+":"+j)},{emptySet()})))
    check(big.receipts==choose(32,8))
    for(rank in listOf(B.ZERO,big.receipts/B.TWO,big.receipts-B.ONE))check(big.at(rank).receipt.size==8)
    println("EXACT_RESET_GRAPH_RECEIPT_INDEX_OK cases=420 paths=$paths distinct=$total large="+big.receipts+" nodes="+big.states)
}
