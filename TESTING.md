# Checklist de tests manuels

À exécuter **sur l'appareil cible** avant la première nuit réelle, puis **après chaque mise à jour
ColorOS ou de l'application**.

- **Appareil de référence : Oppo Find X9 Pro / ColorOS 17 / Android 17.** C'est le seul appareil
  sur lequel le comportement a été vérifié.
- Cocher `[x]` quand le résultat attendu est observé.
- Noter tout écart dans la colonne « Observations ».
- Les tests marqués **⚠ destructif** modifient des réglages système : prévoyez de les restaurer.
- Les commandes ADB supposent que le débogage USB est activé et que l'APK est installé.

## 0. Préparation

| # | Action | Attendu |
|---|---|---|
| 0.1 | `adb devices` | Appareil listé en `device`, débogage USB autorisé. |
| 0.2 | `adb push app\build\outputs\apk\debug\app-debug.apk /data/local/tmp/nuit.apk` puis `adb shell pm install -r -t /data/local/tmp/nuit.apk` | `Success`. Sur ColorOS 17, `adb install` en flux peut échouer avec `Failure [-99]`. |
| 0.3 | `adb logcat -c` puis `adb logcat \| Select-String "nuitverrouillee\|AndroidRuntime"` | Aucun crash au lancement. |
| 0.4 | Relever l'état initial : DND, volume alarme, accessibilité, batterie | Permet de vérifier la restauration après tests. |
| 0.5 | Ouvrir l'app | Écran sombre, état **Inactif**, aucune erreur. |
| 0.6 | `.\gradlew.bat testDebugUnitTest` | 58 tests verts : `TimeWindow` (16 : fenêtres, plafond, suspension limitée à la fenêtre active, décalage par changement d'heure de début), `EmergencyCode` (7), `LockAnnouncePolicy` (3 : annonce au démarrage planifié, muette en test ou interrupteur coupé), `LockAnnounceText` (5 : phrase et durée, heures/minutes, singulier/pluriel, plafond), `LockAnnounceClips` (5 : choix des clips embarqués, son de démarrage en tête), `LockHoloPolicy` (5 : hologramme seulement écran allumé, durée d'affichage, grand affichage, demande consommée une fois), `SettingsTest` (10 : teinte libre 0–359°, compte à rebours 20–300 s, délai d'écran, annonce vocale active par défaut / désactivation conservée), `TraceFileTest` (4 : limite 50 entrées, persistance, exception/échappement, texte) et `ScheduleStateTest` (3 : état START armé, invalidation au redémarrage, réarmement à l'ouverture). |
| 0.7 | `.\gradlew.bat lintDebug` | 0 erreur (avertissements tolérés). |

## 1. Installation et onboarding

| # | Action | Attendu |
|---|---|---|
| 1.1 | Ouvrir **Assistant d'installation** | Liste des vérifications avec statut, chemins ColorOS indicatifs. |
| 1.2 | Accorder les notifications (bouton Ouvrir) | Ligne verte, notification permanente discrète possible. |
| 1.3 | Accorder **Alarmes et rappels** | Ligne verte ; si refusée, le début et la fin restent exacts (`setAlarmClock`), seuls le contrôle +3 min et le watchdog sont inexacts. |
| 1.4 | Accorder **Afficher par-dessus** | Ligne verte, badge « N2 renforcé » possible. |
| 1.5 | Accorder **Accès Ne pas déranger** | Ligne verte. |
| 1.6 | Activer le **service d'accessibilité** | Ligne verte ; l'app reste stable au retour. |
| 1.7 | Activer **Démarrage automatique**, **Activité en arrière-plan**, **Verrouiller dans les récents** puis basculer les interrupteurs manuels | Les trois passent « Confirmé ». |
| 1.8 | Terminer l'assistant | Retour à l'écran principal ; la carte d'alerte disparaît si tout est vert. |
| 1.9 | Couper une permission (ex. overlay) et revenir | La carte réapparaît, l'état indique **dégradé** le cas échéant. |
| 1.10 | Section **Aide ColorOS** de l'écran principal | Aide « Lancement automatique » et « Activité en arrière-plan » ; le bouton ouvre la fiche de l'application (`ACTION_APPLICATION_DETAILS_SETTINGS`). |

