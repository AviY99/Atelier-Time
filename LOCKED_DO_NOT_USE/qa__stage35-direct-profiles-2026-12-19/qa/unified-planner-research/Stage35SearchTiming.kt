package atelier.research.nativebridge

/** Observational research instrumentation only. No decision, budget, candidate,
 * clock, exposure, or legal rule changes. Time buckets are nested (do not sum).
 * Each workload call drains per-thread aggregates, not millions of log lines. */
object Stage35SearchTiming {
    private val on=java.lang.Boolean.getBoolean("atelier.research.stage35Timing")
    private data class Key(val stage:String,val kind:String,val status:String)
    private data class Bucket(var calls:Long=0,var nanos:Long=0,var maxNanos:Long=0,var nodes:Long=0,var peakNodes:Long=0,var maxLayouts:Int=0)
    private val local=ThreadLocal.withInitial{linkedMapOf<Key,Bucket>()}
    fun mark():Long=if(on)System.nanoTime() else 0
    fun record(stage:String,kind:String,status:String,start:Long,nodes:Long,layouts:Int){
        if(!on)return
        val dt=System.nanoTime()-start;val b=local.get().getOrPut(Key(stage,kind,status)){Bucket()}
        b.calls++;b.nanos+=dt;b.maxNanos=maxOf(b.maxNanos,dt);b.nodes+=nodes;b.peakNodes=maxOf(b.peakNodes,nodes);b.maxLayouts=maxOf(b.maxLayouts,layouts)
    }
    fun drain(case:String){
        if(!on)return
        for((k,b) in local.get()){
            println("diagnostic35 case=$case stage=${k.stage} scope=${k.kind} status=${k.status} calls=${b.calls} total_us=${b.nanos/1000} max_us=${b.maxNanos/1000} sum_nodes_or_steps=${b.nodes} peak_nodes_or_steps=${b.peakNodes} max_layouts=${b.maxLayouts}")
        }
        local.get().clear()
    }
}
