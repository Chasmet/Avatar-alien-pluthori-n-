# Pluthor · Installation et mises à jour

L’APK stable et les préversions ont des identifiants distincts. Aucune mise à jour ne doit désinstaller une application existante ou effacer sa bibliothèque.

| Canal | Identifiant Android | Distribution |
| --- | --- | --- |
| Stable Honor | `fr.chk.alienlive` | [Dernière version stable](https://github.com/Chasmet/Avatar-alien-pluthori-n-/releases/latest) et `update.json` |
| Préversion v2 | `fr.chk.alienlive.preview` | Tags `chk-pluthor-preview-v2-*` uniquement |
| Ancien débogage | `fr.chk.alienlive.debug` | Canal historique distinct |

Sur une installation stable récente, ouvrir **Réglages → Vérifier les mises à jour**. La version 0.5.11 pointait vers un ancien dépôt. Pour celle-ci, installer une fois l’APK stable actuel par-dessus l’application. L’installateur Android demande une confirmation.

## Contrôles de publication de la stable

- Certificat SHA-256 de référence de la version 0.6.9 — `06b966d58e77ae9bd84f6c60f6ddef567b3f31e849d5eaa5bbec2c2ab7db3c12`.
- Le workflow `android.yml` construit l’artefact Honor release non signé et lance les contrôles de source, de rendu, de caméra, de voix et d’interface.
- La signature automatique de `automatic-release.yml` exige les GitHub Secrets `APK_KEYSTORE_BASE64`, `APK_KEYSTORE_PASSWORD`, `APK_KEY_ALIAS` et `APK_KEY_PASSWORD`. Si un secret manque, ce workflow indique que la signature hors ligne est nécessaire et ne publie rien.
- Pour la signature hors ligne, récupérer l’artefact exact du run réussi, contrôler son empreinte et le signer avec la clé stable conservée hors dépôt. Vérifier l’APK avec `apksigner verify --verbose --print-certs` et comparer son certificat au précédent. Ne jamais déposer de clé, de mot de passe ou de jeton dans le projet.
- Le fichier public `distribution/vVERSION-signature-delta.json` décrit la différence binaire entre l’artefact et l’APK déjà signé. Pour une nouvelle livraison, fournir aussi le manifeste `distribution/candidate.json` et les notes `distribution/notes.md`. Tester la reconstitution avec `tools/reconstruct_signed_apk.py`. Elle doit reproduire l’APK signé octet par octet.
- Le workflow `publish.yml` vérifie la provenance du build, les empreintes des fichiers, le certificat et la version. Il teste la mise à niveau depuis 0.6.9 puis 0.6.44 sur un émulateur neuf. Après publication, il retélécharge l’APK et son manifeste, puis active le nouveau `update.json` seulement si les deux fichiers sont identiques aux originaux.

## Préversion

Le fichier `update-preview-v2.json` conserve le certificat attendu. La compilation vérifie le cache historique, puis le secret facultatif `PREVIEW_KEYSTORE_BASE64` si une sauvegarde du même certificat est disponible. L’absence de clé de préversion autorise les tests internes. Elle bloque la publication et l’envoi de l’APK de débogage. Le canal stable reste indépendant.
