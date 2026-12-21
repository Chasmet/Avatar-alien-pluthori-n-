# Pluthor / CHK Alien Live 0.6.47 · 21/12/2026

Sync 30 Numérique · Chasmet/Avatar-alien-pluthori-n- · main  
APK personnelle fr.chk.alienlive · code 20047 · SDK cible 34 · Honor dès API 23. La préversion fr.chk.alienlive.preview est indépendante. Aucune soumission Google Play.
Certificat stable SHA-256 06b966d58e77ae9bd84f6c60f6ddef567b3f31e849d5eaa5bbec2c2ab7db3c12.
[APK signée](https://github.com/Chasmet/Avatar-alien-pluthori-n-/releases/download/chk-alien-live-v0.6.47/CHK-Alien-Live-v0.6.47.apk) · SHA-256 0f616567b1d5f0468fc0dd3bbfc4c3589552222d49fa99f7124137c729a4465d.

Sauvegarde backup/pluthor-avant-yeux-nez-20261221 au commit 99b7e555. Code 7be3c432. Livraison 0fc90524. Activation 299abe6e.

## FAIT

- Iris et orientation du regard, clignement indépendant, ouverture des paupières et sourcils avec le suivi avancé MediaPipe. Les mesures d’iris peu fiables sont écartées lors des fermetures. ML Kit utilise les contours, sans mesure directe des iris.
- La pointe et les ailes du nez suivent les expressions avec compensation du mouvement global de la tête, filtrage temporel et recentrage en cas de perte du visage.
- Portraits 2D et maillages GLB animés par zones. Les GLB sans expressions intégrées s’appuient sur les repères du visage. Les modèles déjà calibrés réutilisent les trois points existants. La position du nez est déduite des yeux et des lèvres, avec correction manuelle facultative.
- Réglages par personnage pour le nez et les sourcils, le regard et les paupières. Calibrer → Repères du GLB → Tester le visage lance une séquence de 5,4 s sans caméra. Déplacer N sur la pointe du nez si besoin. Appui long sur « Nez » pour revenir à la position automatique.
- Aucune nouvelle permission. Aucun changement de la chaîne vocale 0.6.46. Les GLB privés et la démonstration vidéo ne sont pas inclus dans le dépôt.

## TESTÉ

- 135 poses synthétiques, reprise de suivi, iris masqués, rotations, clignements et symétrie. Régression des lèvres, de la capture et de la voix.
- Rendu OpenGL sur 5 modèles importés et 6 intégrés, 12 poses par modèle. Dans les séquences du haut du visage seul, aucun déplacement mesuré dans la zone des lèvres. Contrôle du shader sous OpenGL ES 2.0. Sur les portraits, 1 024 poses simulées sans inversion du maillage.
- [Compilation Honor et Compat, 32 tests sur émulateur Android 11](https://github.com/Chasmet/Avatar-alien-pluthori-n-/actions/runs/50888015957). Contrôle du modèle MediaPipe et de la persistance du repère N sans perte des mesures de bouche.
- [Mise à jour et publication](https://github.com/Chasmet/Avatar-alien-pluthori-n-/actions/runs/50888833417). Versions 0.6.9 → 0.6.44 → 0.6.46 → 0.6.47. UID conservé, lancement vérifié. APK signée v1/v2/v3, retéléchargée et comparée. Version de la dernière release, URL et empreinte contrôlées dans update.json sur main.

## RESTANT À VÉRIFIER

Sur le Honor en conditions réelles, contrôler le regard gauche/droite, le clin d’œil et le plissement du nez en parlant. Le rendu dépend de la géométrie, de la lumière et de la position des repères. Le test simulé ne valide pas la latence de la caméra. Conserver « Suivi avancé MediaPipe » et « Animer les yeux » activés. Pour l’audio du live, la réception côté TikTok reste à confirmer séparément.
