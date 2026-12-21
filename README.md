# Pluthor · CHK Alien Live

Application Android de Sync 30 Numérique. Anime un avatar à partir de la caméra avant et, si tu l’actives, du microphone. L’application traite le visage et la voix sur le téléphone. Elle contacte GitHub pour les mises à jour.

[Version stable Android](https://github.com/Chasmet/Avatar-alien-pluthori-n-/releases/latest) · [Code source](https://github.com/Chasmet/Avatar-alien-pluthori-n-) · [Mises à jour](MAJAUTO.md)

## Importer et animer un GLB

1. Ouvre **Avatars → + GLB** et sélectionne un ou plusieurs fichiers. Les cartes des modèles apparaissent en tête de la galerie. Un lot conserve le personnage actif. Touche une carte pour passer sur scène. Sa miniature est créée à la première ouverture sur les appareils compatibles.
2. Ouvre **Calibrer → Repères du GLB**. Le modèle est affiché de face. Le suivi caméra s’arrête pendant le placement. Pour les géométries connues, les repères ont été vérifiés à la main. Sur les autres modèles, la version Honor recherche les yeux et la bouche dans une image du modèle 3D rendue localement, sur plusieurs échelles.
3. Vérifie que **G** et **D** sont au centre des yeux à gauche et à droite de l’écran, **B** sur la ligne de fermeture des lèvres. Si besoin, zoome avec deux doigts, puis déplace les repères. Les trois points sont propres au fichier importé, même après renommage. **Redétecter** permet de refaire le placement.
4. Appuie sur **Tester yeux et bouche** pour voir les clignements et l’ouverture, puis enregistre. Dans **Mes lèvres**, règle aussi le repos et l’ouverture de ta propre bouche face à la caméra.

En l’absence de repères fiables, le modèle conserve sa géométrie au repos. Ses éventuelles expressions natives reconnues restent utilisables. Le mode de secours limite les mouvements aux sommets autour du visage et du cou. Une texture fixe sans géométrie de paupières ou de bouche ne permet pas de reproduire une fermeture anatomique complète.

### Formats pris en charge

Utiliser des GLB 2.0 autonomes, de face, axe vertical +Y, regard vers +Z, jusqu’à 65 Mio par fichier. Le lecteur prend en charge les triangles, bandes et éventails, les transformations des nœuds, les textures couleur embarquées, les couleurs des sommets et les cibles faciales nommées reconnues. Les squelettes sont lus dans leur pose initiale. La scène utilise le suivi en direct. Les clips d’animation préenregistrés ne sont pas lus. Réexporter sans Draco, Meshopt ni texture externe. Les limites de densité et de mémoire s’appliquent en plus de la taille du fichier.

## Régler les lèvres avant un live

1. Dans **Avatars**, choisis le personnage. Le badge de la scène indique le rendu 2D ou 3D.
2. Choisis **Calibrer → Calibrage guidé**. Regarde la caméra de face, ferme les lèvres sans serrer, dis « aaa » puis referme la bouche. Attends que chaque étape soit validée avant de passer à la suivante.
3. Vérifie le résultat et touche **Enregistrer pour cet avatar**. Le calibrage manuel au repos et bouche ouverte reste disponible.
4. Si tu veux ajouter l’analyse des voyelles sans produire de son, touche **Lèvres seules**. Pour parler, utilise **Voix alien**.
5. Ouvre **Réglages** pour affiner la sensibilité et le profil. Pour le rap, commence par **Rapide** et un retard de **0 ms**. Avec le vocodeur, cette valeur compense ses 23 ms de traitement. Un retard manuel remplace la compensation automatique. Si ton casque est en retard, essaie 30 ms, puis augmente par pas de 10 ms.
6. Appuie sur **Live** pour masquer les commandes. Un appui long sur la scène ou le bouton Retour les réaffiche.

| Profil | Usage conseillé |
| --- | --- |
| Naturel | Conversation |
| Rapide | Rap, débit soutenu |
| Doux | Narration, mouvements progressifs |

La calibration mesure une médiane sur au moins cinq images réparties sur 350 ms ou plus. Elle rejette les poses instables ou sans séparation suffisante entre repos et ouverture. Elle garde les réglages existants si la mesure échoue.

## Tester et enregistrer la voix

Les quinze profils ont chacun un timbre et une ambiance indépendante du décor. Ils n’utilisent aucune piste de retour de la voix brute. Le vocodeur analyse la mélodie relative de la phrase, la répartition des fréquences et les consonnes. Les mots, le rythme et l’accent peuvent encore permettre de reconnaître une personne.

| Voix | Ambiance sonore |
| --- | --- |
| Abyssale | Profondeurs et sonar |
| Souverain | Chœur du temple |
| Annunaki | Réacteurs orbitaux |
| Spectrale | Vent spectral |
| Androïde | Passerelle radio |
| Colosse | Roches et grondements |
| Reptilien | Jungle nocturne |
| Oracle | Carillons du sanctuaire |
| Ombre | Grotte et gouttes |
| Alien | Signaux extraterrestres |
| Sirène | Vagues lointaines |
| Sentinelle | Radar et servomoteurs |
| Chaman | Percussions rituelles |
| Cristal | Résonances de cristal |
| Néant | Nappes cosmiques |

1. Dans **Voix**, utilise les flèches ou ouvre la liste. Commence par **Abyssale** avec profondeur à 75 %, texture vocale à 85 % et ambiance à 52 %.
2. **Écouter l’ambiance · 6 s** fonctionne sans micro. Règle le niveau du fond séparément. À 0 %, l’ambiance et ses réflexions sont coupées. Le fond baisse automatiquement pendant la parole.
3. **Tester ma voix · 6 s** lit la prise après avoir coupé le micro. **Exporter WAV** enregistre le mélange transformé et son ambiance à 44,1 kHz. La préécoute du fond seul ne remplace pas l’essai vocal en mémoire.

Sur la scène, branche un casque et active **Voix alien**. Vérifie le niveau de sortie avant de passer en plein écran. Pour filmer, choisis le son interne seul si ton enregistreur d’écran le permet. L’option micro de l’enregistreur peut reprendre ta voix naturelle. Pluthor ne remplace pas l’entrée micro des autres applications. Fais un essai court et réécoute-le avant la diffusion.

## Décors animés

Les 30 nouvelles scènes occupent les premières cartes de **Décors**. Les dix anciens lieux restent accessibles dans **Classiques**, avec une entrée personnalisée. Les filtres de la galerie permettent de parcourir les univers et **Repérer** retrouve le choix actif. Touche le nom du décor sur la scène pour le regarder sans avatar en plein écran. Un second toucher ou Retour rétablit la scène.

Les décors sont des images verticales originales à l’aspect photographique, avec des couches animées calculées sur l’appareil. Le cadrage conserve le point d’intérêt entre le mode studio et le plein écran. L’animation de la météo est une simulation locale en temps réel, sans service de prévision ni géolocalisation. Par exemple, Mars présente du sable en suspension, la Lune des impacts et le cockpit des variations des réacteurs.

Dans **Réglages**, active **Animer la météo**, puis choisis **Météo évolutive**. Le mode automatique modifie l’intensité au fil des secondes. Les autres modes imposent une intensité adaptée à chaque lieu. Le mode économie réduit la quantité de particules et la fréquence de dessin.

## Synchronisation et modèles

Le suivi Honor utilise MediaPipe sur les appareils compatibles et ML Kit en secours. La variante Compat propose une estimation simplifiée. La caméra commande les fermetures de lèvres. Le micro analyse les voyelles toutes les 16 ms et peut prendre le relais lorsque le visage sort du cadre. Cette cadence décrit le traitement du signal. Le délai jusqu’à l’écran dépend aussi de la caméra, du calcul, de la sortie audio et de l’affichage.

Le modèle Alpha d’origine et les cinq GLB HD conservent leurs textures. Les poses de la mâchoire, l’arrondi et l’étirement sont pilotés par la même mesure en 2D et 3D. Sur les GLB importés, les cibles nommées sont utilisées quand elles existent. Les photographies et les modèles sans articulations précises restent approximatifs. Le moteur estime des formes de bouche et ne reconnaît pas chaque phonème. La voix transformée sort sur le périphérique audio du téléphone. Les autres applications choisissent leur propre entrée micro.

## Compilation et vérification

Utiliser Java 17, Gradle 8.7 et Android SDK 34. Les 30 fonds de la série scene_live sont inclus dans le dépôt. Pour régénérer les sept anciens décors procéduraux, exécuter `python3 tools/generate_live_scenes.py` dans un environnement avec Pillow 11.3.0 et NumPy 2.3.5. Le workflow [Android](.github/workflows/android.yml) génère et vérifie les ressources puis lance les tests de l’émulateur.

```bash
bash tools/check_lips.sh
bash ./gradlew assembleHonorDebug assembleHonorRelease assembleCompatDebug
bash ./gradlew connectedHonorDebugAndroidTest
```

Le package stable est `fr.chk.alienlive` (Honor, Android 6 et versions ultérieures). La préversion `fr.chk.alienlive.preview` est indépendante. L’installation de la stable ne transfère pas les données de la préversion. Conserver les deux installations tant que les données utiles restent dans la préversion.

Les comptes rendus suivants décrivent l’évolution du projet. Les informations de version et de distribution à jour figurent dans [MAJAUTO.md](MAJAUTO.md).

<details>
<summary>Historique technique des premières versions</summary>

# CHK Alien Live — Avatar Alien Pluthorien

**Dépôt officiel exclusif :** https://github.com/Chasmet/Avatar-alien-pluthori-n-

Application Android Java avec compileSdk/targetSdk 34, minSdk 21 (compat) ou 23 (Honor).

## Fonctionnalités intégrées

- Caméra frontale, suivi du visage via ML Kit Face Detection embarqué pour Honor 200 ; mode Android classique disponible pour appareils plus anciens
- Huit styles de voix, préécoute micro en direct, réglages de profondeur et de mix
- Décors évolutifs animés : nuages, particules, pluie, tempêtes, éclairs et météo
- Plusieurs personnages, choix des décors et importation locale depuis la galerie
- Mode plein écran destiné au partage d'écran TikTok LIVE mobile
- Vérification de nouvelles versions via le manifeste update.json de ce dépôt

**Limites réelles :** les avatars actuels sont des portraits 2D, et non des modèles faciaux photoréalistes riggés ; la bouche reste une simulation. Android ne garantit pas la capture du son transformé par TikTok. Ces fonctions doivent être testées sur le téléphone.

## Compilation

Workflow officiel : `.github/workflows/android.yml`. Commande : `bash ./gradlew assembleHonorDebug assembleHonorRelease assembleCompatDebug`. Le workflow publie des artefacts de test et un APK release non signé.

## MAJAUTO

Le package stable est `fr.chk.alienlive`. Les versions stables doivent être signées avec la même clé permanente que la v0.5.11, qui ne doit jamais être committée.

Après compilation, l'APK est signé hors dépôt, transféré dans `distribution/`, et accompagné de `update.json` avec versionCode, versionName, packageName, apkUrl et SHA-256. Le workflow `.github/workflows/publish.yml` contrôle les métadonnées et publie la Release.

Le téléphone consulte `https://raw.githubusercontent.com/Chasmet/Avatar-alien-pluthori-n-/main/update.json`, télécharge l'APK vérifié puis demande à Android de procéder à l'installation.

**Migration depuis v0.5.11 :** cette ancienne version pointe encore vers l'ancien dépôt. Installer une fois la nouvelle version depuis ce dépôt **par-dessus** v0.5.11, sans la désinstaller, dès lors que la signature est identique. Les futures versions utiliseront le nouveau canal.

Le projet reste gratuit et ne nécessite aucun serveur de calcul ni API payante.
## Prototype GLB natif

Le Pluthorien Alpha inclut maintenant le véritable fichier `app/src/main/assets/pluthorien_alpha.glb`, chargé sur Android par `Alien3DView` (OpenGL ES 2.0 local). Il tourne dans le décor animé ; la mâchoire `Jaw_Lower_Animatable` se déplace avec la détection faciale. Dans Réglages, désactive `Pluthorien Alpha — véritable modèle GLB 3D` pour revenir au portrait 2D. Les autres extraterrestres restent en 2D. Ce premier GLB dérivé d'une seule image conserve une texture frontale réaliste mais ses profils sont encore approximatifs : aucun modèle facial phonémique complet n'a été créé.

## Audit 22 novembre 2026

L'interface utilisateur devient « Nous sommes le peuple de Pluthor » ; la pastille TikTok est supprimée. Le suivi caméra et l'animation de la mâchoire ont été affinés ; parallaxe, brume et déplacements du décor sont renforcés. Voir `AUDIT-2026-11-22.md` pour les limites physiques des lèvres du modèle GLB. Le nouveau workflow `automatic-release.yml` publie uniquement si la clé de signature permanente est présente dans les secrets GitHub et qu'elle correspond exactement au certificat historique.

## Les cinq modèles GLB (mise à jour du 22 novembre 2026)

Les cinq modèles prédéfinis sont inclus dans `app/src/main/assets/` : `pluthorien_alpha_rig.glb`, `pluthorien_sage_rig.glb`, `pluthorien_guard_rig.glb`, `pluthorien_shadow_rig.glb` et `pluthorien_annunaki_rig.glb`. Les modèles ont été générés à partir des portraits originaux de l'application, avec tête texturée, buste et partie inférieure de mâchoire distincte `Jaw_Lower_Animatable`. Le GLB Alpha historique reste disponible avec l'option « modèle 3D d'origine » dans les réglages. Les fichiers utilisent glTF 2.0 avec `EXT_texture_webp` et textures embarquées ; le rendu Android local les lit via BitmapFactory, sans serveur de génération. Le personnage personnalisé importé reste en 2D. **Limite** : la géométrie reconstruite d'une seule photo ne possède pas tous les blendshapes nécessaires au lip-sync phonémique, et les profils sont approximatifs.

## Préversion Android installable (canal parallèle)

En l'absence de la **clé privée de signature historique**, le dépôt publie automatiquement sur GitHub Releases, après une compilation réussie, les APK de prévisualisation `CHK-Pluthor-Honor-Preview.apk` et `CHK-Pluthor-Android-Preview.apk`. Ils portent volontairement le package `fr.chk.alienlive.debug` pour s'installer **en parallèle** de l'application stable : l'ancienne application et ses données restent intactes. Le mode debug utilise `update-preview.json`, distinct de `update.json`, pour proposer ses futures mises à jour dans l'application. La clé debug est conservée dans un cache GitHub Actions (ce cache est révocable/expirable, il ne remplace pas le stockage permanent d'une clé de production). Cette préversion ne doit pas être présentée comme une mise à jour stable de `fr.chk.alienlive`. Une MAJAUTO stable sans réinstallation n'est cryptographiquement possible qu'avec le certificat privé historique.

