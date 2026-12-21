#!/usr/bin/env bash
# Tests de traitement du signal, sans appareil, micro, SDK ou réseau.
set -euo pipefail
cd "$(dirname "$0")/.."
dest=$(mktemp -d)
trap 'rm -rf "$dest"' EXIT
source_dir=app/src/main/java/fr/chk/alienlive
javac -encoding UTF-8 -d "$dest" "$source_dir"/{AlienVoiceProcessor,WLipSync,LipProfile,LipMotion,LipCalibrationCapture,ModelRig}.java \
  app/src/honor/java/fr/chk/alienlive/FaceContinuity.java tools/{TestAlienVoice,TestSpeech,TestLipCalibration,TestLipMotion,TestFaceContinuity,TestModelRig}.java
for suite in TestAlienVoice TestSpeech TestLipCalibration TestLipMotion TestFaceContinuity TestModelRig; do
  java -cp "$dest" "fr.chk.alienlive.$suite"
done
