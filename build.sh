#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
# Compila MG4 Launcher (SWI68) senza Gradle: aapt2 -> javac -> D8 -> firma (v1+v2).
# Uso: ./build.sh            (versione da version.properties)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
T="$ROOT/tools"
APP="$ROOT/app"
OUT="$ROOT/build"
ANDROID_JAR="$T/android.jar"
KEYSTORE="${KEYSTORE:-$ROOT/keys/platform.p12}"
# La chiave comune delle app MG4 NON sta nel repository (vedi .gitignore): sta solo nell'Occorrente.
# Se manca ci si ferma subito. Mai generarne una nuova: le auto non aggiornerebbero più l'app.
if [ ! -f "$KEYSTORE" ]; then
  echo "ERRORE: manca la chiave di firma $KEYSTORE"
  echo "        Copiala da ProgettiMG4/Launcher/SWI68/Occorrente/segreti/platform.p12 in keys/platform.p12."
  echo "        Deve avere SHA-256 aba9e0b85fc8a87c50d0d37df6dd18eebbabd0764273337f435b99b783f7c18c."
  echo "        Non generarne una nuova: con una firma diversa l'app non si aggiorna più sulle auto."
  exit 1
fi
KEY_PASS="${KEY_PASS:-android}"
KEY_ALIAS="${KEY_ALIAS:-platform}"

source "$ROOT/version.properties"   # VERSION_CODE, VERSION_NAME
OUT_NAME="MG4Launcher-$VERSION_NAME.apk"

# --- strumenti esterni (esclusi da git): se mancano li scarico dalle fonti ufficiali Google ---
# Versioni fissate e hash SHA-256 controllati. D8 8.5.35 è la versione usata per gli APK già pubblicati.
PLATFORM_URL="https://dl.google.com/android/repository/platform-28_r06.zip"
PLATFORM_SHA256="8452dbbf9668a428abb243c4f02a943b7aa83af3cca627629a15c4c09f28e7bd"
ANDROID_JAR_SHA256="d20853d289a5161d9cf1c1268d7923076487d4fa68c970b0733e2d5a0ccfc3c5"
R8_VERSION="8.5.35"
R8_URL="https://dl.google.com/dl/android/maven2/com/android/tools/r8/$R8_VERSION/r8-$R8_VERSION.jar"
R8_SHA256="4733945987ee0a840fafc34080b135259e01678412e07212b23f706334290294"
# libreria di firma (serve solo se d8.jar non la contiene già)
APKSIG_VERSION="8.5.2"
APKSIG_URL="https://dl.google.com/dl/android/maven2/com/android/tools/build/apksig/$APKSIG_VERSION/apksig-$APKSIG_VERSION.jar"
APKSIG_SHA256="c4f6fdf2148490296f422a7eb37647ea11d1c3b02f1f2349c33ce257f3c29b1f"

manca_strumento() {  # $1 = file da allegare, $2 = descrizione
  echo
  echo "ERRORE: non riesco a procurarmi tools/$1."
  echo "  Allega il file tools/$1 ($2) e rilancia ./build.sh."
  exit 1
}

hash_ok() {  # $1 = file, $2 = sha256 atteso
  [ "$(sha256sum "$1" | cut -d' ' -f1)" = "$2" ]
}

TMP_DL="$(mktemp -d)"
trap 'rm -rf "$TMP_DL"' EXIT

if [ ! -f "$T/android.jar" ]; then
  echo "==> tools/android.jar mancante: scarico la piattaforma Android API 28 (platform-28_r06)"
  if curl -fsSL --retry 3 -o "$TMP_DL/platform.zip" "$PLATFORM_URL" \
     && hash_ok "$TMP_DL/platform.zip" "$PLATFORM_SHA256" \
     && unzip -q -o "$TMP_DL/platform.zip" android-9/android.jar -d "$TMP_DL" \
     && hash_ok "$TMP_DL/android-9/android.jar" "$ANDROID_JAR_SHA256"; then
    mv "$TMP_DL/android-9/android.jar" "$T/android.jar"
    echo "    android.jar scaricato e verificato"
  else
    manca_strumento "android.jar" "android.jar della piattaforma Android API 28, dall'Android SDK"
  fi
