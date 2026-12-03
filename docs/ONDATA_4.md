# ONDATA 4 — correzioni di Dennis dopo test 1.86.0 (03/12/2026). Valgono per TUTTE le GUI/popup (docs/REGOLE_GUI.md). In piu: ovunque un'icona sia troppo grande o sproporzionata rispetto al contenitore, va ridisegnata/ridotta; niente lore inutile ovunque.
Regole agenti: italiano, NON compilabile in locale (rileggi la sintassi), NO commit/push (li fa Paolo), tocca solo i file assegnati. Pack /home/claude/maniablock5 (ramo ondata-4). Grafiche: ridisegna pixel per pixel (mai scalare), anteprime PNG in docs/proposte/ondata4_<nome>_*.png, doc glifi in docs/ONDATA4_<nome>.md, asset gia installati in assets/ con NOMI NUOVI senza rompere i vecchi.
## Elenco
1 PEX sopra la testa: SOLO il nome del grado (pillola pex_n), niente logo+nome.
2 BOSSBAR staff: icone ridisegnate piu piccole (ora troppo grandi: quelle riscalate dal font vengono sballate; disegnale nativamente piccole e nitide). Layout: TICKET e TASK dentro lo STESSO background; PLAYER e STAFF online nello stesso background; NOTIFICHE per ultima (background proprio).
3 STAFFBOARD: alcune icone sono troppo grandi/sproporzionate rispetto al contenitore (resoconto pag3 e altre): ridisegna/riduci. La staffboard deve aprirsi SEMPRE dalla pagina 1.
4 TURNI GUI:
 - icone verdi (+, blocco ecc.) non piacciono: ridisegnale dentro lo slot, piu "cariche" e che non stonino.
 - pulsanti a destra: togliere lo sfondo che li contiene; piu larghi e carini, in armonia con tutta la GUI.
 - il + NON deve sparire quando ti iscrivi: i + restano negli slot liberi della fascia.
 - 2 sezioni: ESTERNO (tutto cio che e fuori da Minecraft: assistenza Discord, Forum ecc.) e INTERNO (dentro il gioco: task, ticket ecc.), con descrizione che spiega a cosa servono.
 - l'orario non va nella parte bassa del riquadro: centrato (o alternativa sopra).
 - a mezzanotte la GUI dei turni si resetta: tolti tutti i turni cosi si prenota il giorno dopo. Si puo prenotare il proprio turno PRIMA dell'orario ma mai dopo che e passato: nella riga dell'orario passato, al posto dei + va un altro segno ("orario passato"). A mezzanotte la GUI del giorno viene SALVATA (archivio, snapshot finale 23:59) e si ferma anche il timer di una eventuale pausa non terminata dallo staffer.
5 INFO TURNI: toglierla dalla staffboard pagina 2 e metterla come TERZA pagina dello STAFFPROFILE (staffuser). Aggiungere il totale ORE di sempre oltre a 7 e 30 giorni. Nuovo popup ARCHIVIO: item con nome = data, lore con info generali del giorno, click apre la GUI turni di quel giorno (sola lettura, snapshot 23:59 prima del reset).
6 STAFFBOARD pag3: resoconto icone troppo grandi (riduci di poco, e ovunque simile). ANDAMENTO: il popup ha il tasto indietro invisibile, nessuna scritta sopra, il tasto per chiuderlo deve essere come nei popup di conferma: sistemare.
7 Mini descrizione in lore di cosa fa ogni voce di tutte e 3 le pagine staffboard (es. RESOCONTO: vede tutte le azioni dello staff tipo give ecc.).
8 RESOCONTO: le descrizioni sono in inglese tecnico (RULES REMOVE 1.1, give ball...): scrivere in italiano esattamente cio che e stato fatto.
9 Testa nella staffboard: un solo comando, "clicca per aprire il profilo" (togli GRADO E DISCIPLINA).
10 Testa userprofile e staffprofile: i due comandi (aprire l'altro profilo / cambia nick) devono essere GLI STESSI in entrambi (stessi click sinistro/destro) e la lore uguale: riga clic in alto e Q sotto, entrambi uguali.
11 USERPROFILE pag1: il riquadro a destra (6 icone) deve essere allineato coi riquadri dei gradi, non piu in alto; ripristina la STAMINA al posto delle 2 celle neutre in basso (scadenza/stato): togli quelle celle.
12 STAFFPROFILE pag1: ho sbagliato a alzare i tasti a destra: ripristina com'era. Il gruppo da alzare leggermente e SOLO quello di INFO STAFFER / TASK / TICKET ecc. della pagina 2 (staffprofile pg2, U+E143), perche e attaccato alle tacche warn.
13 STAFFPROFILE sezione task: gli item sono tutti uguali anche per azioni diverse: icone distinte per ogni tipo di azione.
14 Lore INFO inutili (comandi per cronologia ecc. in bottoni dove non servono): togliere ovunque.
15 Popup: alcuni hanno lo sfondo sotto schiarito e fatto male (la staffboard e scurito, va bene): cercare TUTTI i casi nel plugin e sistemare come nel profilo utente. Da SR ADMIN in su nello staffprofile pag1 manca il riquadro del grado (non disegnato): disegnalo (sr admin, co-founder, founder).
16 REGOLE: eliminare con un click normale (non Q).