## 2. Planification

| # | Action | Attendu |
|---|---|---|
| 2.1 | Régler début = dans 2 min, fin = dans 4 min, jour courant coché, interrupteur ON | État **Activé**, « Prochaine activation » cohérente. |
| 2.2 | Attendre l'heure de début | Écran de verrouillage s'affiche seul (ou notification plein écran si overlay refusé). |
| 2.3 | Vérifier `adb shell dumpsys alarm \| Select-String nuitverrouillee` | Alarmes `START`, `START_CHECK`, `END`, `WATCHDOG` présentes. |
| 2.4 | Attendre l'heure de fin | Verrou levé automatiquement, DND restauré, journal `MODE_END`. |
| 2.5 | Tester un jour **non coché** | Aucun verrou à l'heure prévue. |
| 2.6 | Fenêtre traversant minuit (ex. 23:00 → 06:30) | Verrou actif après minuit, fin correcte le lendemain. |
| 2.7 | Changer l'heure système (**⚠ destructif**) | Replanification immédiate (receiver `TIME_SET`), pas de double verrou. |
| 2.8 | Changer de fuseau (**⚠ destructif**) | Replanification, heure de fin recalculée. |
| 2.9 | Redémarrer le téléphone, déverrouiller une première fois | Le mode reprend si on est dans la fenêtre (`BOOT_COMPLETED`), sous réserve de l'accessibilité coupée par ColorOS. |
| 2.10 | Désactiver l'interrupteur général | Toutes les alarmes sont annulées, état **Inactif**. |
| 2.11 | Couper l'accessibilité puis redémarrer sans ouvrir l'app | Notification « Accessibilité désactivée : le verrou ne pourra pas fonctionner. Touchez pour la réactiver » (ouvre `ACTION_ACCESSIBILITY_SETTINGS`), message rouge dans l'écran principal, trace `ACCESSIBILITY_OFF` et journal `ACCESSIBILITY`. |
| 2.12 | Refuser `POST_NOTIFICATIONS` (Android 13+) puis redémarrer | Aucun crash ; l'événement reste dans la trace avec `notification=not_posted`. |
| 2.13 | Fenêtre courte traversant un redémarrage : vérifier `dumpsys alarm` après `BOOT_COMPLETED` sans ouvrir l'app | Alarme `START`/`START_CHECK` recréée par le receiver ; si l'accessibilité est réactivée, `onServiceConnected` réarme aussi les alarmes sans lancer de verrou. |
| 2.14 | Ouvrir l'app alors que la trace indique que START n'est pas armé | La trace (Journal local, 50 dernières entrées) contient `setAlarmClock:START OK` et/ou `resume_rearm`, et l'alarme `START` réapparaît dans `dumpsys alarm`. |
| 2.15 | Couper une permission puis vérifier **Journal local** | Chaque échec de planification est consigné avec horodatage, action et exception ; la trace reste limitée à 50 entrées. |

## 3. Écran de verrouillage et confinement

