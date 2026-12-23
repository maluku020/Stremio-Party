#!/bin/bash
# Draait in de nagemaakte telefoon (zie robot.yml): de echte APK, alle schermen, en duizenden willekeurige tikken (telefoon en tv-formaat).
P=com.maluku.teyfeyluku; S=/tmp/s; mkdir -p $S; n=0; MIS=""
lees() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1; }
# Het beginscherm van de nagemaakte telefoon zelf loopt soms vast; dat venster ligt dan over de app heen. Wegtikken.
# Gaat het over onze eigen app, dan is het een echte fout.
boom() { lees; for k in 1 2 3; do
    w=$(grep -oE 'text="[^"]*(isn.{1,6}t responding|keeps stopping|has stopped)[^"]*"' /tmp/u.xml | head -1); [ -z "$w" ] && return
    case "$w" in *Teyfey*) echo "ONZE APP HANGT: $w"; MIS="$MIS [app hangt]"; return;; esac
    echo "   (venster van de telefoon zelf weggetikt: $w)"; xy=$(plek Wait); [ -z "$xy" ] && xy=$(plek "Close app"); [ -n "$xy" ] && adb shell input tap $xy; sleep 3; lees
  done; }
foto() { n=$((n+1)); adb exec-out screencap -p > $S/$(printf %02d $n)-$1.png; boom
  python3 - "$1" <<'Y' || MIS="$MIS [onzin bij $1]"
import re,sys,html
s=html.unescape(open('/tmp/u.xml',encoding='utf8').read())
w=[t for t in re.findall(r' (?:text|content-desc)="([^"]+)"',s) if re.search(r'\b(null|NaN|undefined)\b|Exception|NEPGEHEIM|\{"',t) and ' @ ' not in t]
if w: print('ONZIN IN BEELD bij',sys.argv[1],w); sys.exit(1)
Y
}
ziet() { python3 -c "
import re,html
s=html.unescape(open('/tmp/u.xml',encoding='utf8').read()); print('   in beeld:',[t[:40] for t in re.findall(r' (?:text|content-desc)=\"([^\"]+)\"',s)][:45])"; }
plek() { python3 - "$1" <<'Y'
import re,sys,html
s=open('/tmp/u.xml',encoding='utf8').read()
for m in re.finditer(r'<node [^>]*>',s):
    g=lambda k: html.unescape((re.search(k+r'="([^"]*)"',m[0]) or [0,''])[1]); q=sys.argv[1]
    if q in (g(' text'),g('content-desc')) or (q.endswith('*') and (g(' text').startswith(q[:-1]) or g('content-desc').startswith(q[:-1]))):
        a=list(map(int,re.findall(r'\d+',g('bounds'))))
        if a[3]>a[1]+4: print((a[0]+a[2])//2,(a[1]+a[3])//2); break
Y
}
tik() { for i in 1 2 3 4 5 6 7 8; do [ -n "$VOOR" ] && adb shell $VOOR; boom; xy=$(plek "$1"); 
    # Ligt de knop achter de zwevende menubalk? Dan tik je op het menu. Eerst verder schuiven.
    [ -n "$VEEG" ] && [ -n "$xy" ] && [ "${xy#* }" -gt 2000 ] && [ $i -lt 7 ] && { adb shell input swipe 500 1500 500 1000 400; sleep 2; continue; }
    [ -n "$xy" ] && { adb shell input tap $xy; sleep 2; return 0; }; [ -n "$VEEG" ] && adb shell input swipe 500 1700 500 1000 250; sleep 1.5; done
  echo "NIET GEVONDEN: $1"; ziet; adb exec-out screencap -p > $S/mis-$n.png; MIS="$MIS [$1]"; return 1; }
zie() { for i in $(seq 1 ${2:-10}); do boom; [ -n "$(plek "$1")" ] && return 0; sleep 1.5; done; echo "NIET GEZIEN: $1"; ziet; MIS="$MIS [zie $1]"; return 1; }
terug() { adb shell input keyevent BACK; sleep 1.5; }
speelt() { adb shell dumpsys audio | grep -A60 'players:' | grep "u/pid:$U/" | grep -c 'state:started'; }
start() { adb shell am start -W -n $P/com.maluku.luku.MainActivity | grep -E "TotalTime|Error"; sleep 7; }

adb root; sleep 3; adb wait-for-device; adb shell settings put global hide_error_dialogs 1
adb install -r /tmp/luku.apk || exit 1
adb shell settings put secure immersive_mode_confirmations confirmed
# Geen echt internet: alleen de nep-aanbieder op deze computer
adb shell "iptables -A OUTPUT -o lo -j ACCEPT; iptables -A OUTPUT -d 10.0.2.2 -j ACCEPT; iptables -A OUTPUT -p tcp -j REJECT; iptables -A OUTPUT -p udp -j REJECT; ip6tables -A OUTPUT ! -o lo -j REJECT" 2>&1 | head -3
sleep 15; adb logcat -G 16M; adb logcat -c
U=$(adb shell stat -c %u /data/data/$P); D=/data/data/$P/shared_prefs
python3 - <<'Y'
import json,urllib.request,html
b='http://10.0.2.2:8811/ok'; L='http://127.0.0.1:8811/ok'
a=[{'transportUrl':f'{b}/{n}/manifest.json','manifest':json.load(urllib.request.urlopen(f'{L}/{n}/manifest.json'))} for n in ('cinemeta','tor','subs')]
e=lambda x: html.escape(json.dumps(x),quote=True)
open('/tmp/luku.xml','w').write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><boolean name=\"guest\" value=\"true\" /><string name=\"partyName\">Geheimenaam</string><string name=\"addonCache\">{e(a)}</string></map>\n")
Y
adb shell mkdir -p $D; adb push /tmp/luku.xml $D/luku.xml >/dev/null; adb shell "chown -R $U:$U $D; chmod 771 $D; chmod 660 $D/luku.xml; restorecon -R /data/data/$P"

start; zie "Bekijk details"; foto home
tik "Zoeken"; zie "Qfilm 1"; foto zoeken
tik "Kalender"; foto kalender; tik "Samen"; zie "Jouw naam"; foto samen
tik "Profiel"; VEEG=1 tik "🩺  Test alles"; sleep 5; adb shell input swipe 500 1700 500 700 250; sleep 1; foto testalles
VEEG=1 tik "📒  Foutenboekje"; sleep 1; VEEG=1 tik "📱  Toon als QR-code" && { zie "QR-code" 5; foto qr; terug; }; adb shell input swipe 500 1700 500 900 250; sleep 1; foto foutenboekje; VEEG=1 tik "📋  Boekje kopiëren"; zie "Gekopieerd*" 4 || true
tik "Zoeken"; tik "Qfilm 1*"; zie "Afspelen"; foto film; tik "Afspelen"; sleep 3; foto bronnen
VEEG=1 tik "720p*"; VEEG=1 tik "Qweg*"; zie "Andere bron kiezen" 20; foto kapotte-bron
tik "Andere bron kiezen"; tik "1080p*"; tik "Qbestand*"; sleep 9; foto speler
[ "$(speelt)" -ge 1 ] || { echo "GEEN GELUID TIJDENS DE FILM"; MIS="$MIS [film speelt niet]"; }
adb shell input keyevent HOME; sleep 5; [ "$(speelt)" = 0 ] || { echo "SPEELT DOOR OP DE ACHTERGROND"; MIS="$MIS [geluid op achtergrond]"; }
start; foto terug-in-speler; for i in 1 2 3; do boom; [ -n "$(plek "NepTor")" ] && break; terug; done; foto na-terug
# Weg tijdens het laden: mag niet op de achtergrond met geluid beginnen
VEEG=1 tik "Qbestand*" && { adb shell input keyevent HOME; sleep 9; [ "$(speelt)" = 0 ] || MIS="$MIS [begint op achtergrond]"; start; foto weg-tijdens-laden; }
echo "=== aapje op telefoon"; adb shell monkey -p $P --pct-syskeys 0 --pct-anyevent 0 --throttle 40 -s 11 -v 5000 | tail -3; foto aap-telefoon
echo "=== aapje op tv-formaat (pijltjes)"; adb shell am force-stop $P; adb shell wm size 1920x1080; adb shell wm density 320; start; foto tv
adb shell monkey -p $P --pct-syskeys 0 --pct-anyevent 0 --pct-nav 45 --pct-majornav 25 --throttle 40 -s 22 -v 5000 | tail -3; foto aap-tv
adb logcat -d > $S/logcat.txt; adb pull -q /data/data/$P/files/foutenboekje.txt $S/foutenboekje.txt >/dev/null 2>&1
echo "=== foutenboekje op de telefoon"; cut -f1,3 $S/foutenboekje.txt | head -30
grep -qiE "NEPGEHEIM|10\.0\.2\.2|Geheimenaam|Q[a-z]{3,}" $S/foutenboekje.txt && { echo "GEHEIM IN HET BOEKJE"; MIS="$MIS [geheim in boekje]"; }
grep -E -A25 "FATAL EXCEPTION|ANR in $P|Fatal signal" $S/logcat.txt | grep -E "$P|maluku|FATAL|ANR|Fatal|Exception|Error|Caused" | head -60
grep -qE "FATAL EXCEPTION|ANR in $P" $S/logcat.txt && MIS="$MIS [CRASH]"
gzip -f $S/logcat.txt
[ -n "$MIS" ] && { echo "NIET GOED:$MIS" | tee /tmp/uitslag; exit 1; }
echo "TELEFOON EN TV: ALLES GOED"
