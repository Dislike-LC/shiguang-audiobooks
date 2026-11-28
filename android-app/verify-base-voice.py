"""Verify the rebuilt lightweight app retains the original 1.4.5 speech implementation."""
from pathlib import Path
import re,subprocess,zipfile,hashlib

root=Path(__file__).resolve().parent
currentVersion=re.search(r'android:versionName="([^"]+)"',(root/'app/AndroidManifest.xml').read_text(encoding='utf-8')).group(1)
old=root/'output/Shiguang-1.4.5.apk';new=root/'output'/('Shiguang-'+currentVersion+'.apk')
assert hashlib.sha256(old.read_bytes()).hexdigest()=='160d7c8a35d353224262d71143c72da76fb878280a3a0364921df7ea168bb715'
out=root/'build/base-voice-check';out.mkdir(parents=True,exist_ok=True)
tool=next((root/'tools/build-tools').glob('*/dexdump.exe'))
dumps={}
with zipfile.ZipFile(old) as before,zipfile.ZipFile(new) as after:
    for name in ['native-speech.js','native-import.js','fflate.js']:
        assert before.read('assets/'+name)==after.read('assets/'+name),name
    a=before.read('assets/app.js').decode();b=after.read('assets/app.js').decode()
    assert re.search(r'const tones=(.*?);if',a).group(1)==re.search(r'const tones=(.*?);if',b).group(1)
    for expression in [r'u.voice=(.*?);u.rate=',r'u.pitch=(.*?);u.onboundary=']:
        assert re.search(expression,a).group(1)==re.search(expression,b).group(1),expression
    assert not any(n.endswith('.so') or 'voices.js' in n or 'offline-model' in n or 'licenses/' in n for n in after.namelist())
    assert new.stat().st_size<100000,'Unexpected large dependency'
    for version,z in [('1.4.5',before),(currentVersion,after)]:
        dex=out/(version+'.dex');dex.write_bytes(z.read('classes.dex'))
        r=subprocess.run([str(tool),'-d',str(dex)],capture_output=True,text=True,encoding='utf-8',errors='replace',check=True);dumps[version]=r.stdout
def instructions(version,method):
    text=dumps[version];start=text.index('com.shiguang.book.PlaybackService.'+method+':');end=text.find('\n    #',start)
    return [re.sub(r' // (field|method|type|string)@[0-9a-f]+','',line.split('|',1)[1]).strip() for line in text[start:end].splitlines() if re.search(r'\|[0-9a-f]{4}:',line)]
for method in ['selectVoice','play','speakParagraph','pause']:
    assert instructions('1.4.5',method)==instructions(currentVersion,method),method
print('PASS: original 1.4.5 presets/voice expressions and four native speech methods preserved; no neural libraries; lightweight APK')
