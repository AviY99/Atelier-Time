package atelier.research.paired34
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.nativebridge.CrossCountEvidence33 as X
import java.math.BigInteger as I
fun main(args:Array<String>){
    val model=args.single()
    check(System.getProperty("atelier.research.utility")==model)
    fun r(n:Long,d:Long)=X.Ratio.of(I.valueOf(n),I.valueOf(d))
    val p=1500
    check(W.utility(p,listOf(p))==r(1,1))
    check(W.utility(p,listOf(1200))==W.utility(p,listOf(1800)))
    check(W.utility(p,listOf(0,3000))==r(0,1))
    val old=W.utility(p,listOf(1500,840,840))
    val even=W.utility(p,listOf(1060,1060,1060))
    if(model=="linear-symmetric"){
        check(W.utility(p,listOf(750))==r(1,2))
        check(old==r(53,25)&&even==old)
    }else{
        check(model=="quartic")
        check(W.utility(p,listOf(750))==r(5,16))
        check(even>old)
    }
    println("model=$model old=$old even=$even symmetry_and_example=PASS")
}