Les APK de prévisualisation portent les noms de Release `app-honor-debug.apk` et `app-compat-debug.apk`; le manifeste `update-preview.json` doit pointer exactement vers le premier fichier. La publication est maintenant dans le workflow de compilation sur branche main.\n
### Signature vérifiée de la préversion v2

À partir du canal `update-preview-v2.json`, l'application de prévisualisation porte le package `fr.chk.alienlive.preview` et utilise un certificat de débogage distinct de la v0.6.16 (`fr.chk.alienlive.debug`). Le workflow crée une clé JKS dédiée **une seule fois**, la réutilise à chaque compilation et refuse de régénérer un certificat différent si le manifeste v2 existe. Le cache GitHub Actions n'étant pas un coffre de clés permanent, des secrets ou une sauvegarde privée du JKS restent nécessaires pour garantir les mises à jour à très long terme. Le canal historique `fr.chk.alienlive` ne peut être mis à jour sans retrouver son certificat privé d'origine.

### Lecture des versions sans manifeste GitHub à écrire

Le canal de prévisualisation v2 lit désormais directement les Releases GitHub publiques (uniquement les tags `chk-pluthor-preview-v2-*`) et vérifie le SHA-256 fourni avec l'APK. Il n'exige plus qu'un workflow modifie un fichier manifeste via l'API GitHub. Le fichier `update-preview-v2.json` conservé dans le dépôt est un **marqueur public de certificat** : si le cache de la clé privée est perdu, les nouvelles compilations sont bloquées, ce qui empêche la publication d'une mise à jour impossible à installer sur la version existante.

