# Nuit Verrouillée — Architecture technique et décisions

> Application Android native (Kotlin, Jetpack Compose, Material 3), `minSdk 29`,
> `compileSdk`/`targetSdk 37`.
> Appareil de référence : **Oppo Find X9 Pro, ColorOS 17 / Android 17**.
> Ce document décrit l'architecture, les contraintes de la plateforme et les décisions
> techniques. Les procédures de test manuel sont dans [`TESTING.md`](TESTING.md) ; le statut des
> ressources tierces est dans [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

> **Décision structurante : pas de Device Owner.** Ce choix évite une réinitialisation d'usine et
> conduit à un verrou de niveau **N2** : épinglage d'écran + service d'accessibilité + overlay +
> Ne pas déranger. Les options N1/Device Owner sont décrites plus bas comme référence, mais ne
> sont pas implémentées.

---

## 1. Résumé exécutif

**Aucune des quatre approches, utilisée seule, ne donne un verrou fiable sur ColorOS 17.**

La combinaison la plus solide serait Device Owner + DND/overlay + accessibilité + écran plein
écran, mais le provisionnement Device Owner impose une réinitialisation d'usine et n'est pas
garanti sur toutes les builds ColorOS. Le projet retient donc **A + B + C sans D** :

- **A — écran plein écran** comme surface de verrou ;
- **B — Ne pas déranger Priorité + overlay** comme couche de confinement ;
- **C — service d'accessibilité** comme chien de garde et capteur du geste d'urgence.

Deux niveaux de dégradation sont affichés en permanence dans l'interface :

| Niveau | Condition | Blocage obtenu |
|---|---|---|
| **N2 renforcé** | Overlay + accessibilité + DND accordés | Épinglage d'écran, relance du verrou, volet refermé, DND. Contournable par un utilisateur qui connaît les manipulations Android. |
| **N2 dégradé** | Une couche manque | Écran plein écran + DND et relance au mieux. L'application le signale clairement et continue de verrouiller. |

L'ancien niveau **N1 — kiosque réel** nécessiterait Device Owner : `setUninstallBlocked`,
`setStatusBarDisabled` et `setLockTaskFeatures(NONE)` ne sont pas disponibles ici.

Deux limites sont assumées dès la conception :

1. Le bouton **Power** n'est pas interceptable par une application : l'écran peut toujours être
   éteint.
2. Le redémarrage, le mode sans échec, le recovery et la désinstallation restent possibles
   physiquement. Ce sont aussi les soupapes de secours de l'utilisateur.

---

## 2. Contraintes Android 17 et ColorOS 17

### 2.1 Android 17 (API 37)

- **Types de foreground service obligatoires** (depuis API 34). L'application utilise
  `specialUse` avec un sous-type déclaré : c'est le type adapté à un verrou nocturne et il est
  autorisé au démarrage depuis `BOOT_COMPLETED`, contrairement à `dataSync`, `mediaPlayback`,
  `camera`, `microphone` ou `phoneCall`.
- **Alarmes exactes** : `SCHEDULE_EXACT_ALARM` est refusé par défaut aux nouvelles installations
  ciblant API 33+. `USE_EXACT_ALARM` est accordé à l'installation pour une application de type
  réveil et n'est pas révocable. Les deux sont déclarés ; l'application vérifie
  `canScheduleExactAlarms()` et prévoit un repli `setAndAllowWhileIdle` avec watchdog.
- **`SYSTEM_ALERT_WINDOW`** : accordable par intent, mais depuis API 31 toute application peut
  masquer les overlays des autres (`HIDE_OVERLAY_WINDOWS`). Android 12+ interdit aussi les
  overlays au-dessus de certains écrans système (volet, dialogue Power, réglages). Un overlay
  n'est donc jamais une barrière de sécurité.
- **Démarrage d'Activity depuis l'arrière-plan** interdit (API 29+) sauf si l'application détient
  `SYSTEM_ALERT_WINDOW` ou est Device Owner. C'est pourquoi l'overlay est indispensable pour
  réafficher le verrou après extinction ou redémarrage.
- **`USE_FULL_SCREEN_INTENT`** : nécessaire au réveil et à la notification de secours.
- **Keyguard et chiffrement FBE** : après un redémarrage, `BOOT_COMPLETED` n'arrive qu'après le
  premier déverrouillage. Avant cela, le keyguard système protège l'appareil ; le verrou reprend
  ensuite automatiquement.

### 2.2 ColorOS 17 (couche Oppo)

Contraintes observées sur l'appareil de référence et prises en charge par l'application :

- **Nettoyage agressif en arrière-plan** : l'application peut être tuée malgré le foreground
  service, notamment écran éteint prolongé. L'assistant demande donc les exclusions de batterie
  et d'activité en arrière-plan.
- **Lancement automatique** désactivé par défaut : sans lui, `BOOT_COMPLETED` ne réveille pas
  l'application.
- **Activité en arrière-plan** par application : nécessaire pour les lancements d'Activity depuis
  le service.
- **Verrouillage dans les récents** : évite qu'un balayage des récents tue l'application.
- **Économiseur d'énergie** et gel des applications inutilisées : peuvent modifier les règles de
  survie du service.
- **Overlays** : ColorOS applique ses propres filtres ; un overlay peut être refusé même si la
  permission est cochée.
- **Permission « Lock screen cover »** : sans elle, `setShowWhenLocked` est ignoré et le keyguard
  système recouvre le verrou dès la mise en veille. ColorOS affiche un dialogue au premier
  verrouillage ; aucune API ne permet de la demander ou de la vérifier avant.
- **Confirmation d'épinglage** : sans Device Owner, le premier `startLockTask()` déclenche la
  feuille système « App is pinned » (`Got it` / `No thanks`). Ce n'est pas une Activity et elle
  n'apparaît pas dans `uiautomator dump`. Elle doit être acceptée à la main, une fois par session.
- **Épinglage ignoré après un arrêt forcé** : après un `am force-stop`, ColorOS peut ignorer
  silencieusement `startLockTask()` sans exception ni feuille. La session continue alors sans
  épinglage (overlay + accessibilité + DND) et journalise `RECOVERY|PIN state=…`.
- **Accessibilité coupée à chaque démarrage** : après un redémarrage, `accessibility_enabled`
  repasse à 0 et la liste des services est vidée. Aucune API ne permet à l'application de se
  réactiver elle-même. Le mode passe en dégradé jusqu'à réactivation manuelle.
- **Lancement d'Activity au boot** : Android 12+ refuse `startActivity` depuis un receiver ou un
  service au démarrage, même avec `SYSTEM_ALERT_WINDOW`. Parade : créer un overlay système
  transparent de 1 px juste avant le lancement, puis utiliser une notification à intention plein
  écran en secours.
- **Alarmes exactes** : même avec « Alarmes et rappels » accordé, `setExactAndAllowWhileIdle`
  peut être enregistré avec une fenêtre d'une heure. Le début et la fin utilisent `setAlarmClock`,
  exact sans permission ; l'icône de réveil système qui en résulte est assumée.

La fiabilité repose donc sur du code résilient (AlarmManager, foreground service, `BOOT_COMPLETED`,
watchdog) **et** sur un onboarding qui obtient réellement les exclusions ColorOS.

---

## 3. Comparaison des approches

### A. Activity plein écran + Lock Task / Screen Pinning (sans Device Owner)

- **Blocage faible** : `startLockTask()` sans Device Owner correspond à l'épinglage d'écran.
  L'utilisateur sort en maintenant Retour + Récents ou par le geste « glisser et maintenir ». Le
  volet et le menu Power restent accessibles au niveau système.
- **Killer ColorOS** : très exposé ; si l'Activity est tuée, l'épinglage tombe.
- **Alarmes système** : continuent de sonner via full-screen intent, parfois par-dessus
  l'épinglage.
- **Verdict** : insuffisant seul ; excellente surface de verrou, mauvaise serrure.

### B. DND « alarmes uniquement » + overlay plein écran

- **Blocage moyen au mieux** : le DND règle le bruit, pas l'interface. L'overlay ne couvre pas le
  volet, la barre d'état, le dialogue Power ou le keyguard.
- **Piège** : `INTERRUPTION_FILTER_ALARMS` bloque aussi les appels des contacts VIP. Il faut donc
  `PRIORITY` avec « alarmes + appels des favoris », ce qui suppose que les VIP soient favoris
  dans le carnet et que l'utilisateur active cette exception DND.
- **Verdict** : indispensable comme couche, jamais comme serrure.

### C. Service d'accessibilité seul

- Ne peut pas empêcher l'ouverture d'une application, ni bloquer de façon garantie le volet, le
  menu Power ou le keyguard.
- **Intérêt réel** : filtrer les touches Volume pour capter le geste d'urgence quand l'Activity
  n'est pas au premier plan ; refermer le volet
  (`GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE`) ; détecter les changements de fenêtre et ramener
  le verrou ; demander la mise en veille réelle en fin de session.
- **Verdict** : chien de garde et capteur, pas verrou.

### D. Device Owner via ADB + Lock Task complet

- Seul vrai kiosque : `setLockTaskPackages`, `setLockTaskFeatures(NONE)`,
  `setStatusBarDisabled(true)`, `setUninstallBlocked(true)`.
- **Provisionnement destructif** : `dpm set-device-owner` exige un appareil sans compte, en
  pratique une réinitialisation d'usine. Certaines builds ColorOS le refusent ou le cassent après
  mise à jour OTA.
- En kiosque strict, une notification full-screen de l'Horloge système est masquée : une alarme
  intégrée à l'application reste nécessaire.
- **Verdict** : écarté, réinitialisation d'usine refusée.

---

## 4. Architecture retenue

```
┌──────────────────────────────────────────────────────────────────┐
│                        UI Compose (dark only)                    │
│  MainScreen · OnboardingScreen · EmergencySettings · LogsScreen  │
└───────────────▲──────────────────────────────▲───────────────────┘
                │ StateFlow                     │ Intents
┌───────────────┴──────────────────────────────┴───────────────────┐
│                         NightModeController                      │
│  enterMode() / endMode(reason) / checkDeadline() / beginEmergency│
│  garde-fous : durée max 12 h, suspension après urgence, horloge  │
└───┬───────────┬──────────────┬──────────────┬────────────────────┘
    │           │              │              │
┌───▼────┐ ┌────▼─────┐ ┌──────▼──────┐ ┌─────▼─────────────┐
│Scheduler│ │GuardService│ │   Kiosk     │ │   AlarmEngine     │
│AlarmMgr │ │FGS specialUse│ │pinning N2  │ │setAlarmClock +   │
│+BOOT    │ │START_STICKY │ │overlay     │ │AlarmActivity      │
│watchdog │ │tick 30 s    │ │relance     │ │(audio USAGE_ALARM)│
└─────────┘ └──────────────┘ └────────────┘ └───────────────────┘
    │              │               │                │
┌───▼──────┐ ┌─────▼────────┐ ┌────▼─────────┐ ┌────▼────────────┐
│NightRcvr │ │Accessibility │ │DndController │ │EmergencyCountdown│
│boot/time │ │(key filter,  │ │PRIORITY +    │ │geste / code +     │
│pkg/alarm │ │shade, refocus│ │alarmes+favoris│ │annulable 20–300 s│
└──────────┘ └──────────────┘ └──────────────┘ └───────────────────┘
                               │
                      ┌────────▼─────────┐
                      │ SettingsStore    │  SharedPreferences + JSON
                      │ EventLog (file)  │  local, jamais réseau
                      └──────────────────┘
```

### 4.1 Paquetage

```
com.nuitverrouillee.app
├── NuitApp.kt          (Application : canaux de notification, réparation, replanification)
├── ui/                 (MainActivity, MainScreen, SplashScreen, LockHoloOverlay,
│                        OnboardingScreen, EmergencySettingsScreen, LogsScreen, Components, theme)
├── core/               (NightModeController, Kiosk, TimeWindow, LockAnnouncePolicy, LockAnnounceText,
│                        LockHoloPolicy, EmergencyCode, PanicGestureDetector, DndController,
│                        CallHelper, UiGuard)
├── data/               (NightSettings, AppTheme, SettingsStore, EventLog, AppTrace, ScheduleState)
├── schedule/           (NightScheduler, NightReceiver)
├── service/            (NightGuardService, Notifications)
├── alarm/              (AlarmEngine, AlarmActivity, LockAnnounce, LockAnnounceClips)
├── lock/               (LockActivity, EmergencyCountdownActivity)
├── accessibility/      (NightAccessibilityService)
└── onboarding/         (Onboarding, OemIntents, ContactsHelper)
```

Il n'y a ni paquetage `admin/` (pas de Device Owner), ni `WatchdogWorker` : le watchdog est une
alarme `AlarmManager` à +15 min, suffisante et sans dépendance WorkManager.

Tests JVM : `app/src/test/java/com/nuitverrouillee/app/` — `core/` (`TimeWindow` 16,
`EmergencyCode` 7, `LockAnnouncePolicy` 3, `LockAnnounceText` 5, `LockHoloPolicy` 5),
`alarm/` (`LockAnnounceClips` 5) et `data/` (`SettingsTest` 10, `TraceFileTest` 4,
`ScheduleStateTest` 3), soit **58 tests**.

Ressources multimédias : 141 clips vocaux `lock_announce_*.mp3` et un son de démarrage
`lock_holo_boot.mp3` dans `res/raw/`, la vidéo `holo_lock.mp4`, et deux sprites de lune dans
`res/drawable-nodpi/` conservés pour le repli Compose.

### 4.2 Machine à états du mode

```
IDLE ──(heure début && jour actif && switch ON)──► ARMING
ARMING ──(permissions minimales OK)──► LOCKED
ARMING ──(permissions manquantes)──► DEGRADED_LOCKED  (mode dégradé, alerte à l'écran)
LOCKED ──(heure fin | durée max 12 h | sortie d'urgence confirmée)──► ENDING
ENDING ──(restauration DND / lock task)──► IDLE
LOCKED ──(process tué)──► relance par AlarmManager +15 min / BOOT
```

Toute transition est journalisée : début, fin normale, fin d'urgence avec méthode, coupure de
durée maximale, redémarrage, changement de niveau.

### 4.3 Fiabilité et reprise

1. **Démarrage** : `AlarmManager.setAlarmClock()` sur l'heure de début. Sur ColorOS 17,
   `setExactAndAllowWhileIdle` peut être dégradé en fenêtre d'une heure même avec « Alarmes et
   rappels » accordé ; `setAlarmClock` reste exact. Un **contrôle +3 min** après le début
   (`setExactAndAllowWhileIdle`, repli `setAndAllowWhileIdle`) rattrape un déclenchement raté.
2. **Fin** : `setAlarmClock()` également, pour que la sortie soit exacte même si le processus a
   été tué et que le watchdog tarde.
3. **Watchdog** : alarme exacte toutes les 15 min pendant le verrou ; vérifie l'échéance, relance
   le service et l'écran de verrou, puis se replanifie.
4. **Service** : `NightGuardService` en `specialUse`, `START_STICKY`, `stopWithTask=false`,
   notification discrète, tick interne de 30 s. `onTaskRemoved` et `onDestroy` replanifient le
   watchdog et journalisent `SERVICE_KILLED`.
5. **Réveil du processus** : `NightReceiver` gère `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`,
   `TIME_SET`, `TIMEZONE_CHANGED`, `LOCALE_CHANGED`, puis replanifie tout et reprend la session.
6. **Replanification systématique** : chaque entrée/sortie d'écran, changement de réglage ou
   retour au premier plan reprogramme début, fin, watchdog et réveil (idempotent).
7. **Garde-fou absolu** : fin réelle = `min(heure de fin, début + durée max)`, durée maximale 1 à
   12 h. À chaque tick, `now >= endAt` déclenche `endMode()`. Le motif est journalisé. Une fin ne
   coupe pas une alarme de réveil déjà en train de sonner.
8. **Journal** : fichier local append-only, rotation vers 256 Ko, copie presse-papiers uniquement,
   aucune I/O réseau (aucune permission `INTERNET`).
9. **Réparation au démarrage du processus** : session expirée → `restoreIfStale()` puis fin
   immédiate ; session encore active → le DND n'est jamais restauré au milieu de la nuit, il est
   ré-armé en Priorité, le verrou est réaffiché et les alarmes de fin et de watchdog sont
   replanifiées.
10. **Redémarrage complet** : la reprise n'a lieu qu'après le premier déverrouillage FBE.
    `Kiosk.launchLock()` crée un overlay transparent de 1 px le temps du lancement, le retire
    ensuite et vérifie que le verrou est visible ; sinon il poste une notification à intention
    plein écran. L'accessibilité coupée par ColorOS doit être réactivée manuellement.
11. **Réarmement ciblé** : `NightAccessibilityService.onServiceConnected()` replanifie les alarmes
    sans lancer de verrou ni d'interface ; `NightModeController.onUiResume()` replanifie si
    l'interrupteur est actif et que l'état connu (`ScheduleState`, compteur de démarrages système)
    indique qu'aucune alarme `START` n'est armée. `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED` et
    `START` vérifient l'accessibilité et postent une notification si elle est coupée.
12. **Trace de planification** : chaque succès/échec d'`AlarmManager` est consigné avec horodatage,
    action et exception dans `app_trace.log`, borné aux 50 dernières entrées, sans donnée
    personnelle ; la trace est lisible dans le Journal local.

---

## 5. Sortie d'urgence

### 5.1 Deux méthodes toujours actives

| Méthode | Détection | Intérêt |
|---|---|---|
| **Geste matériel** : Volume Bas maintenu ≥ 2 s, puis 5× Volume Haut en < 5 s sans relâcher | `dispatchKeyEvent` dans `LockActivity` + `onKeyEvent` du service d'accessibilité en secours | Contraignant, peu probable par inadvertance dans une poche, utilisable écran noir pur. |
| **Code long** : 10 à 16 chiffres sur pavé numérique | Hash **PBKDF2-HMAC-SHA256**, sel aléatoire 128 bits, 120 000 itérations | Fonctionne même si le geste matériel est indisponible ou l'accessibilité coupée. |

Si les 5 appuis arrivent avant la fin des 2 s de maintien, le détecteur affiche 5/5 et déclenche
à l'échéance des 2 s tant que Volume Bas reste enfoncé. Relâcher avant 2 s annule et remet le
compteur à zéro.

Le service d'accessibilité rend les touches à `LockActivity` dès que le verrou est visible ; un
seul compte à rebours peut donc s'ouvrir.

### 5.2 Compte à rebours

Après validation du geste ou du code, `EmergencyCountdownActivity` s'affiche en plein écran avec
un délai configurable de **20 à 300 s** (60 s par défaut) et un bouton **« Annuler et rester
verrouillé »**. À zéro :

1. arrêt de l'épinglage, restauration du DND et des autres états ;
2. journal `EMERGENCY_EXIT(method, duration)` ;
3. retour à l'écran principal.

### 5.3 Suspension après sortie

Si la sortie a lieu pendant une fenêtre active, l'état passe à **Suspendu** jusqu'à la fin de
cette fenêtre : pas de réarmement automatique. Le bouton **« Réactiver pour cette nuit »** ou un
basculement OFF/ON de l'interrupteur général efface la suspension et relance immédiatement le
verrou. Hors fenêtre active, aucune suspension n'est enregistrée.

### 5.4 Accès permanent

- **112** : bouton discret mais toujours présent dans le panneau d'urgence ; `ACTION_CALL` avec
  `tel:112`, composeur système.
- **VIP** : liste de contacts configurée, accessible depuis le panneau d'urgence ; appel direct.
- **Appels entrants VIP** : DND en mode `PRIORITY` avec catégorie alarmes, et au mieux les VIP
  marqués favoris (`WRITE_CONTACTS`, avec consentement). Android n'offre pas d'API pour ajouter
  un numéro arbitraire à la liste blanche DND : le réglage manuel « Appels des favoris » reste
  nécessaire.

### 5.5 Secours indépendants de l'application

1. **Redémarrage forcé** (Power environ 10 s) : le mode ne reprend qu'après le premier
   déverrouillage.
2. **Mode sans échec** : les applications tierces ne démarrent pas ; accès normal au système et
   désinstallation possible.
3. **ADB** : `adb shell am force-stop com.nuitverrouillee.app`, puis `adb uninstall`.
4. **Filet de sécurité** : coupure automatique à 12 h maximum.

---

## 6. Réveil, annonce vocale et hologramme

### 6.1 Alarme de réveil

- `AlarmManager.setAlarmClock()` : exacte, visible dans l'interface système, survit à Doze.
- `AlarmActivity` : `showWhenLocked`, `turnScreenOn`, `FLAG_KEEP_SCREEN_ON`, audio
  `USAGE_ALARM`, vibration, boutons **Arrêter** et **Reporter N min** (1 à 30, 5 par défaut).
- L'alarme survit à la fin du verrou : si l'heure de fin tombe pendant la sonnerie, le mode se
  termine mais le réveil continue jusqu'à **Arrêter** ou une sortie d'urgence.
- En N2, c'est le seul réveil garanti : celui de l'Horloge système peut être recouvert par le
  verrou ou le DND. Le réveil est optionnel et indépendant de l'heure de fin.

### 6.2 Annonce vocale de verrouillage

- Au début effectif du verrou (`NightModeController.enterMode`, hors verrou de test), un son de
  démarrage puis une voix annoncent : « Verrouillage du téléphone pendant X heures. ». La durée X
  est calculée depuis la fin réelle de la session (`endAt`), arrondie à la minute la plus proche
  et plafonnée par la durée maximale. Modifier l'heure de début, l'heure de fin ou la durée
  maximale modifie donc automatiquement la phrase.
- Aucune alarme séparée n'est planifiée : l'annonce suit le démarrage réel du verrou.
- Lecture en `AudioAttributes.USAGE_ALARM` + `CONTENT_TYPE_SPEECH`, avec un `PARTIAL_WAKE_LOCK`
  borné à 30 s. L'écran n'est jamais rallumé.
- Les clips sont pré-générés et embarqués dans `res/raw` : 141 clips
  (`lock_announce_h_1..12`, `lock_announce_he_1..11`, `lock_announce_m_1..59`,
  `lock_announce_only_1..59`) et le son de démarrage `lock_holo_boot.mp3`. Aucun moteur TTS
  externe ni réseau n'est utilisé à l'exécution.
- `LockAnnouncePolicy.shouldAnnounce` exige le mode actif, l'annonce activée et hors verrou de
  test. `LockAnnounceText` calcule la phrase et `LockAnnounceClips` choisit la suite de clips
  (plafond 12 h).
- Journal : `LOCK_ANNOUNCE|start source=… minutes=… clips=… phrase="…"` puis
  `LOCK_ANNOUNCE|stop reason=done|session_end|disabled|replaced|timeout|error`.

### 6.3 Hologramme de verrouillage

- Condition : écran visible (`PowerManager.isInteractive` et écran de verrou lancé) et annonce
  autorisée (`LockHoloPolicy.shouldShow`). Si l'écran est éteint, le journal reçoit
  `LOCK_HOLO|skip reason=screen_off` et aucune lumière n'est produite.
- **Rendu principal** : lecture de la vidéo embarquée `res/raw/holo_lock.mp4` (5 s, 1080 × 1920,
  30 i/s, H.264 High, muette) avec les API natives `MediaPlayer` + `TextureView`, sans dépendance
  supplémentaire et sans permission réseau. La vidéo est centrée sans déformation sur fond noir,
  volume forcé à 0 et sans focus audio pour ne pas gêner l'annonce. Les touchers sont consommés
  pendant la lecture, mais les touches Volume restent traitées par `LockActivity` : le geste
  d'urgence fonctionne et interrompt la lecture.
- **Repli** : si « Réduire les animations » est actif (`ANIMATOR_DURATION_SCALE <= 0`), l'ancienne
  scène Compose est affichée en image fixe pendant 1,8 s. Si la préparation ou la lecture vidéo
  échoue (ou dépasse 3 s de préparation), l'ancienne animation Compose prend le relais :
  croissant en fil de fer puis lune lumineuse, anneaux, orbites, textes et onde vocale pendant
  5,4 s (7 s pour une durée en heures et minutes). Les deux sprites WebP de lune restent
  embarqués pour ce repli.
- La vidéo est libérée à la fin de la lecture, à la sortie d'urgence, à la fin du verrou ou à la
  désactivation. Un chien de garde de 8 s termine l'hologramme si le lecteur ne signale jamais la
  fin.
- Le bouton **« Tester l'animation »** lance le même rendu en aperçu depuis l'écran principal.
- Journal : `LOCK_HOLO|start source=… minutes=… durationMs=… phrase="…"`,
  `LOCK_HOLO|fallback reason=…`, `LOCK_HOLO|stop reason=done|timeout|interrupted`.

---

## 7. Permissions et composants déclarés

| Permission | Usage | Accord |
|---|---|---|
| `SCHEDULE_EXACT_ALARM` + `USE_EXACT_ALARM` | planification exacte | runtime / auto |
| `RECEIVE_BOOT_COMPLETED` | replanification après démarrage | normale |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | service de nuit | normale + type déclaré |
| `POST_NOTIFICATIONS` | notification discrète du service | runtime |
| `SYSTEM_ALERT_WINDOW` | relance de l'écran depuis l'arrière-plan | spécial |
| `ACCESS_NOTIFICATION_POLICY` | Ne pas déranger | spécial |
| `BIND_ACCESSIBILITY_SERVICE` | geste de secours et chien de garde | manuel |
| `USE_FULL_SCREEN_INTENT` | réveil et notification de secours | spécial |
| `CALL_PHONE` | appels VIP (112 exempté) | runtime |
| `READ_CONTACTS` / `WRITE_CONTACTS` | sélection VIP et marquage favori | runtime |
| `WAKE_LOCK`, `DISABLE_KEYGUARD`, `VIBRATE`, `MODIFY_AUDIO_SETTINGS` | écran, réveil, audio | normales |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | exemption batterie | spécial |
| `QUERY_ALL_PACKAGES` | non utilisé — requêtes `<queries>` ciblées | — |
| `BIND_DEVICE_ADMIN` | non utilisé — Device Owner hors périmètre | — |
| `INTERNET` | jamais déclarée | — |

Composants : `MainActivity`, `LockActivity`, `AlarmActivity`, `EmergencyCountdownActivity`,
`NightGuardService`, `NightAccessibilityService`, `NightReceiver`.

---

## 8. Écrans

0. **Splash** : au lancement par l'icône uniquement — écran système puis overlay Compose animé
   d'environ 1,95 s (logo, étoiles, nom), statique 600 ms si les animations sont réduites ;
   l'accueil est composé en dessous.
1. **Principal** : interrupteur général, horaires, jours actifs, carte d'état (Inactif / Activé /
   Verrouillé N2 renforcé ou dégradé / Suspendu avec bouton « Réactiver pour cette nuit »),
   prochaine échéance, alertes de permissions, section **Apparence** (ligne de teinte 0–359°),
   section **Hologramme et annonce vocale** (texte dynamique, interrupteur, bouton « Tester
   l'animation »), section **Écran nocturne** (interrupteur et délai 15 s à 5 min), section
   Réveil, accès à l'assistant, à l'urgence, au journal et aux tests.
2. **Assistant d'installation** : liste de vérifications avec statut, boutons « Ouvrir » et
   chemins ColorOS indicatifs, interrupteurs de confirmation pour les réglages non détectables.
3. **Urgence** : méthode privilégiée, code long (10 à 16 chiffres), délai de compte à rebours
   (20 à 300 s), durée maximale (1 à 12 h), contacts VIP, bouton de marquage favori et
   avertissement DND.
4. **Verrou** : noir OLED, horloge, heure de fin, réveil prévu, badge de niveau, lien discret
   « Sortie d'urgence » ouvrant le panneau 112 / VIP / code.
5. **Compte à rebours** : plein écran, compteur, barre de progression, bouton Annuler.
6. **Journal** : liste horodatée, trace de planification (50 entrées), copie dans le presse-papiers,
   effacement.
7. **Réveil** : plein écran, boutons Arrêter et Reporter.

---

## 9. Limites non garanties

1. **Interception du bouton Power** : impossible ; l'écran s'éteint toujours.
2. **Confinement hermétique en N2** : impossible. Volet, menu Power, sortie de l'épinglage et
   masquage d'overlay restent possibles.
3. **Alarme de l'Horloge système** : non garantie pendant le verrou, d'où le réveil intégré.
4. **Appels entrants VIP** : dépendent du réglage manuel DND « Appels des favoris ».
5. **Device Owner** : volontairement hors périmètre ; `setStatusBarDisabled`,
   `setUninstallBlocked` et `setLockTaskFeatures(NONE)` ne sont pas disponibles.
6. **Survie au killer ColorOS** : mitigée par foreground service, watchdog, démarrage automatique
   et exemption batterie, sans certitude absolue. Un kill brutal peut laisser une fenêtre non
   verrouillée jusqu'au watchdog.
7. **Redémarrage nocturne** : pas de verrou actif avant le premier déverrouillage FBE ; le
   keyguard système protège entre-temps.
8. **Désinstallation et désactivation** : toujours possibles.
9. **Mode sans échec** : désactive l'application ; c'est une soupape de secours voulue.
10. **112 sous verrou** : dépend du composeur après `stopLockTask()` ; à tester sur l'appareil.
11. **Sortie de l'épinglage** : le geste système reste actif ; le service réaffiche le verrou mais
    une action non autorisée a pu être vue pendant la brèche.
12. **Geste d'urgence** : fonctionne là où l'application reçoit les touches (verrou au premier
    plan ou accessibilité active). Sur ColorOS 17, lorsque l'appareil est réellement endormi
    (Power, AOD ou `GLOBAL_ACTION_LOCK_SCREEN`), les touches Volume sont routées vers le service
    média et le filtre d'accessibilité ne les reçoit plus. Le verrou conserve donc l'appareil
    interactif en écran noir pur ; sinon il faut rallumer puis refaire le geste, ou utiliser le
    code.
13. **Confirmation d'épinglage** : feuille « App is pinned » à accepter ; ignorée, le verrou
    fonctionne sans épinglage. Après un arrêt forcé, ColorOS peut ignorer silencieusement les
    demandes jusqu'à la session suivante.
14. **Icône de réveil** : le début et la fin planifiés par `setAlarmClock` affichent une icône et
    une entrée d'alarme dans le système.
15. **Accessibilité après redémarrage** : coupée par ColorOS et non réactivable par l'application ;
    le mode reste dégradé jusqu'à réactivation manuelle.
16. **Veille ColorOS du keyguard** : sur un verrouillage sécurisé, ColorOS applique son propre
    délai d'environ 15 s et peut endormir l'écran indépendamment du minuteur de l'application.
17. **Fin de session en écran noir pur** : la veille réelle est demandée via
    `GLOBAL_ACTION_LOCK_SCREEN` puis le verrou se ferme ; sans accessibilité, le verrou se ferme
    quand même et l'accueil peut apparaître avant la veille système.

---

## 10. Risques projet et parades

| Risque | Impact | Parade |
|---|---|---|
| Permissions overlay/accessibilité refusées | verrou dégradé | badge et bandeau explicites, assistant détaillé, verrou maintenu |
| Application tuée la nuit | fenêtre non verrouillée | watchdog 15 min, `START_STICKY`, contrôle +3 min, journal `RECOVERY`, onboarding ColorOS |
| Alarme de réveil muette | réveil raté | audio `USAGE_ALARM`, DND catégorie alarmes, test dans la checklist |
| Verrou impossible à lever (touches HS, code oublié) | blocage | durée max 12 h, code de secours, mode sans échec, ADB |
| Restauration incomplète après crash | mode Priorité resté actif | `finally`, `restoreIfStale()`, ré-armement Priorité si session active, `NightReceiver` idempotent |
| Faux positifs du geste d'urgence | sortie involontaire | deux touches, maintien 2 s, compte à rebours annulable |
| Sortie de l'épinglage | accès bref à une autre application | accessibilité et service réaffichent le verrou ; limite documentée |
| Versions Gradle/AGP/Compose | build cassé | versions figées et wrapper fourni ; build, tests et lint vérifiés |

---

## 11. Décisions retenues

1. **Pas de Device Owner** : N2 uniquement, sans réinitialisation d'usine.
2. **Alarme intégrée** (`setAlarmClock` + `AlarmActivity`), en plus de l'Horloge système laissée
   intacte. Seul réveil garanti ; ne sonne que si l'interrupteur général est actif ; une garde
   empêche la fin de verrou d'annuler la sonnerie du jour.
3. **Sortie d'urgence** : geste Volume Bas maintenu ≥ 2 s + 5× Volume Haut, plus code long de 10
   à 16 chiffres. Les deux méthodes restent toujours actives.
4. **DND en mode PRIORITÉ** (alarmes + appels des favoris), jamais « alarmes uniquement ».
   Sauvegarde et restauration de la politique système.
5. **N2 dégradé** : l'application verrouille quand même et signale le niveau, plutôt que de
   refuser.
6. **Suspension réactivable** : après une sortie pendant une fenêtre active, pas de réarmement
   automatique avant la fin de la fenêtre, mais bouton et interrupteur permettent de reprendre
   immédiatement.
7. **Hologramme et annonce** : déclenchés par le démarrage effectif du verrou, sans alarme
   séparée ; durée calculée depuis la fin réelle ; vidéo native avec repli Compose ; aucune
   lumière écran éteint.

---

## 12. Fonctionnalités complémentaires

### 12.1 Écran nocturne

Trois approches ont été évaluées sur ColorOS 17 :

- **Retrait de `FLAG_KEEP_SCREEN_ON`** : l'écran suit le délai de veille système, ni fiable ni
  réglable finement.
- **Extinction réelle via `GLOBAL_ACTION_LOCK_SCREEN`** : l'écran s'éteint, mais une fois
  l'appareil non interactif les touches Volume sont routées vers le service média et le geste
  d'urgence n'est plus reçu. Écartée pendant le verrou ; conservée pour la mise en veille en fin
  de session.
- **Écran noir pur + luminosité minimale** : contenu masqué, luminosité de fenêtre à 0,
  `FLAG_KEEP_SCREEN_ON` posé uniquement dans cet état ; l'activité reste interactive et le geste
  d'urgence fonctionne. Méthode retenue.

Fonctionnement : après le délai sans interaction (`screenOffDelaySeconds`, 15/30/60/120/300 s,
30 s par défaut), `LockActivity.enterBlackout` masque l'interface, arrête le ticker d'horloge et
journalise `SCREEN|off method=blackout`. Le premier toucher ou une touche Volume réaffiche le
verrou sans clic (`SCREEN|on method=interaction`). Le bouton Power endort réellement l'appareil
(`SCREEN|off origin=system`). En fin de session en écran noir, l'application demande la mise en
veille via l'accessibilité puis ferme le verrou.

### 12.2 Splash screen

- Au lancement par l'icône uniquement (`MAIN`/`LAUNCHER`, hors historique et hors session), thème
  de démarrage noir, écran système Android 12+, puis overlay Compose : logo en fondu et léger
  zoom, étoiles, nom qui glisse. Durée totale d'environ 1,95 s ; l'accueil est composé en dessous.
- « Réduire les animations » (`ANIMATOR_DURATION_SCALE <= 0`) : affichage statique de 600 ms.
- Jamais de splash lors d'un lancement par le verrou, une alarme, une notification ou une
  session active ; rejoué si l'on appuie de nouveau sur l'icône alors que l'application est
  ouverte (`onNewIntent`).

### 12.3 Teinte libre et cadres colorés

- `NightSettings.themeHue` (0 à 359, défaut 216) remplace les anciens thèmes nommés, migrés
  automatiquement : `BLUE` 216, `RED` 0, `GREEN` 146, `AMBER` 40, `VIOLET` 258, `ORANGE` 26.
- `paletteFor(hue, lock)` génère les palettes par `Color.hsv`. En mode application, l'accent et
  les cadres (`outline` et `outlineVariant`) suivent la teinte. En mode verrou, le fond reste noir
  pur avec des accents très sombres.
- `HueBar` dessine un dégradé arc-en-ciel continu, accessible au toucher et au glissement, avec
  sémantique et plage 0–359.

### 12.4 Compte à rebours et suspension

- `NightSettings.MIN_COUNTDOWN_SECONDS = 20`, `MAX_COUNTDOWN_SECONDS = 300`, valeur par défaut
  60 ; la normalisation borne toute valeur héritée.
- `TimeWindow.suspensionEnd` ne renvoie une fin de suspension que pendant une fenêtre active, et
  `suspensionActive` ignore les valeurs résiduelles plus courtes qu'une fenêtre. Tout démarrage
  effectif efface la suspension ; l'interface propose « Réactiver pour cette nuit ».

### 12.5 Médias et repli

- La voix et le son de démarrage sont embarqués dans `res/raw` ; la lecture utilise
  `MediaPlayer` sans réseau.
- La vidéo `holo_lock.mp4` est lue par `MediaPlayer` dans une `TextureView` ; le lecteur est
  libéré de façon idempotente et un repli Compose reste disponible avec les deux sprites WebP.
- La provenance et le statut de redistribution de ces ressources sont documentés dans
  [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

---

## 13. Qualité et vérifications

- `.\gradlew.bat testDebugUnitTest` : 58 tests JVM verts (logique de fenêtre, code d'urgence,
  annonce vocale, hologramme, réglages, trace bornée et état de réarmement).
- `.\gradlew.bat lintDebug` : 0 erreur (avertissements tolérés).
- `.\gradlew.bat assembleDebug` et `assembleRelease` : compilation vérifiée avec JDK 21.
- `assembleRelease` utilise `keystore.properties` (non versionné) ou les variables
  d'environnement `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` et
  `RELEASE_KEY_PASSWORD`. Sans configuration, le build release produit un APK non signé.
- Les tests manuels et les limites connues sont décrits dans [`TESTING.md`](TESTING.md).
