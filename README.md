# Lyrics Together

Lecteur de musique Android dont les paroles suivent le chant.

- Lit la musique du téléphone, y compris écran éteint.
- Cherche les paroles synchronisées sur [lrclib.net](https://lrclib.net) d'après le titre, l'artiste et la durée.
- Peut écouter un morceau mal nommé : il transcrit le chant sur le téléphone, retrouve la chanson par son refrain et cale ses paroles sur la voix.
- Reprend et enregistre les fichiers `.lrc` placés à côté des morceaux (lus aussi par Samsung Music et Musicolet).
- Permet d'avancer ou de retarder les paroles, d'en choisir d'autres, ou de caler les lignes à la main.

Android 5 et plus ; l'écoute demande un téléphone 64 bits. Le son ne quitte jamais le téléphone : seuls partent le titre et l'artiste et, pour un morceau écouté, quelques mots qui reviennent dans le chant.

## Écoute

Le modèle ([Whisper](https://github.com/openai/whisper), licence MIT) est téléchargé à la demande depuis Hugging Face, à une version figée et vérifiée. Il tourne avec [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache 2.0) et [ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT), que Gradle récupère à la construction. `core/Hearing.kt` fait le reste : chercher les phrases qui reviennent, comparer les réponses à ce qui a été entendu, puis caler.

Essai sur de vraies transcriptions : `LYRIC_HEARD=transcriptions.json`, une liste de `{name, dur, segs: [[secondes, texte]]}`. Pour un émulateur : `-Pemulateur`.

## Mises à jour

- **Règles** : [`regles.json`](regles.json) contient les mots parasites des titres, les noms de chaînes et les compilations à ignorer. Augmentez `version` en le modifiant : les applis installées le reprennent seules, sans réinstallation.
- **Appli** : elle lit la dernière version publiée ici et propose de l'installer. GitHub construit et teste chaque version ; `outils/publier.ps1` la signe sur le PC qui garde la clé, puis la publie.
- **Bibliothèques** : Dependabot propose les nouvelles versions. Elles ne sont intégrées que si tous les tests passent et si Android 5 reste accepté.

## Construire

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

La signature lit `signature.properties` et `lyricpilote.keystore`, qui ne sont pas versionnés.
**Conservez-les** : sans la même clé, une mise à jour ne peut pas s'installer par-dessus l'ancienne version.

`LYRIC_LIVE=morceaux.json` active un essai réel sur une liste de morceaux (`title`, `artist`, `duration`).