fi

if [ ! -f "$T/d8.jar" ]; then
  echo "==> tools/d8.jar mancante: scarico R8/D8 $R8_VERSION da Google Maven"
  if curl -fsSL --retry 3 -o "$TMP_DL/r8.jar" "$R8_URL" \
     && hash_ok "$TMP_DL/r8.jar" "$R8_SHA256"; then
    mv "$TMP_DL/r8.jar" "$T/d8.jar"
    echo "    d8.jar scaricato e verificato"
  else
    manca_strumento "d8.jar" "D8/R8 $R8_VERSION, com.android.tools:r8 da Google Maven"
  fi
fi

SIGN_CP="$T/d8.jar"
if ! unzip -l "$T/d8.jar" 'com/android/apksig/ApkSigner.class' >/dev/null 2>&1; then
  if [ ! -f "$T/apksig.jar" ]; then
    echo "==> tools/apksig.jar mancante: scarico apksig $APKSIG_VERSION da Google Maven"
    if curl -fsSL --retry 3 -o "$TMP_DL/apksig.jar" "$APKSIG_URL" \
       && hash_ok "$TMP_DL/apksig.jar" "$APKSIG_SHA256"; then
      mv "$TMP_DL/apksig.jar" "$T/apksig.jar"
      echo "    apksig.jar scaricato e verificato"
    else
      manca_strumento "apksig.jar" "libreria di firma com.android.tools.build:apksig da Google Maven"
    fi
  fi
  SIGN_CP="$T/d8.jar:$T/apksig.jar"
fi

rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/tools"

SRC="$APP/java"
MANIFEST="$APP/AndroidManifest.xml"
RENAME=()
# pacchetto di loghi radio integrato (app/assets/loghi)
ASSETS=()
if [ -d "$APP/assets" ]; then ASSETS=(-A "$APP/assets"); fi

# 1.0.4: MG4 Store dentro il launcher (assets/MG4Store.apk). L'APK dello Store sta in tools/ (escluso da git, come gli
# altri file di tools/); si può indicare un altro percorso con STORE_APK=... Senza Store la compilazione si ferma.
# 1.4.4 (punto 5): sempre l'ultima versione. Si legge apps.json del repository Store (voce "store": versione, file,
# dimensione, sha256) e si scarica in tools/MG4Store.apk solo se manca o è diverso; poi si controllano dimensione,
# sha256 e firma platform. Senza rete o con un controllo fallito si usa la copia in tools/ (con un avviso e la sua
# versione); senza copia ci si ferma.
STORE_RAW="https://raw.githubusercontent.com/ernestomicco2026-cell/Store/main"
STORE_APK="${STORE_APK:-$T/MG4Store.apk}"
STORE_FROM="copia in tools/"
if [ -z "${STORE_NO_UPDATE:-}" ] && [ "$STORE_APK" = "$T/MG4Store.apk" ]; then
  STORE_JSON="$TMP_DL/store-apps.json"
  if curl -fsSL --retry 2 --max-time 30 -o "$STORE_JSON" "$STORE_RAW/apps.json" 2>/dev/null; then
    STORE_META="$(python3 - "$STORE_JSON" <<'PY' || true
import json, re, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
apps = d.get("apps", d) if isinstance(d, dict) else d
e = next((a for a in apps if isinstance(a, dict) and a.get("id") == "store"), None)
if not e:
    sys.exit(1)
v, f, n, h = str(e.get("versione", "")), str(e.get("file", "")), int(e.get("dimensione", 0)), str(e.get("sha256", "")).lower()
if not re.fullmatch(r"[0-9][0-9.]*", v) or not re.fullmatch(r"apk/store/MG4Store-[0-9.]+\.apk", f) \
        or n <= 0 or not re.fullmatch(r"[0-9a-f]{64}", h):
    sys.exit(1)
