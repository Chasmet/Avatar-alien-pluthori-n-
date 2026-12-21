# Pluthor · CHK Alien Live · 0.6.44 · 21/12/2026

Sync 30 Numérique · https://github.com/Chasmet/Avatar-alien-pluthori-n- · branche main

APK stable Honor `fr.chk.alienlive`, versionCode 20044, SDK cible 34. Préversion `fr.chk.alienlive.preview` et ancien débogage `fr.chk.alienlive.debug` séparés. Aucune soumission Google Play pour cette livraison.

Sauvegarde `backup/pluthor-avant-voix-claire-20261221` au commit f47d2476. Code e270963e, banc Android et génération des décors 2630e5ad. Livraison 1955a018, activation d91221bb.

Certificat public SHA-256 `06b966d58e77ae9bd84f6c60f6ddef567b3f31e849d5eaa5bbec2c2ab7db3c12`. Signature stable hors dépôt selon [MAJAUTO.md](MAJAUTO.md).

[APK stable](https://github.com/Chasmet/Avatar-alien-pluthori-n-/releases/download/chk-alien-live-v0.6.44/CHK-Alien-Live-v0.6.44.apk) · SHA-256 `0f85dceb34e0210d3c4203c05518afcdbcc038f6684057cab84dfb53874f0b8e`

## FAIT

- Vocodeur mono local à 44,1 kHz. Huit timbres synthétiques. Les curseurs modifient la hauteur, la couleur et la modulation. Aucun trajet direct du signal micro vers le haut-parleur ou l’export dans Pluthor. Le traitement des lèvres reste indépendant.
- Test de six secondes en mémoire, réécoute micro arrêté, export volontaire en WAV, contrôle séparé des niveaux d’entrée et de sortie. Les boutons de scène distinguent **Lèvres seules** et **Voix alien**. Avec le vocodeur et le retard réglé sur zéro, les lèvres compensent la fenêtre de traitement de 1 024 échantillons, soit environ 23 ms.
- Calibrage guidé du repos, de l’ouverture et du retour au repos. Repères du GLB agrandis. Les expressions natives restent prioritaires. La solution de secours déplace les lèvres et ajuste l’ombrage à l’ouverture. Les bustes sont recadrés en direct.
- Trois décors animés supplémentaires, avec une couche de mouvement adaptée au mode économie. Les identifiants historiques sont conservés.

## TESTÉ

- Essais locaux du vocodeur, de l’amplitude, des consonnes synthétiques, du silence et de l’invariance à la polarité. Six extraits de parole synthétique sur chacun des huit profils, soit 48 sorties sans saturation numérique. Ces mesures ne déterminent pas l’intelligibilité sur un téléphone réel.
- Cinq GLB importés, chacun rendu sur 14 poses sous OpenGL ES logiciel. Le contrôle de la bouche à 38 et 65 % a déplacé les lèvres du buste de 5,64 et 9,64 px respectivement, sans déplacement du torse ni des yeux. Les modèles privés et les vidéos ne font pas partie du dépôt.
- Contrôles de calibration, de synchronisation et des sept décors générés. [Tests Android](https://github.com/Chasmet/Avatar-alien-pluthori-n-/actions/runs/50864022265) sur émulateur Android 11, 23 réussis.
- [Livraison et migration](https://github.com/Chasmet/Avatar-alien-pluthori-n-/actions/runs/50865111873) de 0.6.9 à 0.6.42 puis à 0.6.44 sur émulateur, conservation de l’UID et ouverture de la scène. APK publié sur GitHub puis retéléchargé et comparé avant activation du manifeste.

## LIMITES ET SUITE

La capture de référence est entièrement muette. Aucun test de voix réelle ni de latence physique sur Honor. Vérifier une prise dans **Voix → Tester ma voix · 6 s**, puis une capture d’écran avec **Voix alien** et le son interne seul. Le bouton micro d’un autre enregistreur peut capter la voix d’origine. Le rythme, l’accent ou les mots peuvent permettre de reconnaître une personne. La surface d’un modèle statique ne remplace pas un visage articulé.

Sur l’émulateur, le modèle Alpha historique conserve les aplats du cou et des épaules visibles dans la version 0.6.42. Il n’a pas été remplacé. Les GLB personnels restent sélectionnables dans **Avatars**. Les itinéraires de contrôle à distance du téléphone n’étaient pas disponibles. La préversion et le canal Play restent indépendants.
