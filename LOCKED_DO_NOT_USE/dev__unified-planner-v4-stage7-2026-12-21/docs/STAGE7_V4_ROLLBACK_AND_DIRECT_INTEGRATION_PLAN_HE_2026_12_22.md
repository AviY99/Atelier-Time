# Atelier Time — שלב 7: חזרה לבסיס נקי, מפת פעולות ותוכנית שילוב ישיר
22.12.2026 | מסמך עבודה לאישור/ביצוע עתידי | אין אישור להרצת בדיקות או להפצה

## 1. נקודת המוצא המחייבת
- Stable22 — D168/Code63: `07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd`, ללא שינוי.
- מחקר V4: `8bc84a3bba2a2b7db2ebebe4e76800ccf0a21486`. שמונת קובצי המנוע המקוריים הם הסמכות; [מודל V4](https://github.com/AviY99/Atelier-Time/blob/8bc84a3bba2a2b7db2ebebe4e76800ccf0a21486/docs/PHASE2_4A_MATHEMATICAL_MODEL_UPDATED_V4_2026_12_20.md), [הפרדת המצבים](https://github.com/AviY99/Atelier-Time/blob/8bc84a3bba2a2b7db2ebebe4e76800ccf0a21486/docs/PHASE2_4A_V4_INDEPENDENT_PLANNING_MODES_2026_12_20.md), [חוזה חוקי התכנון](https://github.com/AviY99/Atelier-Time/blob/main/docs/UNIFIED_PLANNER_RULE_CONTRACT_AND_MODEL_2026_12_15.md), [דוח האימות](https://github.com/AviY99/Atelier-Time/blob/8bc84a3bba2a2b7db2ebebe4e76800ccf0a21486/docs/PHASE2_4A_V4_STEPS2_6_VERIFICATION_2026_12_20.md).
- לפי הנחיית המשתמש חוזרים מבסיס הפיתוח של שש נקודות השמירה, האחרונה `b6052ae8cc9a5b0f4c60dea66f1aa458f40d02ac`. הן נשמרות בשלמותן בהיסטוריית Git; אין reset/force push, ואין צורך לבצע שוב את המחקר.
- אומת ב-GitHub: עץ android-native במחקר וב-Stable22 זהה בדיוק (`93694ef34d80688e5946385ae011b4834bbd71e1`). עץ Android החדש נבנה ממנו בתוספת שמונת קובצי V4 ב-`app/src/main/java/com/ateliertime/domain/planner4a/core/` באמצעות **אותם Git blobs** של המקור. אין שינויים, מחיקות או תוספות אחרות בעץ Android. שכבות החיבור הניסיוניות, תיקוני core, שינויי הטיימר והאחסון, מסכי mode המוכנים וה-workflow הניסיוני הוסרו מהעץ הפעיל; התיעוד והקוד הקודם זמינים ב-commit הקודם. ההסרה מונעת השארת קוד שאינו תואם לממשק המקורי לאחר החזרה.
- המנוע אינו מופעל עדיין באפליקציה; לא בוצעו קומפילציה, בדיקה, הרצת פותר או יצירת APK. בדיקות V4 הקודמות היו Kotlin/JVM בלבד.

## 2. עקרון השילוב
**הקוד הקיים של האפליקציה נשאר בעל הסמכות על פעולות המשתמש, שעון, מצב, עזרי תצוגה, אחסון, אישורים והיסטוריה. V4 בלבד הוא בעל הסמכות על תכנון חדש.** לא בונים טיימר מקביל, פונקציית דירוג נוספת או עותק V4 מותאם.

ממשק מינימלי אחד, מחוץ ל-core: קלט מהאפליקציה → תרגום נקודתי לממשק V4 המקורי → קריאה ל-V4 במצב שנבחר → תרגום התוצאה למבני האפליקציה הקיימים → הצגה/אישור/יישום במנגנון הקיים. לא משנים תכנון לאחר דירוג (לרבות אורכים, מיוחדות, מזהים המשפיעים על אישור), לא קוראים למנוע הקודם כדי "לשפר" אותו, ולא מוסיפים חיפוש אחר תכנונים. לא להכניס Reference של Optimize לתוך Preserve.

החיבור שומר על הממשקים הישירים של V4: `Decisions4A.optimize(slices)` או `Decisions4A.preserve(slices, context)` בלבד, לפי בחירת המשתמש; `Decisions4A.nominate(ranked, context)`; רפרנס מיקום עצמאי `independentReference/decision` רק כשהכלל הקיים דורש זאת. החיבור לא מניח שכל תשובה היא אוטומטית או שבכל קלט יש פתרון. הטיפוסים הקיימים `Boundary/Receipt/Slice/StructuralFrontier.Context` מקבלים את העובדות הקונקרטיות של אותה פעולה; תוצאה SELECTED מכילה פאזות מאומתות; REVIEW/EMPTY/OutsideExactExtraction אינם היתר, אינם שווי ערך לסירוב משפטי/מוצרי ואינם אישור למנוע חלופי. מסלול חוקי נדרש יוצג למשתמש לפי המדיניות הקיימת. אם יתברר שבמקרה ממשי אין דרך להעביר עובדה דרך API זה, מציגים את הקלט, ההבדל והמשמעות ומקבלים החלטה לפני שינוי core. אין לפתוח גזירה מתמטית או להניח פער על סמך חוסר בדיקת Android.

המרת זמנים, מזהים ונתוני היסטוריה היא העברת נתונים בלבד. יש להשתמש במזהים המאושרים הקיימים ובמידע על פאזות מוגנות; לא לפשט אותם על ידי החלפה לאחר הציון/אישור. כל מנוחה מזכה 300 שניות לפחות מאפסת את 25/5, Pause אינו מזכה. אין שינוי בחוקי A/B, 25/5, איכות סיום, תועלת או משמעות חריגות.

## 3. הפיצ'ר החדש: שני מצבי תכנון עצמאיים
| נקודת שימוש | דרישה |
|---|---|
| Editor לפני בחירת מצב הרצה | המלצה: תכנון טיוטה ב-Optimize (ברירת המחדל), בלי בקר חדש ב-Editor. אין לקבוע שבחירה זו מחייבת את מבנה Preserve בהמשך. |
| Run / Confirm & Run | בתוך הדיאלוג הקיים לשעת סיום מציגים Optimize Distribution / Preserve Session Duration. ערך ראשון Optimize; אם השיעור נשמר, טוענים את בחירתו האחרונה לפי מזהה preset יציב, לא השם. שינוי/ביטול לפני התחלה לא כותבים העדפה. |
| לאחר Run מאושר | ההעדפה נשמרת לאותו סוג שיעור בלבד. מצב ההרצה נלכד כערך בלתי משתנה. אם התכנון הנבחר שונה מהתוכנית השמורה, מציגים את הצעת ההרצה בפועל לפני אישור. לא משנים את התוכנית השמורה בשקט. |
| Runtime | כל Next, Restart, Repeat Last, Resume, שינוי סיום התחלתי או פעולה תכנונית אחרת משתמשים באותו mode. Preserve מבצע את החישוב העצמאי לפי קידומת נומינלית ואז תועלת; אינו מקבל את מספר הסשנים/מבנה/תוצאת Optimize. |
| תפריט עליון | אינדיקציה read-only של הבחירה עבור ההרצה הפעילה; ללא מתג בזמן שיעור. |
| התאוששות | משחזרים את mode של ההרצה מה-checkpoint, לא מהעדפה שעשויה להשתנות. בהרצה ישנה ללא mode אין להמציא מצג כאילו כבר הופעלה V4; ממשיכים את הריצה הישנה לפי תאימות מאושרת, עד התחלת Run חדש. Start again חוזר לדיאלוג Run ובוחר מחדש בהתאם להעדפה. |

נקודת המדיניות היחידה הטעונה אימות מול החוזה והמשתמש לפני יישום: אם סיום השיעור לא השתנה אבל המשתמש בחר Preserve לאחר אישור טיוטת Optimize — ההמלצה היא לחשב הצעת Run לפי Preserve מתוך הכללים החוקיים המקוריים, להציג את השינוי אם יש, ולא לשנות את ה-preset השמור. אם לא מתבצע תכנון כלל (הפעלה מדויקת של תוכנית קיימת ומאושרת), לשמור אותה כפי שאושרה; אין להשתמש בתוצאת Optimize כאילוץ מלאכותי על תכנון Preserve. נדרש אישור להכרעה הזו אם אינה כבר מוגדרת במפורש במודל. לא ליישם אותה במסגרת החזרה.

## 4. מפת נקודות הקריאה המקוריות — Editor וספריית השיעורים
מיפוי מתוך מקור Android D168 (כל 49 קובצי Kotlin הראשיים נמצאים בעותק העבודה); העוגנים הם שמות פונקציות/מחלקות, לא מספרי שורות מהעותק ששונה.

| פעולה | שרשרת מקור D168 | שילוב ישיר ב-V4 | נשאר ללא שינוי |
|---|---|---|---|
| שיעור חדש; שינוי משך כולל, Summary, משך סשן רגיל והפסקה רגילה | SessionEditorScreen: EditorInput.toRules/המרת rules, invalidate, engine.generate(rules, ending) | לפנות פעם אחת לממשק תכנון Editor עבור טיוטה תקינה. להעביר תקציב, אורכים ושיטת סיום. לקבל ScheduleCandidate מתוך תוצאת V4 בלבד. | שדות, יחידות הקלט, פענוח, בדיקות קלט, תצוגת טיוטה וביטול אישור קודם |
| הוספה/הסרה/שינוי סדר קבוצות פתיחה, כמות, אורך, הפסקה אחרי קבוצה, Preparation; Session first/Break first | opening drafts + invalidate → ScheduleEngine.generate → build/chooseAutomatic | להעביר פתיחה/Preparation/Summary מוגנים, ראש משותף אם רלוונטי, ותקציב גמיש. לא לחשב אותם פעמיים. | עריכה/סידור קבוצה, חוקי פתיחה ומזהים |
| מיוחדות: משך, כמות, אוטומטי/ידני ו-ordinal | engine.generate → build/chooseAutomatic | להעביר genuine/replacement, ידני/אוטומטי, מיקומים מוגנים; להציג תוצאת V4, לא לקרוא chooseAutomatic הישן לתכנון חדש. | בחירת האופן, סידור ידני חוקי ותצוגה |
| Even/Remainder/Custom כולל בחירת Custom | generate; כברירת מחדל firstPass ו-Even אם זנב קצר; פיצול ישן בתוך ScheduleEngine | להעביר EndingRule מאושרת (Custom של Editor לפי הבחירה המדויקת); לקבל פאזות מהחישוב, לא לחלק שוב, לא לעגל אחרי דירוג. | תפריט, הצגת זכאות, min/גריד קלט ושאלת סיום כשנדרשת |
| D142/יתרת הפסקה סופית: חזרה ל-Editor, הארכת סשן סופי או Summary; המלצת הגדלת הפסקת פתיחה | candidate.tailBreakRemainder → דיאלוג → engine.generate על כל אפשרות מוגדרת | להשאיר את הבחירות המפורשות; להעביר כל קלט נבחר להכרעה קיימת, להציג רק הצעה חוקית. אין ליצור חלופות או מגבלת זמן חדשות. | החלטת המשתמש, אישור תקציב, ביטול, נתונים מקוריים |
| Review/אישור אזהרות ואז Save/Overwrite | engine.approve(candidate, acknowledgeWarnings) → catalog.save → generate/approve השוואה → open | האישור נקשר לתוצאת V4 שהוצגה ולא ל-plan חדש; לשמור את הרוויזיה המדויקת ואת היקף האישור. V4 רק לתכנון חדש; אימות תוכנית legacy עם החישוב הישן אך ורק כדי לשחזר ולאמת חתימה ישנה, לא לתת תכנון חדש. | Save/Overwrite, הודעת אישור, חתימה, הבחירה בספרייה |
| Edit/Open של saved Class ללא שינוי; Rename/Duplicate/Delete/Activate | PresetLibrarySection → PresetCatalog.state/open/checkedSession/rename/duplicate/delete/activate; generate לצורך אימות חתימה, rename/duplicate דרך save | לא מפעילים V4 עבור פעולת ניהול/קריאה גרידא, לא מחליפים חתימה קיימת. תכנון V4 רק לאחר שינוי אמיתי והצגת טיוטה חדשה. לשמור בדיוק פאזות שאושרו לרוויזיות V4, בגרסת נתונים תואמת אחורנית. בהעתקה/מחיקה לא משנים מצב הרצה פעיל; להגדיר העדפה לכל ID חדש לפי ברירת המחדל ולא לשייך לפי כותרת. | פעולות קטלוג, כל הנתונים הישנים, ID וחתימה, overwrite מפורש |

## 5. מפת נקודות הקריאה המקוריות — Run ו-Runtime
D168 מרכז את מרבית החישובים ב-`FinalPairCompensation.reflow` → `ConstraintFuturePlanner.plan`. זהו תפר ההחלפה הראשי, ולא בנייה מחדש של MonotonicSessionTimer. נדרש גם להחליף את חישוב המיקום שאחרי reflow כדי ש-V4 יהיה הפותר היחיד. `RunEndTimePlanner` נשאר בעל הפענוח של הזמן/דדליין. `SessionEditorScreen.timerAction/runTimedCue` נשארים בעלי העדכון ל-UI, ClassClockTracker, שמירת מצב, שמע ודוח.

| פעולה | קריאה בפועל ב-D168 | ממשק V4 ואופן סיום הפעולה |
|---|---|---|
| Run: שעון סיום רגיל או Custom Finish מוקדם/מאוחר; בחירות wheel והצעה | PresetLibrarySection.onRun → pendingRunApproval → RunEndTimePlanner.suggestedEndEpochMs / nextOccurrence / plan → FinalPairCompensation.reflowInitialFinish → ConstraintFuturePlanner.plan; לעיתים SpecialBreakRebalancer.rebalance | משמרים פענוח זמן והדדליין. עבור בקשת תכנון חדשה: rules, timeline מאושר, פאזות מוגנות, זמני התחלה/סיום, mode, Even/Remainder/Custom ואישורים → V4 → הצעת Run. אין reflow/relocation מהישן אחרי הפתרון. |
| Confirm & Run והתחלה בפועל | Confirm → RunEndTimePlanner.plan שוב → catalog.activate → LaunchedEffect → actualPlan → MonotonicSessionTimer.start שמחשב reflowInitialFinish שוב | מסלול אישור אחד שמחובר לתוצאה שהוצגה; אם זמן/קלט מהותי השתנה, לפי H11 להציג עדכון נדרש. להשתמש בתוצאה המדויקת, לא לבצע פעם נוספת חישוב זהה. להתקין את התכנון בבעלים המקורי של הטיימר ולשמור mode לאחר הצלחה. |
| Next, לרבות יעד Preparation, ordinary/Special, שינוי פאזות עתידיות | SessionTimerScreen dialog: nextRequiresRestWarning → proposeNext → reflow + recenterFutureSpecials; אישור → SessionEditorScreen.onNextPhase → runTimedCue → nextPhase → proposeNext | לתרגם snapshot לפני הפעולה ושעת הדגימה, target ומיקום ומשך מוגנים, cursor ותקציב כולל correction, היסטוריה ואישורים; V4 באותו mode; תוצאה/אזהרות מההצעה, לא משתי תכניות נפרדות; confirm/revalidate → עדכון מצב, cue ונעילת Repeat כמקודם. סוף/ Summary מוגן, אין חישוב לשם דילוג מוגן לא חוקי. |
| Restart current Session/Break | dialog: restartCurrentRequiresRestWarning → needsRestWarningBeforeFullAttempt; onRestartSession → restartCurrentSegmentKeepingEndTime → reflow + recenterFutureSpecials | להעביר את היעד המלא, מאז המנוחה המזכה, היסטוריית ניסיון קודם והתקציב. V4 → הצעה עם review ככל שנדרש; אין לשנות את אורך היעד המוגן; אותו cue שמייצר runTimedCue. Restart לא פותח את Repeat lock. |
| Repeat Last, לרבות בחירת Preparation מול פוזת פתיחה | repeatLastTargets → repeatLastRequiresRestWarning → onRepeatLast → repeatLastFullKeepingEndTime → reflow + recenterFutureSpecials | לשמור יעד מפורש, ניסיון מלא, reentry במקרים הרלוונטיים, היסטוריה בפועל, תקציב ואיסורים/נעילה. V4 מכריע; לא משנים פעולה ל-Undo; משמרים תוצאת reentry/אישורים ומעדכנים repeatLockedPhaseId רק לאחר commit. |
| Pause | onPauseResume → pause; תיעוד חלק הפעולה והקפאת cursor | **אין קריאה למנוע.** לוגיקת Pause הקיימת נשארת; הזמן הפיזי ממשיך והיסטוריה אינה מאופסת. |
| Resume/Continue לאחר Pause או Stop | onPauseResume → timerAction → resume; correctionAtCursor, אם משתנה התקציב reflow; אחרת חזרה בלי חישוב | רק כשנדרשת פעולה תכנונית להעביר snapshot/יעד/זמן אמיתי/תקציב/היסטוריה, אותו mode; V4, ללא הזזה אסורה של מיוחדת. active-final: לשמור ID/התחלה, רק חלק לא מבוצע כדין, Summary ודדליין. חזרה ללא שינוי תקציב נשארת פעולת שעון. |
| Resume מהתראת Pause האדומה | choosePauseWarning("resume") → timerAction → liveTimer.resume | אותו חיבור Resume בדיוק, לא מסלול חישוב שני. Snooze/ללא תזכורת אינן תכנון. Free Timer נפרד. |
| Continue בהרצה שנקטעה | pendingRecovery → Continue → catalog.activate/signature, ClassRunCheckpointStore.read/clockShift → restoreRecovery; paused/stopped → resume אוטומטי לפי הקוד הקיים | לשמור restore/clock shift ומניעת cues שהוחמצו; לא להחשיב זמן לא מתועד כ-work/rest. להרצת V4 לשחזר mode ו-scope; כל שינוי תכנון נדרש ב-Resume דרך אותה נקודת V4. להרצה ישנה ללא V4 לא לכתוב מצב חדש באופן שקט. |
| Start again לאחר interruption | pendingRecovery → Start again → pendingRunApproval | אותו מסלול Run, בחירת mode חדשה עם העדפה שמורה; אין תכנון כפול ואין שחזור הרצה נטושה. |
| restartFromBeginning / restartKeepingEndTime / restartCurrentSessionKeepingEndTime | APIs ציבוריים של MonotonicSessionTimer; בדיקת כל קובצי main מצאה שאין להם caller UI פעיל (ה-UI משתמש ב-restartCurrentSegmentKeepingEndTime); הראשון מתחיל מחדש, השני reflow לכל השיעור בדדליין המקורי, השלישי alias | לשמור תאימות API ולהפנות רק אם מופעלים לתכנון המקביל (Run חדש/תכנון שיעור מחדש בדדליין/Restart הרגיל). לא להוסיף כפתורים/הרשאות שלא היו. להכליל בבדיקת הכיסוי, לא להרחיב את מוצר D168. |
| מיקום אוטומטי וייצוב מיוחדת יחידה; 8pp | בעבר reflow ואז SpecialBreakRebalancer.rebalance/rebalanceByWork; מדיניות מחקר מאושרת מעבר ל-D168 | להשתמש בהכרעות V4 (מיקום, רפרנס עצמאי, שער 8pp וכלל ייצוב מיקום המיוחדת) בהתאם למודל, לא לייבא מנוע מיקום ישן או לכתוב ציון נוסף. זו אינה פעולה נפרדת של המשתמש אלא חלק מתוצאת אותן פעולות. |
| התקדמות רגילה, מעבר פאזה טבעי, Finish, Exit, Stop, תצוגות, הודעות ושמע | update/finishAtDeadline, SessionEditorScreen exit, pause/stop, ClassClockTracker, notifications, RuntimeTimeline, diagnostics | **אין תכנון חדש.** שומרים שעון, דדליין, מעקב, נעילת Repeat, אירועי שמע, סגירת checkpoint, chart, Free Timer, תזכורות, מסך/עוצמה, navigation. כל אלה צורכים את אותה תוצאת טיימר. |

## 6. תוכנית עבודה לביצוע — קו אחד מקצה לקצה, ללא שכבות מקבילות
| סדר | עבודה | תוצר / תנאי סיום |
|---:|---|---|
| 0 | החזרה שאושרה ומיפוי | רק D168 + שמונת blobs של V4 בעץ Android; תיעוד זה ונקודת השמירה הקודמת נשמרים. שלב זה מבוצע כעת בלבד. |
| 1 | מיפוי קלט/פלט מפורט של interface V4 המקורי, שימוש בהגדרות בדיקות המקור | מתאם קטן ליד נקודת החישוב. נתוני ScheduleCandidate/CompensatedTimeline, EndingRule, phase metadata, snapshot, history, receipt, זכאות/דדליין. ללא שינוי core. אם יש אי התאמה קונקרטית להציג עובדה ודוגמת קלט ללא הרצת בדיקה. |
| 2 | מסלול Editor אחד עובד בקוד, עם תכנון/תצוגה/אישור ושמירה | החלף את engine.generate עבור טיוטה חדשה והצג את התוצאה המקורית. המשך להשתמש ב-D168 רק לאימות/פתיחת legacy. חבר Even/Remainder/Custom, opening, מיוחדות ו-D142. הימנע מתכנון חוזר בכל recomposition כשהקלט זהה; חישוב רק במעבר קלט מהותי. |
| 3 | פיצ'ר Optimize/Preserve והפעלה | הוסף בחירה בדיאלוג Run, ברירת מחדל והעדפה לפי preset ID, העברה ל-V4 ישירות בהצעת סיום והפעלה. לא להפעיל Optimize בתוך Preserve. אפליקציה מציגה mode קבוע בתפריט העליון. שמירת העדפה רק לאחר Start מצליח; מצב הרצה נפרד מהעדפה. |
| 4 | פעולה Runtime אחת מקצה לקצה (Next), ואז שאר הפעולות | חבר דרך נקודות reflow/preview/commit הקיימות, reuse timerAction/runTimedCue. הצגה/אישור מדויק, היסטוריה, דדליין, cue, נעילה ונתונים. לאחר השלמה באותו מתאם חבר Restart/Repeat Last/Resume/alert וה-API הקיימים שאינם UI. לא ליצור dispatcher/timer מקביל. |
| 5 | יתר מסלולי ההכרעה ושמירת נתונים בהתאם למודל בלבד | A/B, 25/5, איכות סיום, default/Custom, מיקום, 8pp, ייצוב מיוחדת, review, איזון והיתר נלווים; שמירה מדויקת של רוויזיה ו-run עם mode ושחזור. לשמור מנגנוני clock/history/recovery, להימנע ממנגנון נוסף; רק שדות חדשים נחוצים. אין פתרון ישן כ-fallback לתכנון חדש. |
| 6 | קומפילציה של המקור המשולב ובניית DEV נפרדת | קודם לבדוק השגיאות הסטטיות/compile בלבד במסגרת המאושרת; APK debug .dev שאינו פוגע בגרסת Play/נתוני Stable, ללא העלאה/הפצה. לא קובעים מספר DEV/גרסה יציבה ללא החלטה; לא הרצות ללא אישור. |
| 7 | אימות משולב במכשיר Android | לאחר הצגת תוכנית בדיקות סופית ואישור מפורש, לבדוק את זרימת המשתמש, חוקי התכנון ושמירת פונקציות קיימות. למדוד זמן עד להצגת תשובה, ביצוע פעולה, זיכרון PSS/heap, GC, אי חסימת UI, שעון וצפצופים. אין ספי ביצועים חדשים או טענה על כל מרחב התכנון. |

בכל שלב להציג diff ממוקד של נקודת החיבור, לוודא שמונה ה-blobs של המנוע לא השתנה, ולשמור commit DEV עם תיעוד. לא לשכתב החלטות שהושלמו, לא לסטות למחקר. אם יש פער מוכח שמחייב שינוי במנוע, לעצור את הנתיב ולבקש אישור מפורש לאחר תיאור עובדתי. לא לעכב חיבור פעולות לא תלויות בגלל אפשרות תאורטית בלבד.

## 7. תוכנית אימות מוצעת (לא אישור להרצה)
שומרים את תקציב התוכנית שכבר הוצע, לא מוסיפים בדיקות ללא אישור. כל fixture יכלול מצב, פאזות, mode, סיום, פעולה/רצף, expected מהמודל ומהתפקוד הקיים, actual ולוג. אין להפעיל סבב כעת.

| קבוצת בדיקה | תרחישים | בקשות מתוכננות |
|---|---:|---:|
| Editor — פתיחה, סיום, מיוחדות, אישורים, D142 | 24 | 24 |
| Run — בחירת mode, ברירת מחדל, Finish ללא שינוי/מוקדם/מאוחר | 18 | 18 |
| Runtime — ארבע פעולות × שני modes × שלושה סיומים × שני הקשרי מיוחדות, כולל פעולות מקבילות | 48 | 48 |
| שימוש טבעי — 12 רצפים עם ארבע פעולות תכנון, שעון והיסטוריה | 12 | 48 |
| שמירה/העדפות/התאוששות ותאימות Stable legacy, ביטול ושינוי קלט | 12 | 12 |
| ביצועי Android בפועל — 8 מקרי עומס מייצגים | 8 | 8 |
| סה"כ | 122 | 158 |

מקסימום 200 בקשות כוללות לסבב המוצע, כולל כל חישוב נוסף שנדרש בזרימה, ולא מריצים גם את הסבב הזה לפני אישור. לתעד בנפרד קריאות V4 למצב הנבחר ולרפרנס מיקום. לעצור אם נדרש מעבר לתקציב, ולהסביר. ה-JVM המקורי נשאר מאומת בהתאם ל-30 הבדיקות בלבד; לא מריצים אותן מחדש כברירת מחדל. בדיקות Android אינן אימות ביצועים לכל התחום. תיעוד raw logs, מקור SHA, תוצאות ואירועים ב-GitHub. שלב 8 אינו מאושר.
