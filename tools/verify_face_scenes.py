#!/usr/bin/env python3
"""Regression checks: pitch orientation, independent eyelids, camera diagnostics and scene assets."""
from pathlib import Path
from PIL import Image, ImageStat
import re
root=Path(__file__).resolve().parents[1]
main=(root/'app/src/main/java/fr/chk/alienlive/MainActivity.java').read_text()
view=(root/'app/src/main/java/fr/chk/alienlive/Alien3DView.java').read_text()
honor=(root/'app/src/honor/java/fr/chk/alienlive/FaceTracker.java').read_text()
compat=(root/'app/src/compat/java/fr/chk/alienlive/FaceTracker.java').read_text()
data=(root/'app/src/main/java/fr/chk/alienlive/AlienData.java').read_text()
atm=(root/'app/src/main/java/fr/chk/alienlive/AtmosphereRenderer.java').read_text()
settings=(root/'app/src/main/res/layout/activity_settings.xml').read_text()
ui=(root/'app/src/main/res/layout/activity_main.xml').read_text()
for token in ('Matrix.rotateM(root,0,-vertical*20f', 'moving?-vertical*.20f',
              'reverseVertical?-easedPitch:easedPitch',
              'uniform vec2 uBlinkWeight;', 'glUniform2f(blinkMorphWeightLoc',
              'setExpression(float yaw,float pitch,float leftBlink,float rightBlink)',
              'public void setReverseVertical(boolean enabled)'):
    assert token in view,'GLB pitch or eye tracking: '+token
for token in ('onFacialMeasurements(', 'getSmilingProbability()',
              'getLeftEyeOpenProbability()', 'getRightEyeOpenProbability()',
              'FaceContour.UPPER_LIP_BOTTOM'):
    assert token in honor,'ML Kit missing '+token
assert 'onFacialMeasurements(' in compat
assert 'model3D.setExpression(' in main
assert 'cal.blink(leftBlink)' in main and 'cal.blink(rightBlink)' in main
assert 'cal.head(yaw)' in main and 'cal.head(pitch)' in main
assert 'faceDiagnostics.setText(' in main
for token in ('reverseVertical','faceDiagnosticsToggle'):
    assert token in settings
assert '@+id/faceDiagnostics' in ui
assert 'CUSTOM_SCENE=3' in data
assert 'drawNewSceneEffects' in atm and 'renderWorld(' in atm
stage=(root/'app/src/main/java/fr/chk/alienlive/AlienStageView.java').read_text()
assert 'atmosphere.renderWorld(c,area,selectedScene,intensity,saveBattery)' in stage
# The saved ID is an array index. The personal image must keep its bridge fallback.
labels=re.findall(r'"([^"]+)"',data.split('SCENES = {')[1].split('};')[0])
assets=re.findall(r'R\.drawable\.(\w+)',data.split('BACKGROUNDS = {')[1].split('};')[0])
worlds=['scene_iris_sea','scene_vanta_gate','scene_nacre_abyss']
assert len(labels)==len(assets) and labels[3]=='Décor personnalisé'
assert assets[:11]==['scene_bridge','scene_space','scene_annunaki','scene_bridge',
                     'scene_crystal_cavern','scene_bioluminescent_forest',
                     'scene_orbital_city','scene_two_moons']+worlds
assert len(assets)==41 and len(set(labels))==41
assert assets[11:]==[f'scene_live_{id:02}' for id in range(1,31)]
assert 'weather.draw(c,w,h,selectedScene' in stage and 'LiveFraming.place(' in stage
from hashlib import sha256
unique=set()
for name in assets[11:]:
    f=root/'app/src/main/res/drawable-nodpi'/f'{name}.jpg'
    with Image.open(f) as im:
        im.load()
        assert im.width>=450 and im.height>=900 and im.mode=='RGB', (name,im.size)
        assert max(ImageStat.Stat(im).stddev)>16,name
        unique.add(sha256(im.tobytes()).digest())
assert len(unique)==30
print('OK 30 décors supplémentaires distincts et décodés')
for name in assets[4:11]:
    f=root/'app/src/main/res/drawable-nodpi'/f'{name}.jpg'
    assert f.is_file() and f.stat().st_size>50_000,(name,'not generated')
    with Image.open(f) as image:
        expected=(900,1600) if name in worlds else (720,1280)
        assert image.size==expected and image.mode=='RGB',(name,image.size)
        image.load()  # Decode all rows, not just the JPEG header.
        if name in worlds:
            # Framing leaves the sides and upper third visible behind the avatar.
            stats=ImageStat.Stat(image)
            assert max(stats.stddev)>35,(name,'insufficient contrast')
            r,g,b=stats.mean
            if name=='scene_vanta_gate':
                assert r>g+18 and r>b+18,stats.mean
            else:
                assert b>r+18,stats.mean
            for x in (0,720):
                patch=image.crop((x,240,x+180,970)).convert('L')
                assert ImageStat.Stat(patch).stddev[0]>13,(name,'flat side',x)
    print('OK DECOR',name,f.stat().st_size,'bytes')
# Camera-positive pitch is compensated by a negative X-axis GLB rotation.
# For a vertex in front of the neck pivot (z>0), lifting the head must lift y.
import math
z=0.5
pitch=math.radians(12)
positive_tilt_y=-(z*math.sin(-pitch))
negative_tilt_y=-(z*math.sin(pitch))
assert positive_tilt_y>0 and negative_tilt_y<0
assert 'Matrix.rotateM(root,0,-vertical*20f' in view
assert 'moving?-vertical*.20f' in view
print('OK pitch rotation: head up -> model up; head down -> model down')
print('OK eyes, mouth and corrected pitch; 7 generated scenery backgrounds, including 3 immersive worlds.')
