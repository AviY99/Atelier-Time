package com.ateliertime.domain

/** QA experiment only. Never installed into the production Android tree. */
internal object TailOnlyRule {
    private var nativeFiltered=0
    private var controlFiltered=0
    private var refused=0
    private var reason:String?=null
    fun reset() { nativeFiltered=0;controlFiltered=0;refused=0;reason=null }
    fun nativeFiltered(n:Int) { nativeFiltered+=n }
    fun controlFiltered() { controlFiltered++ }
    fun data():Map<String,Any?> = linkedMapOf("native_filtered" to nativeFiltered,
        "control_filtered" to controlFiltered,"refused" to refused,"reason" to reason)
    fun cutoff(phases:List<SchedulePhase>,nominal:Int):Int =
        phases.indexOfFirst{it.kind==PhaseKind.POSE && it.poseSource==PoseSource.REGULAR &&
            it.durationSeconds<nominal}.let{if(it<0) phases.size else it}
    fun legal(phases:List<SchedulePhase>,rules:SessionRules):Boolean =
        rules.specialBreakSeconds<=rules.shortBreakSeconds ||
        phases.indexOfLast{it.kind==PhaseKind.SPECIAL_BREAK}<cutoff(phases,rules.poseSeconds)
    fun reject(message:String):Nothing {
        refused++;reason=message
        throw IllegalArgumentException("Tail-only placement: "+message)
    }
    fun requireLegal(phases:List<SchedulePhase>,rules:SessionRules) {
        if(!legal(phases,rules)) reject("proposal has a shortened regular Session before a genuine Special Break")
    }
    // The Editor ranks the virtual break slots BEFORE the final split.
    // Predict the same first shortened index AFTER a valid selected split.
    // Because eligible ordinals form a prefix, original DP ordinals stay exact.
    fun editorOrdinals(phases:List<SchedulePhase>,rules:SessionRules,choice:FinalPoseChoice?):Set<Int> {
        var cut=cutoff(phases,rules.poseSeconds)
        if(rules.specialBreakSeconds<=rules.shortBreakSeconds) cut=phases.size
        else {
            val last=phases.indexOfLast{it.kind==PhaseKind.POSE && it.poseSource==PoseSource.REGULAR}
            if(last>=2 && phases[last].durationSeconds<rules.poseSeconds &&
                phases[last-2].kind==PhaseKind.POSE && phases[last-2].poseSource==PoseSource.REGULAR &&
                phases[last-1].kind in setOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)) {
                val available=phases[last-2].durationSeconds+phases[last].durationSeconds
                val first=when(choice?.mode) {
                    FinalPoseMode.EVEN_SPLIT -> (available/(2*SECONDS_PER_MINUTE))*SECONDS_PER_MINUTE
                    FinalPoseMode.CUSTOM_SPLIT -> choice.firstPoseSeconds?:0
                    else -> phases[last-2].durationSeconds
                }
                if(first>=SECONDS_PER_MINUTE && first<=available-SECONDS_PER_MINUTE &&
                    first%SECONDS_PER_MINUTE==0 && first<rules.poseSeconds) cut=minOf(cut,last-2)
            }
        }
        return phases.take(cut).filter{it.kind==PhaseKind.SHORT_BREAK && it.openingGroupId==null}
            .mapNotNull{it.breakOrdinal}.toSet()
    }
}