print(v, f, n, h)
PY
)"
    if [ -n "$STORE_META" ]; then
      read -r ST_VER ST_FILE ST_SIZE ST_SHA <<< "$STORE_META"
      HAVE_SHA=""
      [ -f "$STORE_APK" ] && HAVE_SHA="$(sha256sum "$STORE_APK" | cut -d' ' -f1)"
      if [ "$HAVE_SHA" = "$ST_SHA" ]; then
        STORE_FROM="ultima versione ($ST_VER), già in tools/"
      else
        echo "==> MG4 Store: nel repository c'è la $ST_VER, la copia in tools/ è diversa: la scarico"
        if curl -fsSL --retry 2 --max-time 120 -o "$TMP_DL/MG4Store.apk" "$STORE_RAW/$ST_FILE" \
           && [ "$(stat -c %s "$TMP_DL/MG4Store.apk")" = "$ST_SIZE" ] \
           && [ "$(sha256sum "$TMP_DL/MG4Store.apk" | cut -d' ' -f1)" = "$ST_SHA" ]; then
          NEW_CERT="$(keytool -printcert -jarfile "$TMP_DL/MG4Store.apk" 2>/dev/null | awk '/SHA256:/ && !f {print $2; f=1}' || true)"
          OWN_CERT0="$(keytool -list -v -keystore "$KEYSTORE" -storepass "$KEY_PASS" -alias "$KEY_ALIAS" 2>/dev/null | awk '/SHA256:/ && !f {print $2; f=1}' || true)"
          if [ -n "$NEW_CERT" ] && [ "$NEW_CERT" = "$OWN_CERT0" ]; then
            mv "$TMP_DL/MG4Store.apk" "$STORE_APK"
            STORE_FROM="ultima versione ($ST_VER), scaricata adesso"
          else
            echo "ATTENZIONE: MG4 Store $ST_VER scaricato ma senza la firma platform del launcher: uso la copia in tools/."
          fi
        else
          echo "ATTENZIONE: MG4 Store $ST_VER non scaricato o dimensione/sha256 diversi da apps.json: uso la copia in tools/."
        fi
      fi
    else
      echo "ATTENZIONE: voce \"store\" di apps.json non leggibile: uso la copia di MG4 Store in tools/."
    fi
  else
    echo "ATTENZIONE: apps.json dello Store non raggiungibile (niente rete?): uso la copia di MG4 Store in tools/."
  fi
fi
if [ ! -f "$STORE_APK" ]; then
  echo "ERRORE: manca l'APK di MG4 Store ($STORE_APK) e non è stato possibile scaricarlo."
  echo "        Copia l'ultimo MG4Store-<versione>.apk dal repository Store (github.com/ernestomicco2026-cell/Store,"
  echo "        cartella apk/store/) in tools/MG4Store.apk e rilancia. Deve avere la firma platform del launcher (si controlla qui sotto)."
  exit 1
fi
# deve essere firmato con la stessa chiave platform del launcher (altrimenti non si installa in silenzio)
# (awk legge tutto l'output, senza "exit": con pipefail una pipe chiusa in anticipo fermerebbe lo script)
STORE_CERT="$(keytool -printcert -jarfile "$STORE_APK" 2>/dev/null | awk '/SHA256:/ && !f {print $2; f=1}' || true)"
OWN_CERT="$(keytool -list -v -keystore "$KEYSTORE" -storepass "$KEY_PASS" -alias "$KEY_ALIAS" 2>/dev/null | awk '/SHA256:/ && !f {print $2; f=1}' || true)"
if [ -z "$STORE_CERT" ] || [ "$STORE_CERT" != "$OWN_CERT" ]; then
  echo "ERRORE: MG4 Store ($STORE_APK) non è firmato con la chiave platform del launcher."
  exit 1
