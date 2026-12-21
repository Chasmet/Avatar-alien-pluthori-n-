# Pluthor · CHK Alien Live · 0.6.42 stable · 21/12/2026

Sync 30 Numérique · https://github.com/Chasmet/Avatar-alien-pluthori-n- · branche main
Android Honor fr.chk.alienlive, versionCode 20042. Préversion fr.chk.alienlive.preview et ancien débogage fr.chk.alienlive.debug séparés. Aucune soumission Google Play.
Sauvegarde backup/pluthor-avant-suivi-glb-20261221 au commit 9769c384. Modifications du suivi, de l’import et des repères 1934506f, e7bb82ae et 8025ddc1. Livraison 02281aec.

Certificat public SHA-256 06b966d58e77ae9bd84f6c60f6ddef567b3f31e849d5eaa5bbec2c2ab7db3c12.
Signature stable conservée hors dépôt, procédure dans MAJAUTO.md.

SHA-256 de l’APK 4fada7eb8ae09b0e365403faaae2c65dfb06be4eec799cfb4682553ed3b79b49

https://github.com/Chasmet/Avatar-alien-pluthori-n-/releases/download/chk-alien-live-v0.6.42/CHK-Alien-Live-v0.6.42.apk

## FAIT

Repères du visage calculés dans la projection orthographique de chaque GLB. Les quatre géométries contrôlées ont leurs repères initiaux, dont deux exports identiques en géométrie. Les déformations de secours sont localisées. Le visage garde son expression neutre quand la détection n’est pas fiable et que le fichier ne contient pas de cibles natives. Les anciennes formes approximatives CHK v1 d’ouverture et de clignement sont neutralisées. Les photos et les modèles sont conservés.
Avatars → + GLB accepte plusieurs fichiers autonomes, 65 Mio au maximum par fichier. Les cartes des modèles apparaissent en tête et les miniatures après la première ouverture. Calibrer → Repères du GLB permet de régler les yeux et la bouche, puis de tester l’animation sans caméra. Mes lèvres permet la mesure du repos et de l’ouverture de la bouche de l’utilisateur.

## TESTÉ

Lecture locale de cinq fichiers GLB, 384 000 triangles chacun et 8 lots de rendu par fichier. Cinq textures embarquées décodées, positions, indices et UV contrôlés. Dix poses de rendu par modèle, essais supplémentaires aux réglages extrêmes, retour à la pose neutre. Sur un modèle en buste, en 720 × 960 à 82 % d’ouverture, le déplacement maximal dans la zone des lèvres passe de 0 à 13,40 px, celui du torse de 6,86 à 0,00 px. Il s’agit de mesures de sommets en rendu logiciel avec des poses simulées.
Les 19 tests Android sont passés sur émulateur Android 11. Mise à jour 0.6.9 → 0.6.39 → 0.6.42, UID conservé, activité principale au premier plan. APK publié sur GitHub puis téléchargé et comparé à l’original signé. update.json activé par le commit 8cdb7f80. Les six autorisations déclarées et le certificat sont inchangés. Aucun modèle importé n’est distribué.


Compilation et tests de suivi https://github.com/Chasmet/Avatar-alien-pluthori-n-/actions/runs/50855498515

Vérification de la mise à jour et de la publication https://github.com/Chasmet/Avatar-alien-pluthori-n-/actions/runs/50856527595

## LIMITES ET SUITE

Le clignement reste approximatif sur les surfaces sans paupières séparées. Les clips d’animation préenregistrés ne sont pas lus. Un fichier Draco ou Meshopt demande une réexportation sans cette compression. Vérifier la réactivité caméra et micro en conditions réelles sur le téléphone. La clé de préversion reste indisponible. Garder les installations et leurs données.
