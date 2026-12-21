# Ressources tierces et provenance

La licence **MIT** de ce dépôt (voir [`LICENSE`](LICENSE)) couvre le **code source** de
l'application Nuit Verrouillée.

Les ressources multimédias ci-dessous ont été produites avec des services ou des outils tiers.
Leur provenance et leurs conditions sont documentées ici pour transparence. **Elles ne sont pas
couvertes par la seule licence MIT du code** : leur droit de redistribution doit être vérifié ou
elles doivent être remplacées avant une redistribution publique large.

## Ressources multimédias tierces

| Ressource | Emplacement / volume | Production | Licence / redistribution |
|---|---|---|---|
| **141 clips vocaux** `lock_announce_*.mp3` | `app/src/main/res/raw/` — 2 441 232 octets au total : `lock_announce_h_1..12`, `lock_announce_he_1..11`, `lock_announce_m_1..59`, `lock_announce_only_1..59` (le clip orphelin `he_12`, jamais atteignable, a été retiré) | **Clips vocaux synthétiques générés avec edge-tts 7.4.2** (Python, paquet sous `LGPL-3.0-only AND MIT`), voix française **`fr-FR-HenriNeural`**, débit `-4 %`, hauteur `-5 Hz`. `edge-tts` s'appuie sur le service de synthèse vocale en ligne de Microsoft Edge. | **Sans licence de redistribution explicite de Microsoft** : la licence du paquet `edge-tts` ne couvre pas les fichiers audio produits par le service Microsoft. Le droit de redistribuer ces clips n'est donc pas établi. Ils **pourront être remplacés dans une version ultérieure**. |
| **Sprites de lune** `holo_moon_wire.webp` et `holo_moon_glow.webp` | `app/src/main/res/drawable-nodpi/` — 87 204 et 42 974 octets, 720 × 720, WebP à fond transparent | **Générés avec Google Gemini** : sprites extraits de **8 images générées avec Google Gemini** (`Gemini_Generated_Image*.jpeg`, non embarquées) par un script Python local utilisant **NumPy** et **FFmpeg** (via `imageio-ffmpeg`) : croissance de région, détourage alpha sur la luminance, recadrage et redimensionnement Lanczos. | **Conditions Google applicables** : les Google Terms of Service prévoient que Google ne revendique pas la propriété du contenu original généré avec ses services ; la redistribution des sprites dérivés reste soumise aux conditions Google et au droit applicable. La portée exacte (service Gemini utilisé, droit d'auteur sur une sortie IA) n'est pas garantie et reste à confirmer ; des sprites entièrement originaux sont recommandés en cas de doute. |
| **Vidéo holographique** `holo_lock.mp4` | `app/src/main/res/raw/` — 8 036 932 octets, 1080 × 1920, 30 i/s, 5 s, H.264 High, sans audio | Rendue avec **HyperFrames 0.8.82** et **GSAP 3.14.2** à partir d'une composition HTML/JS locale (`index.html`) et du logo de l'application (`ic_launcher_foreground.xml`). La composition dessine un nuage de points formant le croissant et le texte « NUIT VERROUILLÉE ». | **HyperFrames 0.8.82 : Apache-2.0** (outil non embarqué dans l'APK). **GSAP 3.14.2 : Standard « No Charge » License** (usage gratuit, y compris commercial, sous conditions ; outil non embarqué dans l'APK). La vidéo est un rendu produit par ces outils ; leur licence ne précise pas explicitement le régime des fichiers de sortie. Le texte est rastérisé avec la police système `Segoe UI` (repli `Arial`) : les droits sur la police utilisée pour le rendu restent à vérifier. |

## Ressources d'origine projet

- **Son de démarrage** `lock_holo_boot.mp3` (`app/src/main/res/raw/`, 9 447 octets) : synthèse
  procédurale réalisée par calcul pour le projet, sans échantillon tiers.
- **Logo de l'application** (`ic_launcher_foreground.xml` et déclinaisons) : élément graphique du
  projet, utilisé aussi comme source de la vidéo holographique.
- **Code source et textes** de l'application : couverts par la licence MIT du dépôt.

## Bibliothèques et outils

Les dépendances open source utilisées pour compiler l'application (Kotlin, AndroidX, Jetpack
Compose, Material 3, etc.) restent soumises à leurs licences respectives. Les outils de
production cités ci-dessus (edge-tts 7.4.2 sous `LGPL-3.0-only AND MIT`, Google Gemini, NumPy,
FFmpeg, HyperFrames 0.8.82 sous Apache-2.0, GSAP 3.14.2 sous Standard « No Charge ») ne sont pas
redistribués dans ce dépôt ; seuls leurs fichiers de sortie le sont.

## État avant publication publique

1. **Voix edge-tts** : les 141 clips synthétiques générés avec edge-tts (voix `fr-FR-HenriNeural`)
   sont fournis sans licence de redistribution explicite de Microsoft ; ils pourront être remplacés
   dans une version ultérieure.
2. **Lune** : les sprites sont issus d'images générées avec Google Gemini ; les conditions Google
   applicables s'appliquent et le droit d'auteur sur une sortie IA n'est pas garanti. Les remplacer
   par une création originale ou vérifier leur conformité avant publication.
3. **Vidéo** : HyperFrames 0.8.82 (Apache-2.0) et GSAP 3.14.2 (Standard « No Charge ») autorisent
   leur utilisation pour produire le rendu ; le régime explicite des fichiers de sortie et les
   droits sur la police système rastérisée (`Segoe UI` / `Arial`) restent à confirmer.

Ces ressources ne doivent pas être présentées comme couvertes par la licence MIT du code.