## Fidélité du rendu (correctif 22 novembre 2026)

**La version stable v0.6.9 est la référence visuelle.** Sans action de l'utilisateur :
- Le personnage Alpha utilise `pluthorien_alpha.glb` (fichier original identique, SHA Git `bf81d4ec17731d4535ab0bfa7d91feda9976caee`) et son pivot de mâchoire d'origine.
- Les personnages Sage, Gardien, Ombre et Annunaki utilisent leurs portraits photoréalistes historiques, non les GLB approximatifs.
- Le cadrage du décor suit les mêmes proportions que la stable.
- Les cinq fichiers `*_rig.glb` restent disponibles, mais leur utilisation exige d'activer explicitement « Tester les GLB reconstruits des autres aliens » ou « Tester le GLB Alpha reconstruit » dans Réglages.
- L'ancienne préférence `originalAlphaModel=false` (héritée d'une préversion) ne force plus le visage reconstruit.
- `tools/verify_visual_fidelity.py` bloque une compilation si le GLB original est altéré ou si ces réglages deviennent actifs par défaut.

Cette correction est un retour à la référence d'apparence, pas une validation photographique de chaque écran : tester sur Honor 200 avant de diffuser.


## Améliorations LIVE — lèvres, voix et GLB individuels (22 novembre 2026)

