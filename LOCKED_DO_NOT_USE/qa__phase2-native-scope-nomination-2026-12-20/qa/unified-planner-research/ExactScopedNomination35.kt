package atelier.research.unified

import java.math.BigInteger as B
import atelier.research.unified.SymbolicScopeCatalog35 as S
import atelier.research.unified.OrderedPlacementBounds35 as D

/** One exact receipt query. All paths remain addressable, including ties.
 * Input family membership and scope factorization are caller obligations.
 * No comparison across distinct receipts or change to product policy. */
internal object ExactScopedNomination35 {
    data class Input<K,L,E>(val profile:S.Profile<K>,val allowed:List<List<Boolean>>,
        val layout:L,val prefix:Int,val structure:E,val costs:List<List<D.Cost>>,
        val nd:B,val gd:B,val moved:List<List<Int>>,
        val constraints:((Scope<K>)->Constraints)?=null,val fixedCosts:List<D.Cost> = emptyList())
    /** Exact per-edge receipt membership: preceding reset slot or -1 at root. */
    data class Constraints(val slots:List<List<Boolean>>,val edge:(Int,Int,Int)->Boolean={_,_,_->true},
        val final:(Int)->Boolean={true},val dynamic:Boolean=false)
    data class Scope<K>(val fixed:K,val tokens:List<Set<S.Token>>)
    data class Score(val net:B,val gross:B,val moves:Int):Comparable<Score>{
        operator fun plus(o:Score)=Score(net+o.net,gross+o.gross,moves+o.moves)
        override fun compareTo(o:Score)=compareValuesBy(this,o,{it.net},{it.gross},{it.moves})
    }
    private val zero=Score(B.ZERO,B.ZERO,0)
    private data class Node(val all:B,val best:Score?,val ties:B)
    private data class State(val i:Int,val last:Int,val mask:B)
    /** Membership of same-layout competitor profiles is accumulated as a
     * bitset, not a list of the paths they realize. */
    class Family internal constructor(private val allowed:List<List<Boolean>>,
        private val costs:List<List<Score>>,private val masks:List<List<B>>,
        private val initial:B,private val accept:(B)->Boolean,
        private val edge:(Int,Int,Int)->Boolean,private val terminal:(Int)->Boolean,
        private val peerEdges:(Int,Int,Int)->B,private val peerTerminal:(Int)->B,private val terminalScore:Score){
        private val m=allowed.size
        private val n=allowed.firstOrNull()?.size?:0
        private val memo=mutableMapOf<State,Node>()
        private val root=State(0,-1,initial)
        private val empty=Node(B.ZERO,null,B.ZERO)
        private fun next(s:State,j:Int)=State(s.i+1,j,s.mask.and(masks[s.i][j]).and(peerEdges(s.i,s.last,j)))
        private fun solve(s:State):Node{
            if(s.i==m)return if(terminal(s.last)&&accept(s.mask.and(peerTerminal(s.last))))Node(B.ONE,terminalScore,B.ONE)else empty
            return memo.getOrPut(s){
                var all=B.ZERO;var best:Score?=null;var ties=B.ZERO
                for(j in s.last+1..n-(m-s.i))if(allowed[s.i][j]&&edge(s.i,s.last,j)){
                    val q=solve(next(s,j));all+=q.all
                    val v=q.best?.let{costs[s.i][j]+it}?:continue
                    if(best==null||v<best){best=v;ties=q.ties}else if(v==best)ties+=q.ties
                }
                Node(all,best,ties)
            }
        }
        val count:B get()=solve(root).all
        val best:Score? get()=solve(root).best
        val bestCount:B get()=solve(root).ties
        val states:Int get()=memo.size
        fun at(rank:B,optimal:Boolean):List<Int>{
            require(rank.signum()>=0&&rank<(if(optimal)bestCount else count))
            var s=root;var r=rank;val out=mutableListOf<Int>()
            while(s.i<m){
                val bestHere=solve(s).best;var found=false
                for(j in s.last+1..n-(m-s.i))if(allowed[s.i][j]&&edge(s.i,s.last,j)){
                    val q=next(s,j);val node=solve(q)
                    val size=if(!optimal)node.all else if(node.best!=null&&costs[s.i][j]+node.best==bestHere)node.ties else B.ZERO
                    if(r<size){out+=j;s=q;found=true;break};r-=size
                }
                check(found)
            }
            check(terminal(s.last)&&accept(s.mask.and(peerTerminal(s.last)))&&r==B.ZERO);return out
        }
    }
    data class Slice<K,L,E>(val input:Input<K,L,E>,val family:Family,val optimal:Boolean){
        val count get()=if(optimal)family.bestCount else family.count
        fun at(rank:B)=family.at(rank,optimal)
    }
    data class Selection<K,L,E>(val mode:Int?,val nomination:List<Slice<K,L,E>>,
        val reference:List<Slice<K,L,E>>,val structuralTradeoff:Boolean)
    private fun <K,L,E> masks(x:Input<K,L,E>,scope:Scope<K>):Constraints=x.constraints?.invoke(scope)?:Constraints(x.allowed.mapIndexed{i,row->
        row.mapIndexed{j,a->a&&x.profile.fixed==scope.fixed&&x.profile.slots[j].toSet()==scope.tokens[i]}
    },final={x.profile.fixed==scope.fixed},dynamic=x.allowed.isEmpty())
    private fun <K,L,E> family(x:Input<K,L,E>,rule:Constraints,moves:Boolean,
        peers:List<Constraints> = emptyList(),accept:(B)->Boolean={true}):Family{
        val allowed=rule.slots
        val all=B.ONE.shiftLeft(peers.size)-B.ONE
        val cost=x.costs.mapIndexed{i,row->object:AbstractList<Score>(){
            override val size=row.size
            override fun get(index:Int):Score{val c=row[index];return Score(c.net,c.gross,if(moves)x.moved[i][index] else 0)}
        }}
        val bits=allowed.mapIndexed{i,row->row.mapIndexed{j,_->peers.indices.fold(B.ZERO){a,k->if(peers[k].slots[i][j])a.setBit(k)else a}}}
        return Family(allowed,cost,bits,all,accept,rule.edge,rule.final,
            {i,last,j->peers.indices.fold(all){a,k->if(peers[k].dynamic&&a.testBit(k)&&!peers[k].edge(i,last,j))a.clearBit(k)else a}},
            {last->peers.indices.fold(all){a,k->if(peers[k].dynamic&&a.testBit(k)&&!peers[k].final(last))a.clearBit(k)else a}},
            x.fixedCosts.fold(zero){a,c->a+Score(c.net,c.gross,0)})
    }
    /** Runtime normalized net, then joint, then fewer moves for nomination
     * only. The reference ignores moves and keeps every exact optimal tie. */
    private fun <K,L,E> compare(a:Slice<K,L,E>,d:Slice<K,L,E>):Int{
        val x=a.family.best!!;val y=d.family.best!!
        val net=(x.net*d.input.nd).compareTo(y.net*a.input.nd)
        if(net!=0)return net
        val gross=(x.gross*d.input.gd).compareTo(y.gross*a.input.gd)
        return if(gross!=0)gross else x.moves.compareTo(y.moves)
    }
    private fun <K,L,E> best(xs:List<Slice<K,L,E>>):List<Slice<K,L,E>>{
        if(xs.isEmpty())return xs
        val a=xs.minWithOrNull(Comparator{a,d->compare(a,d)})!!
        return xs.filter{compare(it,a)==0}
    }
    fun <K,L,E> select(input:List<Input<K,L,E>>,scope:Scope<K>,preserve:Boolean,
        dominates:(E,E)->Boolean):Selection<K,L,E> = select(input,scope,preserve,true,dominates)
    fun <K,L,E> select(input:List<Input<K,L,E>>,scope:Scope<K>,preserve:Boolean,placement:Boolean,
        dominates:(E,E)->Boolean):Selection<K,L,E>{
        require(input.all{it.allowed.size==scope.tokens.size})
        val raw=mutableListOf<Pair<Input<K,L,E>,Constraints>>()
        val references=mutableListOf<Slice<K,L,E>>()
        // Reference minima are a streaming exact reduction. Keep every tie,
        // but not memo tables of profiles already proven inferior.
        for(x in input){
            val a=masks(x,scope)
            if(a.slots.any{row->row.none{it}})continue
            val f=family(x,a,false)
            if(f.count.signum()==0)continue
            raw+=x to a
            if(placement){
                val s=Slice(x,f,true)
                val cmp=if(references.isEmpty())-1 else compare(s,references.first())
                if(cmp<0)references.clear()
                if(cmp<=0)references+=s
            }
        }
        if(raw.isEmpty())return Selection(null,emptyList(),emptyList(),false)
        val mode=raw.minOf{it.first.profile.single}
        val eligible=raw.filter{it.first.profile.single==mode}
        val max=eligible.maxOf{it.first.profile.utility}
        val preferred=eligible.mapNotNull{(x,a)->
            // Preserve uses the existing experimental selection, only within
            // a layout realized by an Optimize winner in this exact scope.
            val f=if(!preserve){
                if(x.profile.utility!=max)return@mapNotNull null
                family(x,a,true)
            }else{
                val peers=eligible.filter{it.first.layout==x.layout}
                require(peers.all{it.second.slots.firstOrNull()?.size==a.slots.firstOrNull()?.size})
                val optimized=peers.indices.filter{peers[it].first.profile.utility==max}
                if(optimized.isEmpty())return@mapNotNull null
                val better=peers.indices.filter{val y=peers[it].first
                    y.prefix>x.prefix||y.prefix==x.prefix&&y.profile.utility>x.profile.utility}
                family(x,a,true,peers.map{it.second}){mask->
                    optimized.any{mask.testBit(it)}&&better.none{mask.testBit(it)}
                }
            }
            if(f.count.signum()==0)null else Slice(x,f,false)
        }
        val frontier=preferred.filter{b->preferred.none{a->dominates(a.input.structure,b.input.structure)}}
        val tradeoff=frontier.map{it.input.structure}.distinct().size>1
        val nominated=if(tradeoff||!placement)frontier else best(frontier.map{it.copy(optimal=true)})
        return Selection(mode,nominated,references.toList(),tradeoff)
    }
    /** Exact 8pp opposite-side test for the existing materiality decision.
     * Aggregate deviation is fixed within each equal-cost reference family;
     * ordinal deviations are local. Counts, rather than an arbitrary
     * representative, establish unanimous or conflicting reference ties. */
    fun <K,L,E> materiality(anchor:Input<K,L,E>,slots:List<Int>,scope:Scope<K>,
        ref:List<Slice<K,L,E>>):Pair<B,B>{
        require(slots.size==scope.tokens.size)
        val ax=slots.mapIndexed{i,j->anchor.costs[i][j]}
        val allAx=anchor.fixedCosts+ax
        val an=allAx.fold(B.ZERO){s,c->s+c.net};val ag=allAx.fold(B.ZERO){s,c->s+c.gross}
        fun over(a:B,ad:B,b:B,bd:B)=(a*bd-b*ad)*B.valueOf(100)>ad*bd*B.valueOf(8)
        var keep=B.ZERO;var present=B.ZERO
        for(s in ref){
            val x=s.input;val v=s.family.best!!
            require(anchor.fixedCosts.size==x.fixedCosts.size)
            if(over(an,anchor.nd,v.net,x.nd)||over(ag,anchor.gd,v.gross,x.gd)||anchor.fixedCosts.indices.any{i->
                val a=anchor.fixedCosts[i];val b=x.fixedCosts[i]
                over(a.net,anchor.nd,b.net,x.nd)||over(a.gross,anchor.gd,b.gross,x.gd)}){present+=s.count;continue}
            val rule=masks(x,scope)
            val allowed=rule.slots.mapIndexed{i,row->row.mapIndexed{j,a->
                val c=x.costs[i][j]
                a&&!over(ax[i].net,anchor.nd,c.net,x.nd)&&!over(ax[i].gross,anchor.gd,c.gross,x.gd)
            }}
            val f=family(x,rule.copy(slots=allowed),false)
            val good=if(f.best==v)f.bestCount else B.ZERO
            keep+=good;present+=s.count-good
        }
        return keep to present
    }
}
