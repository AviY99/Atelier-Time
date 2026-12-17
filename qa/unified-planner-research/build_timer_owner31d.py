from pathlib import Path
import sys,re
src=Path(sys.argv[1]);dst=Path(sys.argv[2]);dst.mkdir(parents=True,exist_ok=True)
member=Path(__file__).with_name('NativeTimerOwnerMembers31D.kt.txt').read_text()
# Original bodies retained. Calls between them resolve through tracked wrappers.
wrappers=[
 ('start','initialCorrectionSeconds: Int = 0, physicalDurationMillis: Long? = null','initialCorrectionSeconds, physicalDurationMillis','TimerView','reset=status!=TimerStatus.STOPPED, force=true'),
 ('restartFromBeginning','','','TimerView','reset=true, force=true'),
 ('restartKeepingEndTime','','','TimerView','force=true'),
 ('restartCurrentSegmentKeepingEndTime','acknowledgeRestWarning: Boolean = false','acknowledgeRestWarning','TimerView','force=true'),
 ('repeatLastFullKeepingEndTime','acknowledgeRestWarning: Boolean = false, targetPhaseId: String? = null','acknowledgeRestWarning, targetPhaseId','TimerView','force=true'),
 ('pause','','','TimerView',''),('stop','','','TimerView',''),('resume','','','TimerView','force=status==TimerStatus.PAUSED||status==TimerStatus.STOPPED'),
 ('restoreRecovery','snapshot: ClassTimerSnapshot, clockShiftMs: Long','snapshot, clockShiftMs','TimerView','reset=true, force=true, restoreLegacy=true'),
 ('nextPhase','acknowledgeRestWarning: Boolean = false','acknowledgeRestWarning','TimerTick','force=true'),
 ('finishAtDeadline','','','TimerTick',''),('update','','','TimerTick','')]
for p in src.glob('*.kt'):
    s=p.read_text()
    if p.name=='MonotonicSessionTimer.kt':
        extra=[]
        for name,args,call,typ,options in wrappers:
            original='fun '+name+'(';assert s.count('\n'+original)==1,name
            hidden='legacy'+name[0].upper()+name[1:]
            s=s.replace('\n'+original,'\nprivate fun '+hidden+'(',1)
            extra.append(f'    @Synchronized fun {name}({args}):{typ} = researchTrack({options}) {{ {hidden}({call}) }}\n')
        s=re.sub(r'^fun ', '@Synchronized fun ',s,flags=re.M)
        assert s.rstrip().endswith('}')
        s=s.rstrip()[:-1]+'\n'+member+''.join(extra)+'}\n'
    (dst/p.name).write_text(s)
