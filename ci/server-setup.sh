#!/bin/bash
# uso: server-setup.sh <dir-server> <jar-plugin> [nome-player]   -> prepara Paper 1.21.8 offline-mode su 25565
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
SRV=$1; JAR=$2; PLAYER=${3:-Tester}; MC=1.21.8
mkdir -p "$SRV/plugins"; cd "$SRV"
API=https://fill.papermc.io/v3/projects/paper/versions/$MC/builds/latest
curl -fsSL -A "blockmania-ci (github actions)" "$API" -o build.json
URL=$(jq -r '.downloads["server:default"].url' build.json)
echo "Paper: $(jq -c '{id,channel}' build.json) $URL"
curl -fsSL -A "blockmania-ci (github actions)" "$URL" -o paper.jar
echo "eula=true" > eula.txt
cat > server.properties <<P
online-mode=false
server-port=25565
server-ip=127.0.0.1
level-type=minecraft\:flat
generate-structures=false
spawn-protection=0
gamemode=creative
force-gamemode=true
difficulty=peaceful
view-distance=4
simulation-distance=4
spawn-monsters=false
spawn-animals=false
motd=blockmania-ci
enable-command-block=true
P
cp "$JAR" plugins/BlockMania.jar
mkdir -p plugins/BlockMania; { unzip -p "$JAR" config.yml | grep -m1 "^config-version"; cat "$HERE/server-config.yml"; } > plugins/BlockMania/config.yml
# op offline (uuid = md5("OfflinePlayer:nome") con bit di versione 3)
python3 - "$PLAYER" <<'PY' > ops.json
import hashlib, json, sys
n = sys.argv[1]
h = bytearray(hashlib.md5(("OfflinePlayer:" + n).encode()).digest())
h[6] = (h[6] & 0x0f) | 0x30; h[8] = (h[8] & 0x3f) | 0x80
x = h.hex(); u = f"{x[:8]}-{x[8:12]}-{x[12:16]}-{x[16:20]}-{x[20:]}"
print(json.dumps([{"uuid": u, "name": n, "level": 4, "bypassesPlayerLimit": True}]))
PY
# CI profilo: VIP permanente + rank speciali di esempio per il Tester (SEED_RANKS = lista rank separati da virgola, vuoto = nessuno)
python3 - "$PLAYER" "${SEED_RANKS:-partner}" > plugins/BlockMania/special-ranks.yml <<'PY'
import hashlib, sys
n, rk = sys.argv[1], [r for r in sys.argv[2].split(',') if r]
h = bytearray(hashlib.md5(("OfflinePlayer:" + n).encode()).digest())
h[6] = (h[6] & 0x0f) | 0x30; h[8] = (h[8] & 0x3f) | 0x80
x = h.hex(); u = f"{x[:8]}-{x[8:12]}-{x[12:16]}-{x[16:20]}-{x[20:]}"
print("vip:\n  %s: 0" % u); print("ranks:\n  %s:" % u)
for r in rk: print("    %s: 0" % r)
PY
