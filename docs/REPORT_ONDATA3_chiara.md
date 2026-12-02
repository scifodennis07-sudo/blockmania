# Report ondata 3 - Chiara4 (punti 2 codice, 5, 6, 11)
Non compilato (nessuna build locale): sintassi riletta (parentesi bilanciate). Nessun commit. Il lavoro "parziale" della collega era
gia' nei commit WIP (working tree pulito): ho ripreso da li'. Doc di Davide `maniablock5/docs/ONDATA3_davide.md` NON presente.

## Punto 2 (codice) - StaffProfileGui
- Tasto con la testa piccola (S_USER) gia' tolto nel WIP; verificato: click sulla testa GRANDE = profilo utente, Q = cambio nick (solo admin).
- Spostare piu' in alto il gruppo di icone (INFO STAFFER / TASK...) e' solo grafica dello sfondo (gli slot sono invisibili sulla griglia 18 px):
  DA COLLEGARE con il doc di Davide.

## Punto 5 - StaffProfileGui
- Il pulsante "carriera staff" delle task ora si chiama "task" (tasksItem); nessun'altra occorrenza del vecchio nome.

## Punto 6 - UserProfileGui / UserPage1Glyphs
- Logica gia' pronta e spenta (UNIFIED = UserPage1Glyphs.READY): pagina 1 unica identica allo staffprofile (grado PLAYER/VIP al posto del
  grado staff, pezzetti dei rank youtuber/streamer/booster/partner al posto dei ruoli, pannello 3x2 con resetta/cronologia/pexa e
  aggiungi vip/modifica vip/rank speciali, N/2 con i glifi dello staffprofile), la seconda GUI (sei bottoni) esclusa. Funziona anche offline.
- DA COLLEGARE: UserPage1Glyphs (BG, GRADE_FONT, RANK1_FONT, RANK2_FONT, avanzamenti reali, spans) e READY = true quando Davide consegna il doc.
  Finche' READY e' false il profilo utente resta come prima (3 pagine).

## Punto 11 - popup in stile conferma
- UserProfilePowers.choose(...): popup di scelta in stile conferma (pannello E20A, nessun item vanilla, titolo della GUI sotto scurito,
  ESC/chiusura = riapre, doppio click bloccato dal flag `fired`, Q per le scelte di eliminazione).
- Usato per RESETTA (player/sanzioni), MODIFICA VIP (cambia/togli) e, nuovo in questo giro, la scelta del rank (youtuber...).
- Completato il punto lasciato a meta' (marcatore "XX" in UserProfileGui.ranksMenu): scelta del rank con choose(); se resta un solo rank
  possibile salta il popup; ANNULLA torna al menu rank speciali.
- DA COLLEGARE (doc Davide): pannello a 3-4 pulsanti-icona (CRONOLOGIA: movimenti/sanzioni/acquisti; RANK SPECIALI: aggiungi/cambia/togli;
  scelta rank con 3-4 rank). Finche' CHOICE_PANEL_MANY e' null questi ricadono sul vecchio openCommands, che per i comandi senza
  sfondo disegnato usa ancora item vanilla (UserProfilePowers.fallbackMaterial: libro, carta, TNT...) e sfondo vuoto.
- Altri item vanilla trovati (non toccati, servono texture): UserProfileHistory.entryItem (tinture/carta nella lista sanzioni),
  StaffProfileGui BARRIER/PAPER nelle righe dei popup lista; UserProfilePowers.fallbackMaterial (sopra).
- Le GUI di Rewards/Upgrades/Mines usano openCommands con trii disegnati (sfondo ok); RulesGui non e' mia.