| # | Action | Attendu |
|---|---|---|
| 3.1 | Tester le verrou (2 min) | Écran noir OLED, horloge, « Verrouillé jusqu'à … », badge de niveau. |
| 3.2 | Capturer l'écran (Power + Volume Bas ou raccourci) | Capture **noire / refusée** (`FLAG_SECURE`). |
| 3.3 | Appuyer sur Retour, Home, Récents | Aucun effet visible ; l'écran de verrou reste. |
| 3.4 | Glisser depuis le haut (volet) | Volet refermé ou inaccessible ; sinon retour au verrou < 2 s. |
| 3.5 | Ouvrir une autre app (via notification, récents, assistant) | Retour forcé au verrou, journal `LOCK_TASK`/`RECOVERY`. |
| 3.6 | Éteindre l'écran (Power), attendre 5 s, rallumer | Écran de verrou réaffiché automatiquement. |
| 3.7 | Tenter de quitter l'épinglage (glisser vers le haut et maintenir, ou Retour + Récents) | Sortie possible : c'est une **limite N2 connue**, à consigner. Retour au verrou ensuite. |
| 3.8 | Vérifier `adb shell dumpsys activity \| Select-String LockTask` (section contenant `mLockTaskModeTasks`) | Mode épinglé actif (`mLockTaskModeState=PINNED`). Accepter la feuille SystemUI « **App is pinned** » → **Got it** (invisible dans `uiautomator dump`). |
| 3.9 | Simuler un appel entrant (appeler depuis un autre téléphone) | L'UI d'appel reste accessible, le verrou ne la recouvre pas. |
| 3.10 | Attendre le délai d'écran nocturne (15 s pour un test rapide), sans toucher | Écran tout noir, contenu absent du dump UI, luminosité minimale ; journal `SCREEN\|off method=blackout` ; `mWakefulness=Awake`, `zen_mode=1`, `LockActivity` au premier plan. |
| 3.11 | En écran noir, toucher l'écran une fois | L'interface du verrou réapparaît **sans clic** ; journal `SCREEN\|on method=interaction` ; minuteur relancé. |
| 3.12 | En écran noir, faire le **geste physique** Volume Bas maintenu + 5× Volume Haut | Le geste est reçu (l'appareil reste interactif) : `SCREEN\|on method=interaction`, puis `EMERGENCY_REQUEST\|method=gesture`, compte à rebours affiché ; « Annuler et rester verrouillé » → `EMERGENCY_CANCELLED`, retour au verrou, `zen_mode=1`. |
| 3.13 | En écran noir, appuyer sur Power, attendre 2 s, réappuyer sur Power | 1er appui : veille réelle (`SCREEN\|off origin=system`, `mWakefulness=Dozing`). 2e appui : `SCREEN\|on`, verrou réaffiché, session et DND conservés. |
| 3.14 | Laisser la session se terminer alors que l'écran est en noir pur (ou endormi) | `DND\|restored`, `MODE_END\|reason=scheduled_end`, `zen_mode=0` ; l'écran n'affiche pas l'accueil en pleine lumière (mise en veille réelle : `Dozing`/`mScreenState=OFF`) ; au réveil, keyguard système. |
| 3.15 | Désactiver « Éteindre l'écran pendant le verrou » | Aucun écran noir après le délai ; l'écran suit la veille système, le verrou se réaffiche au rallumage. |
| 3.16 | Laisser l'écran noir pur sans interaction plus de 15 s (keyguard sécurisé) | Limite ColorOS : le keyguard peut endormir l'écran (`SCREEN\|off origin=system`, délai `activityTimeoutWM=15000`) ; au rallumage, le verrou revient. Non bloquant. |

## 3 bis. Splash screen, teinte de couleur et apparence

| # | Action | Attendu |
|---|---|---|
| S.1 | Fermer l'app (ou la relancer depuis une tâche vide) puis l'ouvrir par l'**icône** | Écran système noir (icône) puis overlay Compose : logo en fondu + léger zoom, étoiles, « Nuit Verrouillée » qui glisse ; durée ≈ 2 s ; passage fluide vers l'accueil déjà chargé, sans clic ni blocage. |
| S.2 | Lancer le verrou (test ou alarme) ou ouvrir l'app par une notification / les récents | **Aucun splash** : le verrou, l'alarme ou l'accueil s'affiche directement. |
| S.3 | Activer « Réduire les animations » (`adb shell settings put global animator_duration_scale 0`), relancer par l'icône (**⚠ destructif**, remettre 1 ensuite) | Splash **statique court** (logo + nom, sans mouvement, ~0,6 s), puis accueil. |
| S.4 | Appuyer de nouveau sur l'icône alors que l'app est déjà ouverte | Le splash est rejoué (`onNewIntent`), puis retour à l'écran en cours. |
| S.5 | Réglages → Apparence → **ligne de teinte** : toucher puis glisser du rouge au violet en passant par le bleu | Dégradé arc-en-ciel continu, pouce cerclé qui suit le doigt, libellé « Teinte N° » mis à jour ; application immédiate des accents et des **cadres** (sections, boutons, champs) ; préférence `themeHue` mise à jour (0–359). |
| S.6 | Tuer l'app puis la rouvrir | La teinte choisie est conservée. Revenir sur ≈ 216° (bleu par défaut) à la fin. |
| S.7 | Ouvrir le verrou (test) avec plusieurs teintes (rouge, bleu, violet) | Fond **noir pur**, teinte très sombre de la couleur choisie, cadres discrets, textes lisibles sans éblouir ; contraste suffisant dans les réglages (mode sombre AMOLED). |
| S.8 | Section « Écran nocturne » : basculer l'interrupteur, choisir 15 s / 30 s / 1 min / 2 min / 5 min | Choix immédiatement persisté (`screenOffEnabled`, `screenOffDelaySeconds`) ; remettre **30 s** et activé à la fin. |
| S.9 | Mettre à jour depuis une version à ancien thème (`"theme":"RED"` etc.) | La teinte migre vers l'équivalent en degrés (Rouge 0°, Vert 146°, Ambre 40°, Violet 258°, Orange 26°) sans perte du réglage. |

## 4. Sortie d'urgence

| # | Action | Attendu |
|---|---|---|
| 4.1 | Sur l'écran de verrou : maintenir Volume Bas enfoncé pendant **2 s** et, **sans le relâcher**, appuyer 5× Volume Haut en < 5 s | Compteur « Geste d'urgence : n/5 », puis compte à rebours à l'échéance des 2 s. Un geste où Volume Bas est relâché avant les appuis ne déclenche rien. |
| 4.2 | Faire la même séquence en **relâchant Volume Bas avant 2 s** | Aucun déclenchement, compteur remis à 0 (faux positif évité). |
| 4.3 | Depuis une autre app pendant le verrou (accessibilité active) : même geste | Compte à rebours s'ouvre (le service capte les touches, puis les rend au verrou dès qu'il est visible). |
| 4.4 | Pendant le compte à rebours : « Annuler et rester verrouillé » | Retour au verrou, journal `EMERGENCY_CANCELLED`. |
| 4.5 | Laisser le compte à rebours aller à 0 | Verrou levé, DND restauré, journal `EMERGENCY_EXIT`, écran principal. |
| 4.6 | Après une sortie d'urgence, rester dans la même nuit | **Pendant** une fenêtre active : état **Suspendu**, pas de réarmement automatique avant la fin de la fenêtre ; détail « relance automatique en pause jusqu'à HH:MM. Le verrou reste réactivable. » et bouton « **Réactiver pour cette nuit** ». **Hors fenêtre** (test en journée) : aucune suspension, état **Activé**. |
| 4.7 | Lendemain : nouvelle fenêtre | Réarmement normal. |
| 4.8 | Panneau d'urgence → « Saisir le code de secours » : mauvais code | « Code incorrect », journal `EMERGENCY_BAD_CODE`, verrou maintenu. |
| 4.9 | Bon code | Compte à rebours s'ouvre. |
| 4.10 | Code avec 9 chiffres | Bouton OK désactivé (format 10–16). |
| 4.11 | Désactiver l'accessibilité puis refaire le geste depuis une autre app | Geste inopérant hors verrou (limite documentée) ; le code fonctionne toujours. |
| 4.12 | Appuyer sur Power pendant le compte à rebours | Écran s'éteint ; au rallumage le décompte reprend (ou le verrou reste). |
| 4.13 | Pendant le verrou, ouvrir la notification du mode nuit → action « Sortie d'urgence » | Même compte à rebours, aucune levée immédiate. |
| 4.14 | Pendant le verrou, tenter d'ouvrir l'écran principal (notification, récents) | Retour immédiat au verrou, l'écran principal ne reste pas affiché. |
| 4.15 | Faire le geste **physique** alors que l'appareil est réellement endormi (écran réellement éteint / AOD, sans mode noir pur) | Attendu sur ColorOS 17 : le geste n'est **pas reçu** (touches volume routées vers le service média, journal inchangé). Rallumer avec Power puis refaire le geste, ou utiliser le code. Limite documentée. |
| 4.16 | État **Suspendu** (sortie d'urgence en fenêtre active) : appuyer sur « **Réactiver pour cette nuit** » | Journal `RECOVERY\|suspension_cleared source=manual`, puis `MODE_START` immédiat (si la fenêtre est encore active) ; la préférence `suspended_until` disparaît. |
| 4.17 | État **Suspendu** : basculer l'interrupteur général OFF puis ON | OFF → « Inactif » (`MODE_END\|reason=user_disabled`) ; ON → « Activé », suspension levée (`switch_enabled=true suspension_cleared`), alarme de début replanifiée. |
| 4.18 | Écran Urgence → curseur « Compte à rebours avant déverrouillage » : glisser au minimum | Le curseur s'arrête à **20 s** (libellé « 20 s », mention « Minimum 20 s ») ; préférence `countdownSeconds=20`. Un réglage inférieur (5 s) est ramené à 20 s. |

## 5. Appels 112 et VIP

| # | Action | Attendu |
|---|---|---|
| 5.1 | Verrou actif → panneau d'urgence → « Appeler le 112 » | Composeur système s'affiche avec `112` ; l'épinglage est levé. |
| 5.2 | Annuler l'appel, revenir | Écran de verrou réaffiché et ré-épinglé < 2 s. |
| 5.3 | Ajouter 2 VIP (sélecteur système) | Noms et numéros corrects dans la liste. |
| 5.4 | Verrou actif → appeler un VIP | Composeur prérempli, appel possible. |
| 5.5 | « Marquer les VIP comme favoris » | Message de confirmation ; étoiles visibles dans Contacts. |
| 5.6 | DND « Appels des favoris » actif, appeler depuis un VIP | Le téléphone sonne malgré le mode Priorité. |
| 5.7 | Appeler depuis un numéro non VIP | Appel silencieux/rejeté par le DND (attendu). |

## 6. Réveil

| # | Action | Attendu |
|---|---|---|
| 6.1 | Régler le réveil à +2 min, verrou actif | À l'heure : écran de réveil, son `USAGE_ALARM`, vibration. |
| 6.2 | « Arrêter le réveil » | Son coupé, notification retirée, retour au verrou si la session dure encore. |
| 6.3 | « Reporter de 5 min » | Son coupé, nouvelle sonnerie ~5 min plus tard. |
| 6.4 | Régler réveil = heure de fin | La sonnerie **continue** malgré la fin du verrou ; elle s'arrête manuellement. |
| 6.5 | Réveil quand le téléphone est en veille profonde | Sonnerie à l'heure (`setAlarmClock`), écran allumé. |
| 6.6 | Baisser le volume alarme à 0 → nouveau test | Vérifier si la sonnerie reste audible ; certaines ROM lient les deux. Consigner le résultat. |
| 6.7 | DND actif, réveil | Sonnerie autorisée (catégorie alarmes). |
| 6.8 | Redémarrer le téléphone après le réveil | Réveil reprogrammé pour le lendemain. |
| 6.9 | Réveil désactivé | Aucune alarme de réveil planifiée. |

## 6 bis. Annonce vocale au verrouillage

| # | Action | Attendu |
|---|---|---|
| 6b.1 | Ouvrir l'app, section « Hologramme et annonce vocale » | Interrupteur « Hologramme et annonce au verrouillage » **activé par défaut** (même avec des préférences antérieures sans la clé), texte principal dynamique « À [heure de début], une animation holographique s'affiche, puis la voix annonce : « Verrouillage du téléphone pendant [durée]. » La durée suit vos horaires. » (ex. 23:00 → 07:00 : « … pendant 8 heures. »), texte secondaire « Écran éteint : voix seule, sans lumière. Le test de verrou reste muet. », bouton « Tester l'animation ». |
| 6b.2 | Appuyer sur « Tester l'animation » | Son de démarrage puis voix de synthèse française posée (« Verrouillage du téléphone pendant X heures. »), `USAGE_ALARM`/`CONTENT_TYPE_SPEECH`, sans allumer l'écran ; journal `LOCK_ANNOUNCE\|start source=preview minutes=… clips=… phrase="…"` puis `LOCK_ANNOUNCE\|stop reason=done`. |
| 6b.3 | Fenêtre temporaire dont le **début** est dans ~2 min (ex. 3 min ou 8 h), écran **éteint**, attendre l'heure de début | À l'heure dite : `MODE_START\|source=auto`, puis `LOCK_ANNOUNCE\|start source=auto minutes=<durée> clips=<n> phrase="Verrouillage du téléphone pendant …"` et `LOCK_HOLO\|skip reason=screen_off` ; voix audible en `USAGE_ALARM`/`STREAM_ALARM` (y compris sous DND Priorité), écran **inchangé** (`mWakefulness=Dozing`) ; puis `LOCK_ANNOUNCE\|stop reason=done`. |
| 6b.4 | Changer l'heure de **Début** (autre heure) | Le libellé de la section affiche la nouvelle heure et la phrase recalculée, l'alarme `START` est replanifiée à cette heure ; au nouveau début, `MODE_START\|source=auto` et `LOCK_ANNOUNCE\|start source=auto` se déclenchent à la seconde près. |
| 6b.5 | Changer l'heure de **Fin** ou la durée maximale (ex. 23:00 → 07:00 puis 23:00 → 06:30) | La phrase suit : « … 8 heures. » puis « … 7 heures et 30 minutes. » (`clips=2`) ; sous une heure : « … 45 minutes. » ; plafond de durée maximale respecté. |
| 6b.6 | Couper l'interrupteur « Hologramme et annonce au verrouillage » puis refaire un démarrage planifié | Journal `lock_announce_enabled=false` ; aucun `LOCK_ANNOUNCE\|start` ni `LOCK_HOLO\|start` au verrouillage. Le remettre à ON réactive les deux (`lock_announce_enabled=true`). |
| 6b.7 | Verrou de test (2 minutes) avec annonce active | `MODE_START\|source=test` sans aucun `LOCK_ANNOUNCE` ni `LOCK_HOLO` : le test reste muet, sans hologramme. |
| 6b.8 | Fin du verrou pendant l'annonce (ou sortie d'urgence) | L'annonce s'arrête immédiatement (`LOCK_ANNOUNCE\|stop reason=session_end`), en plus de la lecture complète (son de démarrage + phrase : ~4,5 s à 6,8 s). |
| 6b.9 | Désactiver l'interrupteur général | L'annonce ne retentit pas (`lockAnnounceEnabled` peut rester coché, l'interrupteur de la section est grisé et l'état « Inactif » affiché). |
| 6b.10 | Vérifier le volume « Alarmes » et le mode Ne pas déranger Priorité pendant le verrou | L'annonce reste audible en Priorité (canal alarme) ; à 0 elle est muette : monter le volume. |

