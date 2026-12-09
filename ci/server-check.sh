#!/bin/bash
# uso: server-check.sh <dir-server>  -> esce 1 se nel log ci sono eccezioni del plugin o errori di avvio
cd "$1"; L=logs/latest.log; bad=0
grep -q 'Enabling BlockMania' $L || { echo "KO: BlockMania non abilitato"; bad=1; }
if grep -nE 'Exception|Could not pass event|Error occurred while enabling|Disabling BlockMania|\[BlockMania\].*(ERROR|SEVERE)' $L | grep -v 'Ignoring unknown' ; then bad=1; fi
[ $bad = 0 ] && echo "OK: nessuna eccezione nel log server"
exit $bad
