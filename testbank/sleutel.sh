#!/usr/bin/env bash
# De installatiesleutel van de Android-app. De sleutel zelf staat alleen in GitHub Secrets en op de Mac van Maluku.
#   sleutel.sh controle            past de sleutel uit de kluis? (laat niets achter)
#   sleutel.sh klaarzetten BESTAND hetzelfde, en zet hem klaar voor de bouw
#   sleutel.sh apk APP.apk         is deze app met de echte sleutel gemaakt?
#   sleutel.sh proef               maakt een wegwerpsleutel voor de testrobot
set -euo pipefail
umask 077
export LC_ALL=C

# SHA-256 van het certificaat. Niet geheim: hij staat ook in elke app.
AFDRUK=10c4812cb30af49636c68db132d8f51522d905088d2fe8ab4d8081efa4dfdaba
ALIAS=teyfeyluku

stop() { echo "SLEUTEL FOUT: $1" >&2; exit 1; }
plat() { tr -d ':[:space:]' | tr 'A-F' 'a-f'; }

klaarzetten() {
  local uit=$1 gezien
  [ -n "${TEYFEYLUKU_KEYSTORE_B64:-}" ] || stop "TEYFEYLUKU_KEYSTORE_B64 is leeg of bestaat niet in GitHub Secrets."
  [ -n "${TEYFEYLUKU_KEYSTORE_PASSWORD:-}" ] || stop "TEYFEYLUKU_KEYSTORE_PASSWORD is leeg of bestaat niet in GitHub Secrets."
  printf %s "$TEYFEYLUKU_KEYSTORE_B64" | base64 -d > "$uit" 2>/dev/null || { rm -f "$uit"; stop "De sleutel is niet goed geplakt."; }
  gezien=$(keytool -J-Duser.language=en -list -v -keystore "$uit" -storetype PKCS12 -alias "$ALIAS" \
    -storepass:env TEYFEYLUKU_KEYSTORE_PASSWORD 2>/dev/null | sed -n 's/^[[:space:]]*SHA256:[[:space:]]*//p' | head -1 | plat) || true
  [ -n "$gezien" ] || { rm -f "$uit"; stop "De sleutel gaat niet open. Sleutel en wachtwoord passen niet bij elkaar, of een van de twee is half geplakt."; }
  [ "$gezien" = "$AFDRUK" ] || { rm -f "$uit"; stop "Dit is een andere sleutel dan we hebben afgesproken."; }
  echo "Sleutel en wachtwoord passen, en het is de goede sleutel."
}

case "${1:-}" in
  controle)
    map=$(mktemp -d); trap 'rm -rf "$map"' EXIT
    klaarzetten "$map/s.keystore" ;;
  klaarzetten)
    klaarzetten "${2:?bestand ontbreekt}" ;;
  apk)
    apk=${2:?app ontbreekt}
    [ -s "$apk" ] || stop "De app $apk is er niet."
    signer=$(command -v apksigner || ls -d "${ANDROID_HOME:-/geen}"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1) || true
    [ -n "$signer" ] || stop "Het programma apksigner is er niet."
    uitvoer=$("$signer" verify --print-certs "$apk" 2>/dev/null) || stop "De app heeft geen geldige handtekening."
    # Elke handtekening in de app moet van onze sleutel zijn
    gezien=$(printf '%s\n' "$uitvoer" | sed -n 's/.*certificate SHA-256 digest:[[:space:]]*//p' | sort -u)
    [ "$gezien" = "$AFDRUK" ] || stop "De app is niet met de goede sleutel gemaakt."
    echo "De app is met de goede sleutel gemaakt." ;;
  proef)
    map=$(mktemp -d)
    keytool -genkeypair -keystore "$map/proef.keystore" -storetype PKCS12 -alias "$ALIAS" -keyalg RSA -keysize 2048 \
      -validity 30 -dname "CN=Proef" -storepass proefproef -keypass proefproef >/dev/null 2>&1 || stop "De wegwerpsleutel maken is mislukt."
    echo "export TEYFEYLUKU_KEYSTORE_FILE='$map/proef.keystore' TEYFEYLUKU_KEYSTORE_PASSWORD=proefproef" ;;
  *) echo "gebruik: sleutel.sh controle | klaarzetten BESTAND | apk APP | proef" >&2; exit 2 ;;
esac
