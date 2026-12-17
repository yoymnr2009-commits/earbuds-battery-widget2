# הגדרת חתימת APK — פעם אחת בלבד

הגדרה זו נדרשת כדי שגרסאות עתידיות יותקנו כעדכון מעל האפליקציה הקיימת.

## יצירת המפתח בטלפון (Termux)

1. הורד את קובצי המאגר למכשיר ופתח את ZIP, או פתח את המאגר ב-Termux.
2. התקן את הכלים פעם אחת:
   `pkg install openjdk-21 python`
3. הרץ מתוך תיקיית הפרויקט:
   `bash scripts/create-signing-config.sh`

הסקריפט יוצר:
- מפתח פרטי קבוע בתיקייה `~/.fastpair-signing/fastpair-release.jks`
- קובץ הגדרה סודי `~/.fastpair-signing/ANDROID_SIGNING_CONFIG.json`

## הוספת הסוד ב-GitHub

1. פתח את המאגר: https://github.com/yoymnr2009-commits/earbuds-battery-widget2
2. היכנס ל-Settings → Secrets and variables → Actions.
3. לחץ New repository secret.
4. Name: `ANDROID_SIGNING_CONFIG`
5. Value: העתק את כל התוכן של הקובץ `ANDROID_SIGNING_CONFIG.json` (שורה אחת).
6. שמור.

## חשוב מאוד

- אין להעלות את קובץ ה-JKS או את קובץ ה-JSON ל-Git.
- אין לשלוח אותם בצ'אט או לאדם אחר.
- שמור גיבוי פרטי של `fastpair-release.jks`. אם יאבד, לא ניתן יהיה לחתום באותה זהות על עדכונים לאפליקציה שכבר הותקנה.
- לא ליצור מפתח חדש לכל גרסה. משתמשים באותו מפתח תמיד.
- לאחר הוספת הסוד, כל Push ל-main יבנה APK חתום ויפרסם Release אוטומטית.
- התקנת עדכון בטלפון עדיין דורשת אישור מערכת Android.