- La bouche 3D réagit à la détection ML Kit **et** au niveau de parole réel du micro (si le moteur vocal est activé). Sans son, aucune animation artificielle ; le mode photo 2D conserve aussi ses animations d'origine.
- Le moteur de voix locale traite maintenant le signal à 44,1 kHz, sans allouer de nouveau tableau de presets à chaque échantillon ; ajout de filtrage passe-haut, réduction légère du bruit et lissage du niveau servant aux lèvres. Les réglages de voix existants restent disponibles.
- Les cinq GLB embarqués demeurent : Alpha original par défaut ; Sage, Gardien, Ombre et Annunaki activables **un par un** depuis Personnages sans remplacer les portraits 2D par défaut. Le réglage global de test 3D demeure accessible.
- MAJAUTO : la Release contient les sommes SHA-256 pour les APK Honor et Compat. Le gestionnaire exploite le digest GitHub ou, en secours, les sommes inscrites dans les notes, puis vérifie le certificat Android avant l'installation. La même signature est obligatoire pour conserver les données.
- Limites : pas de synchronisation phonétique complète sans blendshapes faciaux ; une application externe ne reçoit pas automatiquement la voix transformée par CHK. Tests visuels et audio nécessaires sur appareil réel.

## Cinq avatars GLB HD articulés (génération déterministe)