fi
mkdir -p "$OUT/assets"
rm -f "$OUT/assets/"*.apk
cp "$STORE_APK" "$OUT/assets/MG4Store.apk"
# 2.0.1 (regola comune «Licenza»): copia del file LICENSE dentro l'APK, per la voce Licenza senza internet
cp "$ROOT/LICENSE" "$OUT/assets/LICENSE"
STORE_VNAME="$("$T/aapt2" dump badging "$STORE_APK" 2>/dev/null | sed -n "1s/.*versionName='\([^']*\)'.*/\1/p" || true)"
case "$STORE_FROM" in
  copia*) echo "ATTENZIONE: MG4 Store dalla copia in tools/ (versione ${STORE_VNAME:-?}): potrebbe non essere l'ultima." ;;
esac
echo "==> MG4 Store incluso: ${STORE_VNAME:-?} · $STORE_FROM · $(stat -c %s "$STORE_APK") byte"
ASSETS+=(-A "$OUT/assets")

echo "==> risorse (aapt2)"
"$T/aapt2" compile --dir "$APP/res" -o "$OUT/res/compiled.zip"
"$T/aapt2" link \
  -I "$ANDROID_JAR" \
  --manifest "$MANIFEST" "${RENAME[@]}" "${ASSETS[@]}" \
  --min-sdk-version 26 --target-sdk-version 28 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  --java "$OUT/gen" \
  -o "$OUT/base.apk" \
  "$OUT/res/compiled.zip"

echo "==> configurazione invio log"
# 1.0.7: i log passano dal ponte Cloudflare (Worker "mg4-log-ponte"), non più da api.github.com.
# Chiave del ponte (APP_KEY): tools/log-token.txt oppure la variabile MG4_LOG_TOKEN.
# Indirizzo del ponte: tools/log-relay.txt oppure la variabile MG4_LOG_RELAY.
# Nessuno dei due è nel repository e nessuno dei due viene stampato. Diventano una classe generata in build/
# (esclusa da git), offuscata con XOR solo per non lasciarli in chiaro nell'APK.
python3 - "$T/log-token.txt" "$T/log-relay.txt" "$OUT/gen/com/mg4/launcher/svc/LogConfig.java" <<'PY'
import os, random, re, sys
src, rsrc, dst = sys.argv[1], sys.argv[2], sys.argv[3]
def leggi(path, env):
    if os.path.exists(path):
        return open(path).read().strip(), os.path.relpath(path)
    return os.environ.get(env, "").strip(), "variabile " + env
tok, fonte = leggi(src, "MG4_LOG_TOKEN")
relay, rfonte = leggi(rsrc, "MG4_LOG_RELAY")
tok = re.sub(r"[^A-Za-z0-9_\-]", "", tok)
relay = relay.rstrip("/")
if relay and not re.fullmatch(r"https://[A-Za-z0-9.\-]+(/[A-Za-z0-9._\-/]*)?", relay):
    print("    ATTENZIONE: indirizzo del ponte non valido (deve iniziare con https://): non usato.")
    relay = ""
if tok.startswith(("ghp_", "github_pat_", "gho_", "ghs_")):
    print("    ERRORE: tools/log-token.txt contiene un token GitHub, non la chiave del ponte. Mai più token GitHub nell'APK.")
    sys.exit(1)
def enc(txt):
    key = [random.randrange(1, 255) for _ in txt] or [0]
    return [ord(ch) ^ key[i] for i, ch in enumerate(txt)], key[:len(txt)]
ta, tb = enc(tok)
ra, rb = enc(relay)
os.makedirs(os.path.dirname(dst), exist_ok=True)
j = lambda v: ",".join(map(str, v))
open(dst, "w").write(
    "package com.mg4.launcher.svc;\n\n/** Generato da build.sh: non modificare, non salvare in git. */\n"
    "final class LogConfig {\n    private LogConfig() {}\n"
    "    private static final int[] A = {%s};\n    private static final int[] B = {%s};\n"
    "    private static final int[] C = {%s};\n    private static final int[] D = {%s};\n"
    "    private static String dec(int[] x, int[] y) {\n        char[] c = new char[x.length];\n"
    "        for (int i = 0; i < x.length; i++) c[i] = (char) (x[i] ^ y[i]);\n        return new String(c);\n    }\n"
    "    /** Chiave del ponte dei log (APP_KEY). */\n    static String token() {\n        return dec(A, B);\n    }\n"
    "    /** Indirizzo base del ponte dei log (https://…), senza / finale. */\n    static String relay() {\n        return dec(C, D);\n    }\n}\n"
    % (j(ta), j(tb), j(ra), j(rb)))
