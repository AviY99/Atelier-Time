package atelier.research.paired34
import com.ateliertime.domain.*

internal fun makeRoute():ReplayRoute=object:ReplayRoute{
    override fun start(timer:MonotonicSessionTimer,session:ApprovedSession){timer.start()}
    override fun attempt(timer:MonotonicSessionTimer,op:Opportunity,target:SchedulePhase?):AttemptResult{
        val before=timer.recoverySnapshot()
        val warning=when(op.action){
            "NEXT"->timer.nextRequiresRestWarning()
            "RESTART"->timer.restartCurrentRequiresRestWarning()
            "REPEAT"->timer.repeatLastRequiresRestWarning(target?.id)
            else->false
        }
        check(timer.recoverySnapshot()==before){"native preview mutated state"}
        return try{
            when(op.action){
                "NEXT"->timer.nextPhase(op.ack)
                "RESTART"->timer.restartCurrentSegmentKeepingEndTime(op.ack)
                "REPEAT"->timer.repeatLastFullKeepingEndTime(op.ack,target?.id)
                "PAUSE"->timer.pause()
                "RESUME"->timer.resume()
                else->error("unknown input")
            }
            AttemptResult("ACCEPTED",warning=warning)
        }catch(e:IllegalArgumentException){AttemptResult(if(warning&&!op.ack)"DECLINED" else "REJECTED",e.message?:"",warning)}
        catch(e:IllegalStateException){AttemptResult(if(warning&&!op.ack)"DECLINED" else "REJECTED",e.message?:"",warning)}
    }
}