La compilation génère cinq fichiers GLB **réels** dans `app/src/main/assets/` :

| Personnage | Fichier facultatif |
| --- | --- |
| Pluthorien Alpha | `pluthorien_alpha_hd.glb` |
| Pluthorien Sage | `pluthorien_sage_hd.glb` |
| Pluthorien Gardien | `pluthorien_guard_hd.glb` |
| Pluthorien Ombre | `pluthorien_shadow_hd.glb` |
| Annunaki ancien | `pluthorien_annunaki_hd.glb` |

- `python3 tools/generate_alien_hd.py` réutilise **exactement** les textures WebP embarquées dans les GLB précédents, sans télécharger ni inventer de nouvelles photos.
- Le maillage avant est subdivisé et conserve le portrait d'origine. Le maillage arrière possède une profondeur arrondie, avec un buste et une cavité buccale. Les oreilles des personnages Sage et Gardien sont sculptées en volume.
- Les cibles de déformation `mouthOpen`, `mouthFunnel`, `mouthSmile`, `eyeBlink`, `jawLeft` et `jawRight` sont présentes dans les GLB. Le rendu Android pilote réellement `mouthOpen` et `eyeBlink` par le microphone/la caméra. Les autres cibles sont disponibles pour des moteurs 3D compatibles ; elles ne constituent pas une reconnaissance phonétique.
- `python3 tools/verify_glb_hd.py` contrôle les cinq fichiers, leurs sommets, les articulations et l'identité binaire des textures d'origine. GitHub Actions enregistre les vrais `.glb` après validation puis les place dans l'APK signé.
- Le Pluthorien **Alpha original** `pluthorien_alpha.glb` reste le rendu utilisé par défaut. Les quatre autres portraits 2D historiques restent par défaut ; chaque GLB HD s'active individuellement depuis « Personnages », ou via les réglages expérimentaux.