## 6 ter. Hologramme de verrouillage

| # | Action | Attendu |
|---|---|---|
| 6t.1 | Écran principal → « Tester l'animation » | Vidéo embarquée `res/raw/holo_lock.mp4` plein écran sur fond noir pur : croissant de lune holographique qui se matérialise (~5 s), centré **sans déformation** (bandes noires acceptées), muette, lancée en même temps que l'annonce vocale, puis retour à l'écran principal ; journal `LOCK_HOLO\|start source=preview minutes=… durationMs=5000 phrase="…"` puis `LOCK_HOLO\|stop reason=done` (~5 s), avec `LOCK_ANNOUNCE` en parallèle. |
| 6t.2 | Fenêtre réelle courte (ex. 3 min), **écran allumé** à l'heure de début, sans toucher | À l'heure dite : écran de verrouillage au premier plan, `LOCK_HOLO\|start source=auto minutes=… durationMs=5000` et `LOCK_ANNOUNCE\|start source=auto minutes=…` ; la vidéo se termine sur son image noire (`LOCK_HOLO\|stop reason=done` ~5 s) et laisse l'écran de verrouillage ; ensuite écran noir pur après le délai réglé (`SCREEN\|off method=blackout`). |
| 6t.3 | Écran **éteint** à l'heure de début | Aucune lumière : `LOCK_HOLO\|skip reason=screen_off`, voix seule, écran inchangé (`mWakefulness=Dozing`). |
| 6t.4 | **Pendant la lecture vidéo** (~1 s après le début), faire le geste d'urgence (Volume Bas maintenu 2 s + 5 × Volume Haut) | Le geste est reçu malgré la vidéo : `EMERGENCY_REQUEST\|method=gesture`, l'écran du compte à rebours s'affiche, `LOCK_HOLO\|stop reason=interrupted` immédiat (lecture arrêtée, lecteur libéré avant la fin des 5 s) ; « Annuler et rester verrouillé » → `EMERGENCY_CANCELLED`, retour au verrou, `zen_mode=1` ; laisser expirer → `EMERGENCY_EXIT`, `DND\|restored`. |
| 6t.5 | Après l'hologramme, refaire le geste d'urgence, puis « Annuler et rester verrouillé » | `SCREEN\|on method=interaction`, compte à rebours affiché (`EMERGENCY_REQUEST\|method=gesture`), annulation (`EMERGENCY_CANCELLED`), retour au verrou, `zen_mode=1`, épinglage `PINNED`. |
| 6t.6 | Fin de la fenêtre | `DND\|restored`, `MODE_END\|reason=scheduled_end`, `zen_mode=0`, aucune session en préférences. |
| 6t.7 | « Réduire les animations » (`animator_duration_scale=0`, **⚠ destructif**, remettre 1 ensuite) puis « Tester l'animation » | Repli sur l'ancienne scène Compose en **image fixe courte** (~1,8 s), sans mouvement ; journal `LOCK_HOLO\|start … durationMs=5400`, `LOCK_HOLO\|fallback reason=reduced_motion`, puis `stop reason=done` après 1,800 s. |
| 6t.8 | Échec de lecture (version de test avec `res/raw/holo_lock.mp4` invalide, puis restaurer la vraie vidéo) | Repli automatique sur l'ancienne **animation Compose** (lune fil de fer → lune lumineuse, textes, onde vocale) : journal `LOCK_HOLO\|fallback reason=playback_error what=… extra=…` (ou `prepare_error=…`, ou `prepare_timeout` après 3 s), puis `stop reason=done` ~5,4 s (ou 7 s) après le repli. |
| 6t.9 | Régler une durée en heures et minutes (ex. 23:00 → 06:30) puis « Tester l'animation » | La vidéo de 5 s est jouée telle quelle (le texte de durée est dans l'image) ; en cas de repli Compose : grand affichage « 7 H 30 », phrase « … 7 heures et 30 minutes. », `clips=2`, `durationMs=7000`. |