print("    chiave del ponte: " + ("presente (da %s)" % fonte if tok else "ASSENTE"))
print("    indirizzo del ponte: " + ("presente (da %s)" % rfonte if relay else "ASSENTE"))
if not tok or not relay:
    print("    Compilo lo stesso, ma questo APK NON invierà i log.")
PY

echo "==> java (javac, bytecode 8)"
find "$SRC" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
# API Java 8 dal JDK (lambda), API Android da android.jar
if ! javac -nowarn -encoding UTF-8 --release 8 -classpath "$ANDROID_JAR" \
     -d "$OUT/classes" @"$OUT/sources.txt" > "$OUT/javac.log" 2>&1; then
  grep -v 'Picked up JAVA_TOOL_OPTIONS' "$OUT/javac.log"
  rm -f "$OUT/gen/com/mg4/launcher/svc/LogConfig.java"
  echo "compilazione fallita"; exit 1
fi
rm -f "$OUT/gen/com/mg4/launcher/svc/LogConfig.java"   # non lascio in giro il sorgente col token
grep -v -E '^(Picked up JAVA_TOOL_OPTIONS|Note: )' "$OUT/javac.log" || true

echo "==> dex (D8)"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
java -cp "$T/d8.jar" com.android.tools.r8.D8 --release --min-api 26 \
  --lib "$ANDROID_JAR" --output "$OUT/dex" @"$OUT/classes.txt" 2>&1 | grep -v 'Picked up JAVA_TOOL_OPTIONS' || true
test -f "$OUT/dex/classes.dex" || { echo "D8 fallito"; exit 1; }

echo "==> pacchetto"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q -X "$OUT/unsigned.apk" classes*.dex)

echo "==> firma"
javac -nowarn -d "$OUT/tools" -cp "$SIGN_CP" "$T/src/Sign.java" 2>&1 | grep -v 'Picked up' || true
java -cp "$OUT/tools:$SIGN_CP" Sign "$KEYSTORE" "$KEY_PASS" "$KEY_ALIAS" \
  "$OUT/unsigned.apk" "$OUT/$OUT_NAME" 2>&1 | grep -v 'Picked up' || true
test -f "$OUT/$OUT_NAME"
ls -la "$OUT/$OUT_NAME"

# 1.4.1 (punto 10b): sha256 dell'APK. Si scrive accanto all'APK e, se releases/latest.json indica un APK che c'è in
# releases/, il suo sha256 si mette (o si corregge) in latest.json: il launcher rifiuta un aggiornamento senza sha256
sha256sum "$OUT/$OUT_NAME" | cut -d' ' -f1 > "$OUT/$OUT_NAME.sha256"
echo "sha256: $(cat "$OUT/$OUT_NAME.sha256")"
python3 - "$ROOT/releases/latest.json" "$ROOT" <<'PY'
import hashlib, json, os, sys
p, root = sys.argv[1], sys.argv[2]
if not os.path.isfile(p):
    sys.exit(0)
d = json.load(open(p, encoding="utf-8"))
apk = os.path.join(root, d.get("apk", ""))
if not d.get("apk") or not os.path.isfile(apk):
    print("latest.json: APK indicato non trovato, sha256 non aggiornato")
    sys.exit(0)
h = hashlib.sha256(open(apk, "rb").read()).hexdigest()
if d.get("sha256") != h:
    d["sha256"] = h
    json.dump(d, open(p, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    open(p, "a").write("\n")
    print("latest.json: sha256 aggiornato per " + d["apk"])
else:
    print("latest.json: sha256 già giusto")
PY
