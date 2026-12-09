#!/bin/bash
# uso: publish.sh <cartella> <nome>  -> copia in ramo ci-out del repo corrente: run-<id>/<nome> (serve a chi non puo' scaricare gli artifact)
set -e
D=$(mktemp -d); cd "$D"
git init -q; git remote add o "https://x-access-token:${GH_TOKEN}@github.com/${REPO}.git"
git config user.email ci@example.com; git config user.name ci
git fetch -q o ci-out 2>/dev/null && git checkout -q -b ci-out FETCH_HEAD || git checkout -q --orphan ci-out
SRC=$(realpath "$OLDPWD/$1" 2>/dev/null || realpath "$1")
mkdir -p "run-${RUN}/$2"; cp -r "$SRC"/. "run-${RUN}/$2/"
rm -rf "run-${RUN}/$2"/server-logs/*.gz "run-${RUN}/$2"/client-cmd.txt
git add -A; git commit -qm "ci-out run ${RUN} $2"
for i in 1 2 3 4 5; do git push -q o HEAD:ci-out && exit 0; git pull -q --rebase o ci-out; done
exit 1
