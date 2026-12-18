# חתימה קבועה לגרסה היציבה

האפליקציה היציבה משתמשת במזהה חבילה נפרד:
`com.yohanan.fastpairwidget.stable`

אין למזג או להפיץ APK יציב לפני שמוגדר מפתח חתימה קבוע ונשמר גיבוי שלו.

## GitHub Actions secrets נדרשים

יש להגדיר במאגר, תחת Settings → Secrets and variables → Actions, את ארבעת ה-secrets הבאים:

- `ANDROID_KEYSTORE_BASE64` — קובץ keystore מקודד Base64.
- `ANDROID_KEYSTORE_PASSWORD` — סיסמת ה-keystore.
- `ANDROID_KEY_ALIAS` — alias של המפתח.
- `ANDROID_KEY_PASSWORD` — סיסמת המפתח.

אין להעלות keystore או סיסמאות ל-Git, ל-Issues, ל-Pull Requests או לצ'אט.

## יצירת keystore חד-פעמי

יש ליצור keystore מסוג PKCS12 או JKS עם `keytool`, לשמור עותק גיבוי מוצפן מחוץ למאגר, ולהגדיר את ערכי הסיסמה כ-GitHub Actions secrets. אותו keystore ואותו alias חייבים לשמש בכל גרסה עתידית.

## בנייה

לאחר הגדרת כל ארבעת ה-secrets, מפעילים ידנית את workflow:
`Build signed stable APK`

ה-workflow נכשל בכוונה אם חסר secret כלשהו. הוא מאמת את חתימת APK לפני העלאת artifact.

## זהירות

- לא לייצר מפתח חדש לכל build.
- לא לשנות את applicationId של האפליקציה היציבה אחרי ההפצה הראשונה.
- להעלות versionCode בכל עדכון.
- לשמור עותק גיבוי של keystore והסיסמאות. אובדן המפתח מונע עדכון רגיל של ההתקנה הקיימת.
- גרסת preview משתמשת ב-package נפרד ומיועדת לבדיקה בלבד.