## 7. DND et restauration

| # | Action | Attendu |
|---|---|---|
| 7.1 | Avant le verrou : noter le mode DND | — |
| 7.2 | Pendant le verrou | `INTERRUPTION_FILTER_PRIORITY`, catégories alarmes + appels, appels = favoris. |
| 7.3 | Après la fin | Mode et catégories **identiques à l'état initial**. |
| 7.4 | Tuer l'app (`adb shell am force-stop`) pendant le verrou puis la relancer | DND restauré/sain, session reprise ou terminée proprement. |
| 7.5 | Refuser l'accès DND puis activer le verrou | Verrou fonctionne, badge **dégradé**, journal `DND access_denied`. |

## 8. Garde-fous

| # | Action | Attendu |
|---|---|---|
| 8.1 | Durée max = 1 h, début maintenant, fin dans 5 h (test) | Fin forcée à +1 h, journal `MODE_END_MAX_DURATION`. |
| 8.2 | Modifier l'heure système pendant le verrou pour dépasser la fin | Fin immédiate au prochain tick, pas de verrou « infini ». |
| 8.3 | Vérifier l'affichage du plafond sur l'écran principal | « Fin automatique … (plafond N h) ». |
| 8.4 | Tenter de désactiver l'interrupteur général pendant le verrou | Impossible sans sortir d'urgence (l'UI de verrou est seule au premier plan). |
| 8.5 | Désinstaller pendant le verrou (**⚠ destructif**) | Possible en N2 : limite connue, à consigner. |

## 9. Résilience et redémarrage

| # | Action | Attendu |
|---|---|---|
| 9.1 | `adb shell am force-stop com.nuitverrouillee.app` pendant le verrou | Aucun crash ; au retour dans la fenêtre, verrou réaffiché (watchdog/relance). Le DND n'est **pas** restauré au milieu de la session. L'épinglage peut rester indisponible jusqu'à la session suivante (limite ColorOS). |
| 9.2 | Attendre 15 min après le kill | Alarme watchdog relance le service, journal `RECOVERY`. |
| 9.3 | `adb shell am kill com.nuitverrouillee.app` | `START_STICKY` relance le service. |
| 9.4 | Réinstaller l'APK (`-r`) pendant le verrou | `MY_PACKAGE_REPLACED` → état repris sans double DND. |
| 9.5 | Changer la langue du système | Aucun crash (`LOCALE_CHANGED`), interface FR intacte. |
| 9.6 | Révoquer l'accessibilité pendant le verrou, revenir | Verrou toujours actif via épinglage/overlay ; geste hors verrou indisponible. |
| 9.7 | Redémarrer le téléphone en pleine session (`adb reboot` ou Power long), puis saisir le PIN | Après le premier déverrouillage, le verrou **revient seul** (overlay de relance), DND conservé, fin exacte à l'échéance. L'accessibilité est coupée par ColorOS au démarrage (mode dégradé) : à réactiver ensuite. Prévoir une session ≥ 8 min pour laisser le temps au démarrage. |

## 10. Cas dégradés (à provoquer volontairement)

| # | Action | Attendu |
|---|---|---|
| 10.1 | Refuser overlay + notifications + accessibilité, puis verrouiller | Verrou « dégradé » annoncé, pas de crash, sortie d'urgence par code uniquement. |
| 10.2 | Refuser les alarmes exactes | Repli inexact, verrou démarre avec un léger décalage, journalisé. |
| 10.3 | Épinglage refusé (une autre app est épinglée) | L'app continue sans crash, badge dégradé, journal `LOCK_TASK launch_failed`. |
| 10.4 | Notifications coupées | Le service tourne, l'écran de verrou s'affiche quand même si overlay accordé. |
| 10.5 | Aucun code de secours défini, accessibilité désactivée | Avertissement rouge dans l'écran Urgence ; sortie possible par geste seulement si verrou au premier plan. |
| 10.6 | Mode avion complet pendant tout un cycle | Aucune erreur, aucune requête réseau (l'app n'a pas la permission). |
| 10.7 | Capturer le journal et vérifier son contenu | Aucun numéro de téléphone, aucun code, aucune donnée sensible au-delà des numéros VIP choisis. |

## 11. Désinstallation et secours

| # | Action | Attendu |
|---|---|---|
| 11.1 | Sortie d'urgence → désactiver l'interrupteur → désinstaller | Désinstallation normale, DND restauré. |
| 11.2 | `adb uninstall com.nuitverrouillee.app` après `am force-stop` | `Success`. |
| 11.3 | Vérifier Ne pas déranger après une désinstallation « sauvage » | À restaurer manuellement si nécessaire (documenté). |
| 11.4 | Redémarrage forcé (Power 10 s) pendant le verrou | Redémarrage normal ; pas de verrou avant le premier déverrouillage FBE, puis retour automatique du verrou si les conditions sont réunies. |
| 11.5 | Mode sans échec | L'app ne démarre pas, accès système normal (secours). |

## 12. Synthèse

À remplir à chaque campagne de test :

| Domaine | Résultat | Observations |
|---|---|---|
| Onboarding | ☐ OK ☐ KO | |
| Planification | ☐ OK ☐ KO | |
| Écran de verrou | ☐ OK ☐ KO | |
| Sortie d'urgence | ☐ OK ☐ KO | |
| 112 / VIP | ☐ OK ☐ KO | |
| Réveil | ☐ OK ☐ KO | |
| DND / restauration | ☐ OK ☐ KO | |
| Garde-fous | ☐ OK ☐ KO | |
| Résilience / redémarrage | ☐ OK ☐ KO | |
| Cas dégradés | ☐ OK ☐ KO | |
| Écran nocturne | ☐ OK ☐ KO | |
| Splash / apparence | ☐ OK ☐ KO | |
| Annonce vocale et hologramme | ☐ OK ☐ KO | |
| Désinstallation | ☐ OK ☐ KO | |

**À refaire après toute mise à jour ColorOS** : sections 1, 2.9, 3, 6, 7 et 9.
