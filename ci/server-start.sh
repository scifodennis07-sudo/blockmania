#!/bin/bash
# uso: server-start.sh <dir-server>  -> avvia in background e attende "Done"
set -euo pipefail
cd "$1"
rm -f in.fifo; mkfifo in.fifo
( tail -f in.fifo | java -Xmx1536M -Dcom.mojang.eula.agree=true -jar paper.jar --nogui > console.log 2>&1 ) &
for i in $(seq 1 180); do
  grep -q 'Done (' console.log 2>/dev/null && { echo "server pronto dopo ${i}s"; exit 0; }
  sleep 1
done
echo "server NON partito"; tail -50 console.log; exit 1
