# Nuit Verrouillée

Application Android native (Kotlin, Jetpack Compose, Material 3) qui **verrouille le téléphone
pendant une plage horaire nocturne** tout en laissant le **réveil intégré**, le **112** et les
**contacts VIP** accessibles, avec une **sortie d'urgence** volontairement contraignante.

- **Appareil testé : Oppo Find X9 Pro / ColorOS 17 / Android 17** — c'est le seul appareil sur
  lequel l'application a été validée. Le comportement sur un autre appareil ou une autre version
  d'Android/ColorOS n'est pas garanti.
- Android 10 minimum (`minSdk 29`) ; cible Android 17 (API 37).
- **Aucune permission `INTERNET`** : l'application ne comporte aucun SDK réseau, aucune publicité
  et aucun service de suivi.
- Interface sombre AMOLED en français, teinte de couleur libre, écran noir pur pendant la nuit,
  hologramme et annonce vocale au début du verrouillage.

> **À lire avant d'installer**
>
> Sans être « Device Owner » (ce qui exige une réinitialisation d'usine), Android ne permet pas de
> créer un kiosque hermétique. Cette application est un verrou **N2 « renforcé »** : épinglage
> d'écran + service d'accessibilité + affichage par-dessus + Ne pas déranger. C'est **très
> dissuasif, mais pas inviolable** : un utilisateur qui connaît Android peut forcer l'arrêt,
> redémarrer, passer en mode sans échec ou désinstaller l'application. Ce n'est pas un contrôle
> parental.
>
> Sur ColorOS 17, **le service d'accessibilité est coupé automatiquement à chaque redémarrage**.
> Il doit être réactivé manuellement après chaque reboot, sinon le mode passe en **N2 dégradé**
> (voir [§2.4](#24-accessibilité-et-redémarrages-coloros)).

---

## 1. Fonctionnalités

| Fonction | Détail |
|---|---|
| Verrou nocturne | Début et fin configurables (23:00 → 06:30 par défaut), jours actifs, fuseau local. |
| Écran de verrouillage | Noir OLED, horloge, heure de fin, réveil prévu et niveau de verrouillage affiché. |
| Écran nocturne | Après un délai sans interaction (15 s à 5 min, 30 s par défaut), le contenu est masqué et l'écran passe en noir pur. Le premier toucher ou une touche Volume réaffiche le verrou. |
| Silence | Active le mode **Ne pas déranger / Priorité** (alarmes et appels des favoris uniquement), puis restaure les réglages précédents à la fin. |
| Réveil intégré | Alarme propre à l'application (`setAlarmClock`), boutons **Arrêter** et **Reporter**. |
| Hologramme et annonce vocale | Au début planifié du verrou : son de démarrage et voix française annonçant la durée (« Verrouillage du téléphone pendant 8 heures. »). Écran allumé : vidéo holographique du croissant de lune (5 s, muette) en même temps que l'annonce. Écran éteint : voix seule, aucune lumière. |
| Sortie d'urgence | Geste Volume (Volume Bas maintenu 2 s + 5 appuis sur Volume Haut) **ou** code long de 10 à 16 chiffres, puis compte à rebours annulable de 20 à 300 s. |
| Appels | Bouton **112** et contacts VIP accessibles depuis le panneau d'urgence du verrou. |
| Garde-fous | Durée maximale de 1 à 12 h, fin forcée, journal local consultable et copiable. |
| Apparence | Ligne de teinte 0–359° (216° par défaut), accents et cadres colorés, splash animé au lancement par l'icône. |

---

## 2. Installation

L'application n'est pas distribuée sur le Play Store. Elle s'installe à partir de l'APK publié
dans les **Releases** du dépôt ou d'un APK compilé depuis les sources.

### 2.1 Depuis la page Releases (téléphone)

1. Téléchargez `app-release.apk` depuis la dernière Release.
2. Vérifiez si possible le **SHA-256** de l'APK, publié dans les notes de version :
   - Windows : `Get-FileHash .\app-release.apk -Algorithm SHA256`
   - Linux/macOS : `sha256sum app-release.apk`
3. Ouvrez le fichier téléchargé. Android demande d'**autoriser les sources inconnues** pour le
   navigateur ou le gestionnaire de fichiers utilisé : acceptez uniquement pour cette source.
4. Play Protect peut afficher un avertissement car l'application est installée hors Play Store.
   Ne poursuivez que si vous avez téléchargé l'APK depuis la source officielle et que son
   empreinte correspond.

> N'installez jamais un APK trouvé sur un site tiers ou dont le SHA-256 ne correspond pas à celui
> publié dans la Release.

### 2.2 Via ADB (débogage USB)

Activez les options de développeur et le débogage USB, puis :

```powershell
adb install -r app-release.apk
```

Sur l'appareil testé (ColorOS 17), l'installation en flux peut échouer avec `Failure [-99]`.
Dans ce cas :

```powershell
adb push app-release.apk /data/local/tmp/nuit.apk
adb shell pm install -r -t /data/local/tmp/nuit.apk
```

### 2.3 Premier lancement et autorisations

Au premier lancement, l'état est **Inactif** : l'interrupteur général est volontairement désactivé.

1. Ouvrez **« Réglages ColorOS et permissions »** (ou la carte **« Installation à terminer »**).
2. Suivez l'assistant d'installation dans l'ordre : notifications, alarmes et rappels, affichage
   par-dessus les autres applications, accès Ne pas déranger, notifications plein écran,
   accessibilité, contacts/téléphone, puis les réglages ColorOS manuels ci-dessous.
3. Réglez vos horaires, jours actifs, réveil, code de secours et contacts VIP.
4. Utilisez **« Tester le verrou (2 minutes) »** avant une nuit importante et après chaque mise à
   jour. Ce verrou de test est volontairement **muet et sans hologramme**.
5. Activez l'interrupteur général : l'état passe à **Activé**, puis à **Verrouillé** à l'heure
   prévue.

Réglages ColorOS à effectuer manuellement (les chemins peuvent varier selon la version) :

| Réglage | Où (indicatif) | Pourquoi |
|---|---|---|
| **Lancement automatique** | Paramètres > Applications > Lancement automatique > Nuit Verrouillée | Permet au mode de reprendre après un redémarrage. |
| **Activité en arrière-plan** | Applications > Nuit Verrouillée > Batterie > Autoriser l'activité en arrière-plan | Permet de réafficher le verrou depuis l'arrière-plan. |
| **Ne pas optimiser** | Batterie > Optimisation de la batterie > Ne pas optimiser Nuit Verrouillée | Évite que ColorOS tue le service pendant la nuit. |
| **Verrouiller dans les récents** | Récents > appui long sur la carte > cadenas | Évite qu'un balayage des récents arrête l'application. |
| **Afficher par-dessus** | Applications > Accès spéciaux > Afficher par-dessus > autoriser | Nécessaire pour relancer l'écran de verrouillage. |
| **Écran de verrouillage** | Dialogue ColorOS « Lock screen cover » → **Allow** | Sans cette autorisation, le keyguard système recouvre le verrou dès que l'écran s'éteint. Le dialogue apparaît au premier verrouillage. |
| **Épinglage système** | Feuille « App is pinned » → **Got it** | Android demande confirmation pour épingler l'application. Sans validation, le verrou continue sans épinglage. |
| **Accessibilité** | Accessibilité > Applications installées > Nuit Verrouillée | Chien de garde, geste d'urgence et mise en veille en fin de session. **À réactiver après chaque redémarrage.** |
| **Ne pas déranger** | Son et vibration > Ne pas déranger > Accès | Permet d'activer et de restaurer le mode Priorité. |
| **Appels des favoris** | Ne pas déranger > Appels : favoris (ou contacts autorisés) | Permet aux contacts VIP de sonner pendant le verrou. |
| **Alarmes et rappels** | Applications > Accès spéciaux > Alarmes et rappels | Utile au contrôle et au watchdog ; le début et la fin utilisent `setAlarmClock`, exact même sans cette autorisation. |
| **Notifications plein écran** | Applications > Accès spéciaux > Notifications plein écran | Secours pour le réveil et la relance du verrou. |

Les réglages **lancement automatique**, **activité en arrière-plan** et **verrouillage dans les
récents** ne sont pas détectables par l'application : l'assistant vous demande de confirmer
manuellement que vous les avez activés. L'écran principal rappelle aussi « Lancement automatique »
et « Activité en arrière-plan » avec un bouton vers la fiche de l'application.

Pour que les contacts VIP sonnent pendant le mode Priorité, marquez-les comme **favoris** dans
l'application de contacts (l'écran Urgence propose de le faire) et activez « Appels des favoris »
dans Ne pas déranger. Android n'autorise aucune application à modifier cette liste blanche à
votre place.

### 2.4 Accessibilité et redémarrages (ColorOS)

> **Avertissement ColorOS 17 — appareil testé : Oppo Find X9 Pro / ColorOS 17 / Android 17.**
>
> ColorOS **désactive le service d'accessibilité à chaque redémarrage**, même sans verrou en cours
> et même après une simple mise à jour de l'application. Aucune API Android ne permet à
> l'application de se réactiver elle-même.

Conséquences après un redémarrage :

- Le badge de l'écran principal passe en **N2 dégradé** et une notification le signale.
- Le verrou, le Ne pas déranger et l'overlay continuent de fonctionner ; le **code de secours**
  reste disponible.
- Le **geste volume** n'est plus capté hors de l'écran de verrouillage, et la mise en veille réelle
  en fin de session n'est plus disponible.
- Après le premier déverrouillage du téléphone (chiffrement FBE), le verrou peut revenir
  automatiquement si la fenêtre est active.

**À faire après chaque redémarrage :** ouvrir l'application, aller dans Accessibilité et
réactiver **Nuit Verrouillée**, puis vérifier que l'écran principal affiche **N2 renforcé**.
Refaites ce contrôle après chaque mise à jour ColorOS ou de l'application.

---

## 3. Utilisation

### 3.1 Horaires, jours et suspension

- **Début / Fin** : une fin inférieure ou égale au début signifie que la nuit traverse minuit.
- **Jours actifs** : le jour coché est celui de la **soirée de début** (lundi coché = lundi soir
  jusqu'au mardi matin).
- **Durée maximale** : 1 à 12 h. La fin réelle est `min(heure de fin, début + durée maximale)`.
  Ce plafond est infranchissable.
- **Suspendu** : après une sortie d'urgence ou une coupure de durée maximale pendant une fenêtre
  active, l'application ne se réarme pas avant la fin de cette fenêtre. Le bouton
  **« Réactiver pour cette nuit »** permet de reprendre immédiatement. Hors fenêtre active, aucune
  suspension n'est posée.

### 3.2 Réveil

- Alarme intégrée à l'application, active par défaut à 06:30 (heure et activation configurables).
- Utilise `setAlarmClock()` : elle reste exacte en veille profonde (Doze) et visible du système.
- Elle ne sonne que si l'interrupteur général est actif.
- Elle **continue de sonner après la fin du verrou** si l'heure de fin tombe pendant la sonnerie,
  jusqu'à **Arrêter** ou une sortie d'urgence.
- **Reporter** reprogramme une alarme à +N minutes (1 à 30, 5 par défaut).
- L'alarme de l'application Horloge système n'est pas désactivée, mais elle peut être recouverte
  par le verrou ou le mode Ne pas déranger. Le seul réveil garanti est celui de l'application.

### 3.3 Écran de verrouillage et écran nocturne

- Le verrouillage affiche un écran sombre avec l'heure, l'heure de fin, le réveil prévu et le
  niveau de verrouillage. Les captures d'écran sont bloquées.
- Après le délai sans interaction choisi (15 s, 30 s, 1 min, 2 min ou 5 min ; 30 s par défaut),
  l'écran passe en **noir pur** : le contenu est masqué et la luminosité est minimale.
- Le **premier toucher** ou une **touche Volume** réaffiche le verrou sans clic.
- Le bouton **Power** endort réellement l'appareil ; l'appui suivant le rallume et réaffiche le
  verrou sans perdre la session.
- En fin de session, si l'écran est en noir pur, l'application demande la mise en veille réelle
  via l'accessibilité puis ferme le verrou.
- Le réglage **« Éteindre l'écran pendant le verrou »** peut être désactivé ; l'écran suit alors
  le délai de veille système.

Sur un verrouillage sécurisé, ColorOS applique aussi son propre délai de veille (environ 15 s) et
peut endormir l'écran indépendamment du minuteur de l'application. Ce n'est pas un
dysfonctionnement : rallumer l'écran réaffiche le verrou.

### 3.4 Sortie d'urgence

Les deux méthodes restent **toujours actives** ; le réglage ne change que celle qui est mise en
avant.

1. **Geste volume** :
   - maintenir **Volume Bas** enfoncé pendant **au moins 2 secondes** ;
   - **sans le relâcher**, appuyer **5 fois sur Volume Haut** en moins de 5 secondes.
   - Si les 5 appuis arrivent avant les 2 s, le déclenchement a lieu à l'échéance des 2 s tant que
     Volume Bas reste enfoncé. Relâcher Volume Bas avant ou pendant les appuis annule le geste.
   - Le geste fonctionne aussi hors de l'écran de verrouillage si le service d'accessibilité est
     actif.
2. **Code long** : 10 à 16 chiffres, défini dans l'écran Urgence. Depuis l'écran de verrouillage,
   ouvrez **« Sortie d'urgence »** puis **« Saisir le code de secours »**. Le code est stocké
   haché (PBKDF2-HMAC-SHA256 avec sel aléatoire), jamais en clair.

Après validation, un **compte à rebours plein écran** de 20 à 300 s (60 s par défaut) s'affiche
avec le bouton **« Annuler et rester verrouillé »**. À zéro : le verrou est levé, le mode Ne pas
déranger est restauré et l'application revient à l'écran principal.

> **Appareil réellement endormi** : sur ColorOS 17, lorsque l'écran est éteint par le bouton Power
> ou par la veille système (AOD), les touches Volume sont envoyées au service média et ne
> parviennent plus au filtre d'accessibilité. Le geste volume ne déclenche alors rien. **Rallumez
> d'abord l'écran avec Power**, puis faites le geste ; le code de secours reste disponible dans
> tous les cas.

> **Après une sortie pendant une fenêtre active** : l'état passe à **Suspendu** jusqu'à la fin de
> cette fenêtre. Utilisez **« Réactiver pour cette nuit »** (ou coupez puis rallumez l'interrupteur
> général) pour reprendre immédiatement. Voir [§3.1](#31-horaires-jours-et-suspension).

### 3.5 112 et contacts VIP

- Le panneau d'urgence de l'écran de verrouillage propose **« Appeler le 112 »** et les contacts
  VIP.
- Pendant un appel, l'épinglage est temporairement levé pour laisser le composeur s'afficher, puis
  rétabli au retour sur le verrou.
- Les appels entrants ne sonnent que pour les **favoris** du carnet, via le mode Priorité. Le
  réglage « Appels des favoris » doit être activé manuellement dans Ne pas déranger.
- Le fonctionnement du 112 sous épinglage dépend du composeur de votre appareil : testez-le ou, en
  cas de doute, utilisez d'abord la sortie d'urgence.

### 3.6 Hologramme et annonce vocale

- Au **début effectif du verrouillage planifié** (heure de Début), l'application joue un court son
  de démarrage puis annonce la durée réelle restante : « Verrouillage du téléphone pendant
  8 heures. », « … 7 heures et 30 minutes. », « … 45 minutes. ». La durée suit automatiquement
  l'heure de début, l'heure de fin et la durée maximale.
- La voix et le son utilisent le canal **Alarmes** (`USAGE_ALARM`), audible en mode Priorité
  pendant le verrou. L'annonce ne rallume jamais l'écran.
- Si l'écran est **déjà allumé**, la vidéo embarquée `holo_lock.mp4` (croissant de lune
  holographique, 5 s, sans son) est lue en plein écran portrait sur fond noir, centrée sans
  déformation, en même temps que l'annonce. Elle laisse ensuite place à l'écran de verrouillage.
- Si l'écran est **éteint**, aucune lumière n'est produite : la voix seule est prononcée.
- L'hologramme n'est pas rejoué lors d'un rallumage d'écran, d'une relance du service ou d'un
  redémarrage de l'application en cours de session.
- Le bouton **« Tester l'animation »** de l'écran principal lance un aperçu immédiat. Le verrou de
  test de 2 minutes, lui, reste muet et sans hologramme.
- **Réduire les animations** actif dans Android : une image fixe de l'ancienne scène Compose est
  affichée 1,8 s. En cas d'échec de lecture vidéo, l'ancienne animation Compose prend
  automatiquement le relais.
- Le geste d'urgence reste utilisable pendant la vidéo : il l'interrompt immédiatement.

### 3.7 Apparence et journal

- La section **Apparence** propose une ligne de teinte continue (0–359°) : toucher ou glisser
  pour changer la couleur des accents et des cadres, immédiatement et durablement.
- Le **Journal local** enregistre les activations, fins, sorties d'urgence, réveils, annonces,
  hologrammes et changements d'écran. Il reste dans le stockage privé de l'application, avec une
  rotation à environ 256 Ko, et peut être copié dans le presse-papiers. Aucun envoi réseau.
- La **trace** (50 dernières entrées) consigne chaque opération de planification (succès ou échec,
  action, exception) et l'alerte d'accessibilité ; elle est affichée dans le Journal local.

---

## 4. Confidentialité

- **Aucune permission `INTERNET`** : l'application ne peut techniquement pas envoyer de données.
- Aucun SDK publicitaire, aucun outil d'analyse, aucun service de suivi.
- Les réglages et le journal sont stockés localement dans l'espace privé de l'application.
- Les contacts ne sont lus que lors d'une sélection explicite ; le marquage comme favori n'a lieu
  que sur action explicite.
- Le code de secours est stocké uniquement sous forme de hash PBKDF2 avec sel aléatoire.
- La voix et les sons sont embarqués dans l'APK : aucun moteur de synthèse vocale en ligne ni
  service externe n'est utilisé à l'exécution.

---

## 5. Mise à jour

1. Téléchargez le nouvel `app-release.apk` depuis la Release officielle et vérifiez son SHA-256.
2. Installez-le **par-dessus la version existante** (ouvrir l'APK ou `adb install -r
   app-release.apk`). Ne désinstallez pas l'ancienne version : vous perdriez vos réglages, votre
   code de secours et votre journal.
3. Les APK officiels sont signés avec la même clé de signature : Android accepte la mise à jour
   sans désinstallation. Une erreur de signature signifie que l'APK ne provient pas de la même
   source ; ne désinstallez pas à l'aveugle.
4. Après la mise à jour, vérifiez l'assistant et l'accessibilité : ColorOS peut couper le service
   d'accessibilité ou réinitialiser certains réglages. Refaites **« Tester le verrou (2 minutes) »**
   avant la nuit suivante.

---

## 6. Désinstallation et procédures de secours

### 6.1 Désinstallation normale

1. Attendez la fin du verrou, utilisez la sortie d'urgence ou désactivez l'interrupteur général
   hors verrou.
2. Désinstallez l'application depuis **Paramètres > Applications > Nuit Verrouillée >
   Désinstaller**, ou avec ADB :

```powershell
adb shell am force-stop com.nuitverrouillee.app
adb uninstall com.nuitverrouillee.app
```

Le service d'accessibilité est retiré automatiquement par Android. Si le mode Ne pas déranger est
resté actif après une désinstallation forcée, rétablissez-le manuellement dans **Paramètres > Son
et vibration > Ne pas déranger**.

> N'utilisez pas `pm clear` en pleine nuit : cela efface la sauvegarde du mode Ne pas déranger et
> l'état de session, et le mode Priorité pourrait rester actif sans restauration automatique.

### 6.2 Si l'écran de verrouillage ne répond plus

1. **Redémarrage forcé** : maintenir Power environ 10 s. Après le redémarrage, le verrou ne
   reprend qu'après le premier déverrouillage (chiffrement FBE) ; le keyguard système protège
   entre-temps.
2. **Mode sans échec** : Power → maintenir « Éteindre » → « Redémarrer en mode sans échec ». Les
   applications tierces ne démarrent pas ; vous pouvez désactiver le service ou désinstaller
   l'application.
3. **ADB** : `adb shell am force-stop com.nuitverrouillee.app`, puis désinstallation.
4. **Filet de sécurité** : la durée maximale (12 h au plus) coupe automatiquement le verrou.

---

## 7. Limites connues et ce qui n'est pas garanti

| Limite | Conséquence pratique |
|---|---|
| **Pas de Device Owner** | Le kiosque n'est pas hermétique : l'épinglage peut être quitté par le geste système, le volet et le menu Power restent accessibles au niveau système. |
| **Désinstallation possible** | Aucun blocage de désinstallation sans Device Owner. |
| **Bouton Power** | Non interceptable : il éteint toujours l'écran. |
| **Overlay masquable** | Depuis Android 12, une autre application peut masquer les superpositions. |
| **Lancement depuis l'arrière-plan** | Restreint par Android ; l'application utilise un overlay transparent de 1 px et, en secours, une notification plein écran. |
| **Processus tué par ColorOS** | Un arrêt brutal peut laisser une fenêtre non verrouillée jusqu'au watchdog (15 min maximum). |
| **Redémarrage** | `BOOT_COMPLETED` n'arrive qu'après le premier déverrouillage FBE ; ColorOS coupe l'accessibilité à chaque démarrage. |
| **Mise à jour système** | Les réglages ColorOS (démarrage automatique, arrière-plan, batterie) peuvent être réinitialisés : revérifiez l'assistant. |
| **Réveil de l'Horloge système** | Non garanti pendant le verrou ; le réveil intégré est le seul fiable. |
| **Appels entrants VIP** | Dépend des favoris et du réglage manuel « Appels des favoris » dans Ne pas déranger. |
| **112 sous épinglage** | À valider sur votre appareil ; en cas d'échec, sortez d'abord par l'urgence. |
| **Écran réellement endormi** | Les touches Volume sont routées vers le service média : rallumez avec Power avant le geste, ou utilisez le code. |
| **Veille du keyguard** | ColorOS peut endormir l'écran après environ 15 s sur un verrouillage sécurisé ; le rallumage réaffiche le verrou. |
| **Feuille « App is pinned »** | Affichée à chaque nouvelle session sans Device Owner : touchez **Got it**. Sans validation, le verrou fonctionne sans épinglage. |
| **Alarmes exactes** | ColorOS peut dégrader `setExactAndAllowWhileIdle` en fenêtre d'1 h ; le début et la fin utilisent `setAlarmClock`, d'où une icône de réveil dans la barre d'état. |
| **Splash et notifications** | Le splash n'est affiché que lors d'un lancement par l'icône, jamais lors d'un lancement par le verrou, l'alarme ou une notification. |

L'écran principal affiche **N2 renforcé** lorsque overlay, accessibilité et Ne pas déranger sont
opérationnels, et **N2 dégradé** lorsqu'une couche manque. L'application ne refuse jamais de
verrouiller : elle signale le niveau réellement atteint.

---

## 8. Développement

Prérequis pour compiler depuis les sources :

- JDK **21 ou 17** (recommandé : 21). **N'utilisez pas JDK 25** : le compilateur Kotlin du projet
  le refuse.
- Android SDK Platform 37 et Build-Tools 35 ou plus.
- Le wrapper Gradle est fourni : aucune installation séparée de Gradle n'est nécessaire.

```powershell
# À la racine du projet — adapter JAVA_HOME à votre JDK 21 ou 17
$env:JAVA_HOME = "<chemin-vers-jdk-21-ou-17>"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"

.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug
```

L'APK de débogage est produit dans `app\build\outputs\apk\debug\app-debug.apk`.

Pour une compilation **release**, la signature lit `keystore.properties` à la racine (fichier non
versionné) ou les variables d'environnement `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`,
`RELEASE_KEY_ALIAS` et `RELEASE_KEY_PASSWORD`. Ne versionnez jamais votre clé ni vos mots de passe.

Le projet doit être placé dans un chemin ASCII (sans accent ni caractère spécial). Si ce n'est pas
le cas, ajoutez `android.overridePathCheck=true` dans `gradle.properties`.

Documentation technique :

- [`ARCHITECTURE.md`](ARCHITECTURE.md) : architecture, contraintes Android/ColorOS et décisions.
- [`TESTING.md`](TESTING.md) : checklist de tests manuels à rejouer après chaque mise à jour.
- [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) : provenance et statut des ressources
  tierces.

---

## 9. Licence et ressources tierces

Le **code source** de l'application est distribué sous licence **MIT** : voir [`LICENSE`](LICENSE).

La licence MIT ne couvre pas les ressources multimédia produites avec des services ou outils
tiers, détaillées dans [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) :

- **141 clips vocaux** `lock_announce_*.mp3` : clips vocaux synthétiques générés avec **edge-tts
  7.4.2**, voix française `fr-FR-HenriNeural` (débit `-4 %`, hauteur `-5 Hz`), **sans licence de
  redistribution explicite de Microsoft** ; ces clips **pourront être remplacés dans une version
  ultérieure**.
- **Sprites de lune** `holo_moon_*.webp` : générés avec **Google Gemini**, soumis aux conditions
  Google applicables.
- **Vidéo** `holo_lock.mp4` : rendue avec **HyperFrames 0.8.82** (Apache-2.0) et **GSAP 3.14.2**
  (Standard « No Charge »), texte rastérisé via la police système ; le régime de redistribution
  de ces ressources et de la police utilisée reste à vérifier.
