# Modèle de règles ProGuard.
# L'application n'active pas la minification pour l'instant.
# Les règles ci-dessous sont conservées pour un futur build release minifié.

-keepattributes SourceFile,LineNumberTable
-keep class com.nuitverrouillee.app.service.NightGuardService { *; }
-keep class com.nuitverrouillee.app.accessibility.NightAccessibilityService { *; }
-keep class com.nuitverrouillee.app.schedule.NightReceiver { *; }
-keep class com.nuitverrouillee.app.alarm.AlarmActivity { *; }
