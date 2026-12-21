#!/usr/bin/env bash
# Tests de traitement du signal, sans appareil, micro, SDK ou réseau.
set -euo pipefail
cd "$(dirname "$0")/.."
dest=$(mktemp -d)
trap 'rm -rf "$dest"' EXIT
source_dir=app/src/main/java/fr/chk/alienlive
javac -encoding UTF-8 -d "$dest" "$source_dir"/{FaceSignals,LiveVoiceClip,ClearLiveVoice,LiveCheck,VoiceAmbience,LiveFraming,AlienVoiceProcessor,WLipSync,LipProfile,LipMotion,LipCalibrationCapture,ModelRig}.java \
  app/src/honor/java/fr/chk/alienlive/FaceContinuity.java tools/{TestFaceSignals,TestLiveVoiceClip,TestClearLiveVoice,TestLiveCheck,TestAmbience,TestLiveFraming,TestAlienVoice,TestSpeech,TestLipCalibration,TestLipMotion,TestFaceContinuity,TestModelRig}.java
for suite in TestFaceSignals TestLiveVoiceClip TestClearLiveVoice TestLiveCheck TestAmbience TestLiveFraming TestAlienVoice TestSpeech TestLipCalibration TestLipMotion TestFaceContinuity TestModelRig; do
  java -cp "$dest" "fr.chk.alienlive.$suite"
done