**Limite importante :** une photographie unique ne donne ni profondeur réelle derrière le visage ni capture des expressions. Il s'agit d'une reconstruction 3D procédurale avec face fidèle de face et arrière approximatif, **pas** d'un scan photoréaliste parfait à 360°. Les visèmes sont une animation géométrique guidée par l'ouverture de la bouche, pas une synchronisation phonème par phonème.

## Nouveau : Annunaki 1 et les futurs GLB importés

- Ouvrir **Personnages** > **Importer un vrai modèle 3D GLB**, sélectionner le fichier via Documents. L'application copie et valide le fichier dans son stockage privé.
- **Mes modèles 3D** permet de sélectionner ou retirer les modèles individuellement, jusqu'à 24 personnages de 65 Mo chacun. Les anciens avatars restent intacts et les imports survivent aux mises à jour APK compatibles avec la signature existante.
- Le fichier Annunaki 1 transmis possède 221599 sommets, 384000 triangles, une texture multivue et zéro animation/skin. Le moteur découpe les indices 32 bits en blocs compatibles OpenGL ES 2.0 et réduit la résolution GPU des grandes textures pour préserver la mémoire.
- L'animation automatique non destructive propose de petits mouvements de bouche, de paupières et de regard, une rotation progressive de tête/cou et la respiration. Ces déformations approximatives ne constituent pas une retopologie ou un rig facial authentique.
- Le décor Annunaki bénéficie de météo évolutive, brume, particules, vaisseaux et nouveaux piliers lumineux animés. L'économie de batterie réduit les effets et FPS.
- Le GLB optimisé livré dans la conversation possède 7 morph targets et 3 clips glTF. CHK anime en direct surtout l'ouverture de bouche et le clignement, tandis que les clips embarqués restent utilisables par un lecteur compatible. Le fichier uploadé n'est pas inscrit en dur dans GitHub : son import une seule fois via Documents le rend utilisable et durable dans l'app.

## Suivi visage v2 — correctif de l'inclinaison, détection indépendante des yeux et décors supplémentaires

- **Correctif vertical** : le signal ML Kit \`getHeadEulerAngleX()\` est inversé au rendu 3D pour que lever la tête fasse lever celle du GLB ; correction appliquée au modèle Alpha et aux GLB importés (shader du cou). Si un téléphone inverse encore cette convention, **Réglages → Inverser haut / bas** permet de l'adapter sans nouvelle mise à jour.
- **Yeux séparés** : ML Kit estime indépendamment l'ouverture de chaque œil. Le shader répartit les poids de clignement par côté du visage ; on ne fait plus cligner les deux yeux systématiquement dès qu'un seul se ferme.
- **Bouche** : le mouvement utilise l'écart mesuré entre les lèvres par les contours ML Kit, complété par le micro si le moteur vocal fonctionne. Le sourire est estimé par ML Kit et appliqué doucement aux GLB importés. Un GLB sans rig facial conserve seulement des déformations approximatives ; pas de véritable suivi des pupilles ou des phonèmes.
- **Diagnostic de caméra** : dans Réglages, activer « Afficher le diagnostic yeux et bouche en direct ». Sur l'accueil, un panneau affiche œil G, œil D, bouche, sourire et inclinaison verticale. Ce panneau disparaît en mode LIVE plein écran pour ne pas gâcher la scène. La version Compat (API 21, sans ML Kit) indique « N/D » pour les yeux non pris en charge.
- **Quatre nouvelles scènes sélectionnables** : Grotte des cristaux, Forêt bioluminescente, Cité orbitale et Désert aux deux lunes. Les illustrations de fond sont produites hors ligne avec \`tools/generate_live_scenes.py\` dans GitHub Actions et vérifiées par \`tools/verify_face_scenes.py\`. Les poussières, lucioles, faisceaux, navettes et météores bougent en direct avec le mode économie de batterie. Les trois décors historiques et l'emplacement de décor personnalisé (index 3) sont préservés.
- **Confidentialité** : les images de caméra sont analysées localement sur le téléphone ; aucune vidéo n'est envoyée à un serveur pour le suivi facial.
- **Tests matériels** : l'inversion et les indicateurs sont vérifiés statiquement et compilés par GitHub Actions. Il reste à valider sur le Honor 200 la direction physique des mouvements, le cadrage et la précision des expressions du GLB choisi.


</details>
