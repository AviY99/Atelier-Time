"""Deterministic research-only derivative of frozen nominal D142 template.
No change to frozen source. Only two exact field guards relaxed. Wrapper
authorizes exact typed residual; copy is not a general Editor planner."""
from pathlib import Path
import sys
s=Path(sys.argv[1]).read_text()
def once(old,new):
 global s
 assert s.count(old)==1,old
 s=s.replace(old,new)
once("class ScheduleEngine {","internal class ExactD142Template33 {")
s=s.replace("REST_THRESHOLD","REST_THRESHOLD_D142_33").replace("QUALIFYING_REST","QUALIFYING_REST_D142_33")
once("if (rules.tailPoseExtensionSeconds < 0 ||\n            rules.tailPoseExtensionSeconds % SECONDS_PER_MINUTE != 0) {","if (rules.tailPoseExtensionSeconds < 0) {")
once("Final Session extension requires whole positive minutes.","Final Session extension must be nonnegative.")
once("rules.totalSeconds, rules.summarySeconds, rules.poseSeconds,","rules.totalSeconds, rules.poseSeconds,")
once("Deterministic Kotlin port of approved Dart scheduling rules (D-031/036/037/043/044).","Research derivative of frozen Kotlin template; D142 exact-field validation only.")
Path(sys.argv[2]).write_text(s)
