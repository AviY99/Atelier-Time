# 4א V3 — שלב 4: שמונה בדיקות העומס אחרי א׳+ב׳+ג׳
20.12.2026. מקור המנוע שנבדק: a5cd8792260a19bf268308951ce779ec22fa0b0a. הרצה [50669819684](https://github.com/AviY99/Atelier-Time/actions/runs/50669819684), משלבת את אותם שמונה קלטים בדיוק של PHASE2_4A_EIGHT_WORKLOADS_2026_12_20.md. לכל מקרה JVM עצמאי, אותו heap, JFR ו־time; אין הרצה חוזרת. 
| ID | דקות | הקשר | מצב | Special | Optimize ms | סיום ms | Peak RSS KiB | תוצאה / n / slots |
|---:|---:|---|---|---:|---:|---:|---:|---|
|1|60|Editor|Optimize|1|29|67|109428|SELECTED 3 / [1]|
|2|60|Runtime|Optimize|2|128|177|106952|SELECTED 3 / [1,2]|
|3|120|Editor|Optimize|1|37|78|109520|SELECTED 6 / [3]|
|4|120|Runtime|Preserve|2|157|204|113556|SELECTED 6 / [2,4]|
|5|240|Editor|Optimize|2|36|96|114612|SELECTED 12 / [4,8]|
|6|240|Runtime|Optimize|3|404|511|156484|SELECTED 13 / [1,2,3]|
|7|600|Editor|Optimize|3|68|315|145596|SELECTED 30 / [8,15,22]|
|8|600|Runtime|Preserve|4|1367|12127 עד כשל|906388|FAIL Java heap space|
**7/8** לעומת 2/8 קודם. לא הושלם שלב 4; שלב 5 טרם הורץ. שלב 3 עבר לאחר ג׳: 1117ms ו־350292 KiB. 
## אבחון הכשל
Optimize במצב 8 הושלם עם U=20117831600040/656100000000. הכשל ב-sameK/phaseEquality (StructuralFrontier4A.kt:364–365) בעת חישוב השוויון הסימבולי בין המבנים, ולא בחילוץ האופטימום, חוק 25/5 או Q. מתוך 341 דגימות ExecutionSample, 234 (68.62%) כוללות sameK/phaseEquality; מתוך 1568 דגימות הקצאה 1026 (65.43%) כוללות sameK/phaseEquality; ספירת מסגרות כוללנית, לא מדידת משך מדויקת או מספר בתים. המיקום הנוכחי [כל x לפני כל y] עלול להגדיל את גרף ההכרעות הבינרי מעריכית אפילו לשוויון פשוט. במסגרת ג׳ ניתן לשזור x_i,y_i; שינוי ייצוג בלבד, ללא שינוי נוסחאות/חוקים או מרחב.
## ראיות
כל 8 קובצי ZIP המקוריים נשמרו; SHA256 זהה ל-digest של Actions ובדיקת CRC עברה. לוגים מלאים של 9 jobs נשמרו לידם. הבינארי המהודר הוא תוצר ביניים הניתן להרכבה מהמקור, artifact 17383378781, SHA256 bf867d6abc5b07b13d26aec0b79501ed57f37932bf4e5340a0cb97eba812b9b1; אינו חלק מ-8 חבילות המדידה שנשמרו.
| Artifact | ID | SHA256 | Git blob |
|---|---:|---|---|
|4a-v3-stage4-workload-1.zip|17382544605|9ad548e1253b146821b220ddc848c4db857c6a3d300488983502fce52dae53c2|e5a3891aa3478b4a34e3d78b8ca7666598093539|
|4a-v3-stage4-workload-2.zip|17383916330|a5228b9a69bef913eb1ec4008826272dda7ff7e5cb4f878d304bef984551f01e|05331f57c5df0bfa5f03d226e90bbb4fb3b3615b|
|4a-v3-stage4-workload-3.zip|17383925839|e16e32eee65bcd3f1ea8637ba52fd84f943d68d33e26906a131c3b4eb4dc1093|0aef379dbd3fdb7fc7ec0b47884c363b9888d0fa|
|4a-v3-stage4-workload-4.zip|17383492105|c35d78bb2d6ca3e26f313ae1762afb5bb561bd4ea7b173c530c3e87a694a8a04|edb9332cd1f29c04610853d6d22b80d0d66f6d7f|
|4a-v3-stage4-workload-5.zip|17383153463|3a5030379cf748ec3b85745b3650cecbb2768405460a3cd4d0370d31ac3a1f24|e316e835910b526e55c2973667eda571a7882639|
|4a-v3-stage4-workload-6.zip|17383662509|a31726c516ee1560c9fd207d6f46da3f1312c4b5511a7df3e384422691aded79|db16cfdfe4eaa207e2aef0981c7fa020064fb10e|
|4a-v3-stage4-workload-7.zip|17383402850|01fa5337d8a621b9dcb24009133686c6bd42752cccaa4cc06b7bb052140ecf80|dd6602678bb5a843e32f5d176bc8924f84f1edc4|
|4a-v3-stage4-workload-8.zip|17383449230|a887eb8b25c3c28b6eabad09cb5a756b26c5569b0d2446a4709848dfab1c6158|e5b6c88bb71e67be2bdae90b814e6e7c8752e768|

[חבילות המחקר והלוגים](../qa/unified-planner-research/math4a-verification/v3-stage4/). מהדורה 3 נשארת המקור המתמטי המחייב. Stable22 ו-main לא שונו.
