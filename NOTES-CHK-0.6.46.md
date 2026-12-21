# Pluthor / CHK Alien Live 0.6.46 — 21/12/2026

Sync 30 Numérique · Chasmet/Avatar-alien-pluthori-n- · main
Package personnel stable : fr.chk.alienlive ; code 20046 ; SDK cible 34. Préversion fr.chk.alienlive.preview distincte. Aucune soumission Google Play.
Certificat stable SHA-256 : 06b966d58e77ae9bd84f6c60f6ddef567b3f31e849d5eaa5bbec2c2ab7db3c12.
[APK signée](https://github.com/Chasmet/Avatar-alien-pluthori-n-/releases/download/chk-alien-live-v0.6.46/CHK-Alien-Live-v0.6.46.apk) · SHA-256 b7971b28fd6cf34dae69c2291421ee472ef9b5797553b757c2018da401b28549.
Sauvegarde backup/pluthor-avant-voix-live-20261221 au commit ab831d7c. Code afa8f630. Livraison 800bee3a. Activation 4a65f550.

## FAIT

- Nouvelle chaîne ClearLiveVoice : transformation temporelle par fenêtres synchronisées, hauteur et taille du conduit vocal, une seule voix dominante, compression anticipée et limiteur. 15 profils ; ancien vocodeur disponible via le commutateur Parole claire. Une transformation vocale ne garantit pas l'anonymat.
- Valeurs par défaut profondeur 52 %, texture 30 %, ambiance 16 %. Migration unique des anciens réglages supérieurs vers ces valeurs, niveaux plus bas conservés. Réduction jusqu'à 95 % du fond et 87,5 % des réverbérations lors de la parole. Bouton Voix seule, sans ambiance.
- Live ouvre un panneau de préparation audio. Voix activée explicitement, piste Android GAME ou MEDIA avec autorisation de capture, contrôle du volume multimédia ainsi que de la suspension du micro, indicateur de parole hors fond, test audible de trois notes. Le bouton de Studio voix « Utiliser cette voix sur la scène » transfère les choix et active la sortie transformée sur l'avatar.
- Enregistrement intégré de 15 secondes du mix exact de la scène, sans AudioRecord supplémentaire. Fin automatique ou manuelle. Export WAV par sélecteur et partage explicite (fichier de cache temporaire, accès en lecture au destinataire choisi). Le Studio voix garde le test différé 6 s et propose aussi le partage WAV.
- Analyse locale d'une capture vidéo (première piste, première minute), reconnaissance des trois notes, silence ou niveau faible. Aucun fichier utilisateur publié.
- Personnages, GLB, repères, météo et bibliothèques conservés.

## TESTÉ

- Capture utilisateur 29,35 s : RMS -61,04 dBFS, pointe -22,94 dBFS, silence majoritaire. Jauges internes actives, source audio système barrée ; selon l’utilisateur, l’enregistreur coupe le son du micro. Utilisateur confirme l'usage de TikTok en partage d'écran sur Honor.
- Tests JVM : 15 timbres, 90 extraits synthétiques comparés, 105 mesures à diverses amplitudes. Parole à -42 dBFS relevée de -22,02 à -20,75 dBFS, pas de saturation constatée. Tests de priorité voix et ambiances renforcés, WAV exact limité à 15 s, motif reconnu à 7 fréquences et 4 réencodages AAC. Les mesures de parole ne constituent pas une validation d'intelligibilité subjective.
- [Build Honor et Compat, 30 tests sur Android 11](https://github.com/Chasmet/Avatar-alien-pluthori-n-/actions/runs/50879104138), succès. Contrôle des deux attributs audio, de la lecture de la piste et décodage AAC généré sur Android. Analyse de la vidéo de référence : son très faible.
- [Publication et migration des 0.6.9, 0.6.44 et 0.6.45](https://github.com/Chasmet/Avatar-alien-pluthori-n-/actions/runs/50880074742), succès ; UID conservé, APK et manifeste retéléchargés, SHA-256 vérifié, mise à jour activée.

## À CONFIRMER

Téléphone Honor non joignable via les connecteurs. Pour un essai du rendu vocal indépendant de TikTok, activer Voix seule, choisir un timbre, utiliser Live / Activer la voix / Enregistrer la voix du direct et partager le WAV. Le bouton Voix / Tester ma voix 6 s reste disponible sans enregistreur externe. Pour TikTok en partage d'écran, sélectionner le son interne si proposé, couper son micro et garder Pluthor au premier plan. Deux applications ordinaires ne peuvent pas utiliser simultanément le même micro physique. Les tests de niveau et de capture locale ne démontrent pas ce que le public TikTok reçoit. Écouter depuis un deuxième appareil ; ne pas promettre un micro virtuel Android ni anonymat absolu.
