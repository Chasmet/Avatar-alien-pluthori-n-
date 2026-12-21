#!/usr/bin/env bash
# Tests de traitement du signal, sans appareil, micro, SDK ou réseau.
set -euo pipefail
cd "$(dirname "$0")/.."
dest=$(mktemp -d)
trap 'rm -rf "$dest"' EXIT
source_dir=app/src/main/java/fr/chk/alienlive
javac -encoding UTF-8 -d "$dest" "$source_dir"/{WLipSync,LipProfile,LipMotion,LipCalibrationCapture}.java \
  tools/{TestSpeech,TestLipCalibration,TestLipMotion}.java
for suite in TestSpeech TestLipCalibration TestLipMotion; do
  java -cp "$dest" "fr.chk.alienlive.$suite"
done
