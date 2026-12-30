package it.blockmania;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * DESCRIZIONI DEI PULSANTI (2.0.5): ogni pulsante di ogni GUI/popup ha nel tooltip, oltre al nome, una mini descrizione di cosa fa
 * (1-2 righe corte). I testi stanno TUTTI qui, con il default nel codice: le funzioni pane()/bind() delle GUI chiamano
 * {@link #complete} e il tooltip si completa da solo, quindi un pulsante nuovo non resta mai senza descrizione.
 *
 * Due chiavi: l'ETICHETTA (il nome del pulsante senza colori, minuscolo: "indietro", "pagina successiva") oppure l'ID del tasto nei
 * popup ("m10", "ok", "num"). L'ID vince sull'etichetta. Una descrizione = una frase corta in italiano, niente riferimenti a tasti.
 * Il controllo automatico (MessageTextCheck) fallisce se un'etichetta scritta nel codice senza lore non e' qui.
 */
public final class ButtonTexts {

    /** etichetta (minuscola, senza colori) -> descrizione */
    static final Map<String, String> BY_LABEL = new LinkedHashMap<>();
    /** id del tasto nei popup -> descrizione */
    static final Map<String, String> BY_ID = new LinkedHashMap<>();
    /** etichette di voci che NON sono pulsanti (segnaposto, righe di elenco): niente descrizione richiesta */
    static final java.util.Set<String> NOT_BUTTONS = new java.util.HashSet<>();

    private static void l(String label, String desc) {
        BY_LABEL.put(label, desc);
    }

    private static void id(String id, String desc) {
        BY_ID.put(id, desc);
    }

    static {
        // ---- navigazione (uguali in tutte le GUI)
        l("chiudi", "Chiude questa finestra.");
        l("indietro", "Torna alla schermata di prima.");
        l("pagina precedente", "Mostra la pagina prima di questa.");
        l("pagina successiva", "Mostra la pagina dopo questa.");
        l("precedente", "Mostra la scelta prima di questa.");
        l("successivo", "Mostra la scelta dopo questa.");
        l("blocco precedente", "Mostra il blocco prima di questo.");
        l("blocco successivo", "Mostra il blocco dopo questo.");
        l("variante precedente", "Mostra la variante prima di questa.");
        l("variante successiva", "Mostra la variante dopo questa.");
        l("grado precedente", "Sceglie il grado sotto a questo.");
        l("grado successivo", "Sceglie il grado sopra a questo.");
        l("rank precedenti", "Mostra i rank che vengono prima.");
        l("rank successivi", "Mostra i rank che vengono dopo.");
        l("togli vip", "Toglie il VIP al player (poi chiede la conferma).");
        l("informazioni", "Spiega cosa puoi fare in questa schermata.");
        l("info", "Spiega cosa puoi fare in questa schermata.");
        l("info turni", "Spiega come funzionano i turni.");
        l("info staffer", "Mostra i dati di questo staffer.");
        l("filtra per", "Cambia quali voci vedi nella lista.");
        l("filtro", "Mostra la sezione scelta e permette di cambiarla.");
        l("conferma", "Conferma: l'azione viene eseguita subito.");
        l("annulla", "Annulla e lascia tutto com'era.");
        l("salva", "Salva le modifiche fatte.");
        l("invia", "Invia il messaggio scritto.");
        l("fatto", "Segna l'ordine come completato.");
        l("continua", "Chiude questa finestra: l'incarico resta tuo.");
        l("disdici", "Lasci l'incarico: l'ordine torna libero.");
        l("cestino", "Mostra le task eliminate.");
        l("elimina", "Elimina questa voce.");

        // ---- popup comandi / profilo
        l("aggiungi", "Aggiunge la quantità scelta al player.");
        l("rimuovi", "Toglie la quantità scelta al player.");
        l("imposta", "Imposta il valore esatto scelto.");
        l("maxa", "Porta il valore al massimo possibile.");
        l("infinito", "Rende il valore infinito per questo player.");
        l("sblocca", "Salta l'attesa: il player può ritirare subito.");
        l("azzera", "Riporta tutto a zero per questo player.");
        l("dai livello", "Dà un livello al player.");
        l("togli livello", "Toglie un livello al player.");
        l("dai", "Consegna al player la quantità scelta.");
        l("prendi", "Prende la quantità scelta e la mette nel tuo inventario.");
        l("cronologia", "Apre la lista delle azioni già fatte.");
        l("duplicati", "Apre la lista di tutti i duplicati in circolazione.");
        l("oggetti tolti", "Apre la lista degli oggetti confiscati, sequestrati o eliminati dallo staff.");
        l("cerca", "Cerca nel server tutti gli oggetti dell'elenco e dice chi li ha e dove.");
        l("trovati", "Mostra gli oggetti già ritrovati o confiscati, oppure torna all'elenco da cercare.");
        l("resetta", "Azzera dati del player: scegli cosa.");
        l("reset player", "Azzera tutto del player tranne le sanzioni.");
        l("reset sanzioni", "Azzera mute, ban, warn e cronologia.");
        l("reset miniere", "Toglie al player tutte le miniere.");
        l("reset potenziamenti", "Riporta a zero i potenziamenti del player.");
        l("reset movimenti", "Cancella la lista dei movimenti del player.");
        l("reset sanzioni storico", "Cancella la lista delle sanzioni del player.");
        l("reset acquisti", "Cancella la lista degli acquisti del player.");
        l("movimenti", "Mostra gli spostamenti di soldi del player.");
        l("sanzioni", "Mostra le sanzioni ricevute dal player.");
        l("acquisti", "Mostra gli acquisti fatti dal player.");
        l("pexa staff", "Promuove un player a un grado dello staff.");
        l("aggiungi vip", "Dà un grado VIP al player.");
        l("modifica vip", "Cambia grado o giorni del VIP, oppure lo toglie.");
        l("rimuovi vip", "Toglie il VIP al player.");
        l("rank speciali", "Aggiunge, cambia o toglie i rank speciali.");
        l("+ giorni", "Aumenta i giorni di durata del VIP.");
        l("- giorni", "Diminuisce i giorni di durata del VIP.");
        l("rank", "Cambia il rank scelto.");
        l("durata", "Cambia la durata del VIP.");
        l("permanente", "Il VIP non scade mai.");
        l("permanente: attivo", "Il VIP non scade mai: tocca per togliere.");
        l("riduci", "Accorcia la sanzione della quantità scelta.");
        l("riduci ban", "Accorcia il ban della quantità scelta.");
        l("riduci mute", "Accorcia il mute della quantità scelta.");
        l("riduci warn", "Toglie la quantità scelta di warn.");
        l("aggiungi ban", "Dà un ban della durata scelta.");
        l("aggiungi mute", "Dà un mute della durata scelta.");
        l("aggiungi warn", "Dà un warn al player.");
        l("rimuovi ban", "Toglie il ban al player.");
        l("rimuovi mute", "Toglie il mute al player.");
        l("rimuovi warn", "Toglie un warn al player.");
        l("cancella", "Toglie l'ultima cifra scritta.");
        l("variante", "Sceglie quale variante dare.");

        // ---- profilo player e staff
        l("miniere", "Apre le miniere del player.");
        l("potenziamenti", "Apre i potenziamenti del player.");
        l("ricompense", "Apre le ricompense del player.");
        l("pass / exp", "Mostra esperienza e livello del pass.");
        l("deposito", "Apre il deposito del player.");
        l("chiavi", "Mostra le chiavi del player e permette di darne.");
        l("assegni", "Mostra gli assegni del player e permette di darne.");
        l("buoni", "Mostra i buoni del player e permette di darne.");
        l("stamina", "Mostra la stamina del player.");
        l("colpo potenziato", "Mostra le cariche del colpo potenziato.");
        l("warn", "Mostra i warn ricevuti dal player.");
        l("player", "Mostra il grado del player.");
        l("nessun rank speciale", "Questo player non ha rank speciali.");
        l("staffboard", "Apre la bacheca dello staff.");
        l("stelle", "Mostra le stelle di valutazione ricevute.");
        l("incarico", "Mostra l'incarico che stai svolgendo.");
        l("ticket", "Mostra i ticket che stai seguendo.");
        l("task", "Mostra le task di questo staffer.");
        l("depex staff", "Toglie il grado a questo staffer.");
        l("warn staff", "Dà un avvertimento a questo staffer.");
        l("aggiungi/modifica ruolo", "Aggiunge o cambia un ruolo dello staffer.");
        l("sospendi staff", "Sospende lo staffer per un po' di tempo.");
        l("assegna tutor", "Sceglie chi fa da tutor allo staffer.");
        l("promuovi/degrada staff", "Cambia il grado dello staffer.");
        l("nessun grado", "Lo staffer non ha ancora un grado.");
        l("nessun ruolo aggiuntivo", "Lo staffer non ha ruoli aggiuntivi.");
        l("grado", "Mostra il grado.");

        // ---- task, ticket, turni, regole
        l("task staff", "Mostra l'incarico che stai svolgendo.");
        l("il tuo incarico", "Mostra l'incarico che stai svolgendo.");
        l("lista task", "Mostra le task ancora da fare.");
        l("crea task", "Crea una nuova task per lo staff.");
        l("task completate", "Mostra le task già finite.");
        l("resoconto task", "Mostra il registro di tutte le task.");
        l("motivazione", "Scrive il motivo della task.");
        l("+ altro ordine", "Aggiunge un altro ordine alla task.");
        l("il tuo carico", "Mostra i ticket che stai seguendo.");
        l("ticket aperti", "Mostra i ticket ancora aperti.");
        l("ticket miei", "Mostra i ticket che hai preso tu.");
        l("ticket chiusi", "Mostra i ticket già chiusi.");
        l("resoconto ticket", "Mostra il registro di tutti i ticket.");
        l("resoconto", "Mostra il registro di tutte le azioni dello staff.");
        l("nuovo annuncio", "Scrive un annuncio per tutti gli staffer.");
        l("cerca ancora", "Ripete la ricerca fatta prima.");
        l("voto medio", "Mostra il voto medio ricevuto.");
        l("scrivi messaggio", "Scrive un messaggio in questo ticket.");
        l("scrivi in chat", "Ti fa scrivere il messaggio in chat.");
        l("chiudi ticket", "Chiude il ticket: il player potrà dare le stelle.");
        l("cambia sezione", "Sposta il ticket in un'altra sezione.");
        l("tagga staffer", "Chiama un altro staffer in questo ticket.");
        l("ticket chiuso", "Questo ticket è chiuso: non si può più scrivere.");
        l("valutazione", "Mostra il voto dato a questo ticket.");
        l("conferma valutazione", "Invia le stelle scelte.");
        l("i miei ticket", "Mostra le tue segnalazioni.");
        l("segnala player", "Apre una segnalazione contro un player.");
        l("sali", "Sposta questa voce più in alto.");
        l("scendi", "Sposta questa voce più in basso.");
        l("elimina regola", "Elimina questa regola per sempre.");
        l("modifica regola", "Cambia testo e sanzioni della regola.");
        l("regola staff", "Mostra la regola dello staff.");
        l("sanzione", "Mostra la sanzione prevista.");
        l("staffer sanzionati", "Mostra chi è stato sanzionato per questa regola.");
        l("player sanzionati", "Mostra chi è stato sanzionato per questa regola.");
        l("orario passato", "Questa fascia è già passata: non si può più prenotare.");
        l("posto bloccato", "Hai già una fascia in questo orario.");
        l("pausa", "Apre il timer della pausa.");
        l("fine pausa", "Finisce la pausa e torna al lavoro.");
        l("prenota", "Prenota questa fascia di turno.");
        l("prenotato", "Hai già prenotato questa fascia.");
        l("serve staff qui", "Qui serve ancora qualcuno dello staff.");
        l("ore di turno", "Mostra le ore di turno fatte.");
        l("ore di pausa", "Mostra le ore di pausa fatte.");
        l("settimana", "Mostra le ore di questa settimana.");
        l("giorno", "Mostra il giorno scelto.");
        l("bloccato", "Il tuo grado non sblocca questo deposito.");

        // ---- liste vuote e segnaposto (non sono pulsanti veri: spiegano perche' non c'e' niente)
        l("nessuna voce", "Qui non c'è ancora niente da vedere.");
        l("nessuna regola", "Non c'è ancora nessuna regola.");
        l("nessun ordine", "Questa task non ha ancora ordini.");
        l("nessun ticket", "Non c'è nessun ticket da mostrare.");
        l("casella vuota", "Qui non c'è ancora niente.");
        l("?", "Qui non c'è ancora un'altra regola.");
        l("in arrivo", "Questa voce arriverà presto.");
        l("non fare nulla", "L'ordine non fa niente in questo caso.");
        l("da verificare a mano", "Questo ordine lo controlla lo staff a mano.");

        // ---- id dei tasti nei popup
        id("x", "Torna indietro senza cambiare niente.");
        id("back", "Torna indietro senza cambiare niente.");
        id("info", "Spiega cosa puoi fare in questa schermata.");
        id("ok", "Conferma e applica la scelta fatta.");
        id("m10", "Diminuisce di 10.");
        id("m1", "Diminuisce di 1.");
        id("p1", "Aumenta di 1.");
        id("p10", "Aumenta di 10.");
        id("num", "Mostra il numero scelto: tocca per scriverlo a mano.");
        id("del", "Toglie l'ultima cifra scritta.");
        id("clr", "Cancella tutto il numero scritto.");
        id("prev", "Mostra la pagina prima di questa.");
        id("next", "Mostra la pagina dopo questa.");
        id("la", "Mostra la variante prima di questa.");
        id("ra", "Mostra la variante dopo questa.");
        id("filtro", "Cambia quali voci vedi nella lista.");
        id("perm", "Il VIP non scade mai: tocca per attivare o togliere.");
        id("plus", "Aumenta i giorni di durata del VIP.");
        id("minus", "Diminuisce i giorni di durata del VIP.");
        id("dur", "Cambia la durata del VIP.");
        id("rank", "Cambia il rank scelto.");
        id("remove", "Toglie la sanzione o il VIP scelto.");
        id("add", "Aggiunge la durata scelta.");
        id("riduci", "Accorcia la durata della quantità scelta.");
        id("t0", "Un warn: tocca per toglierlo o aggiungerlo.");
        id("t1", "Un warn: tocca per toglierlo o aggiungerlo.");
        id("t2", "Un warn: tocca per toglierlo o aggiungerlo.");
        id("t3", "Un warn: tocca per toglierlo o aggiungerlo.");
        id("player", "Azzera tutto del player tranne le sanzioni.");
        id("sanc", "Azzera mute, ban, warn e cronologia.");
        id("moves", "Mostra gli spostamenti di soldi del player.");
        id("buys", "Mostra gli acquisti fatti dal player.");
        id("togli", "Toglie il VIP al player (poi chiede la conferma).");
        id("ric", "Elenca le ricompense di questo grado.");
        for (int i = 0; i < 4; i++) {
            id("dur" + i, "Sceglie per quanto tempo vale il buono.");
        }
        id("grado", "Mostra il grado scelto: usa le frecce per cambiarlo.");

        // etichette che sono solo righe di una lista o nomi propri: non servono descrizioni di pulsante
        for (String s : new String[]{"player", "grado"}) {
            NOT_BUTTONS.add(s);
        }
    }

    private ButtonTexts() {
    }

    /** Il nome senza colori e codici, minuscolo e senza spazi doppi. */
    public static String plain(String name) {
        if (name == null) {
            return "";
        }
        String t = name.replaceAll("(?i)[&\u00a7]#[0-9a-f]{6}|[&\u00a7][0-9a-fk-or]", "");
        return t.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    /** Descrizione per etichetta (con qualche regola per i nomi che cambiano: "reset ..." "aggiungi ...", cifre dei tasti). */
    public static String describe(String name) {
        String p = plain(name);
        if (p.isEmpty()) {
            return null;
        }
        String d = BY_LABEL.get(p);
        if (d != null) {
            return d;
        }
        if (p.startsWith("pagina ") && (p.endsWith("precedente") || p.endsWith("successiva"))) {
            return BY_LABEL.get(p.endsWith("precedente") ? "pagina precedente" : "pagina successiva");
        }
        if (p.startsWith("pagina ")) {
            return "Mostra a che pagina sei.";
        }
        if (p.startsWith("riduci ")) {
            return "Accorcia la sanzione della quantità scelta.";
        }
        if (p.startsWith("aggiungi ")) {
            return "Aggiunge la quantità o la durata scelta.";
        }
        if (p.startsWith("rimuovi ")) {
            return "Toglie la sanzione o la quantità scelta.";
        }
        if (p.startsWith("reset ")) {
            return "Azzera questi dati per il player.";
        }
        if (p.startsWith("unita:") || p.startsWith("unità:")) {
            return "Cambia l'unità di misura: giorni, ore, minuti.";
        }
        if (p.startsWith("warn ")) {
            return "Un warn: tocca per toglierlo o aggiungerlo.";
        }
        if (p.startsWith("giorno")) {
            return "Mostra il giorno scelto.";
        }
        if (p.startsWith("fascia ")) {
            return "Mostra chi lavora in questa fascia oraria.";
        }
        if (p.startsWith("blocco ")) {
            return "Mostra il blocco scelto.";
        }
        if (p.startsWith("deposito ")) {
            return "Mostra il deposito scelto.";
        }
        if (p.startsWith("rank ")) {
            return "Mostra quali rank speciali stai vedendo.";
        }
        if (p.matches("[0-9]")) {
            return "Scrive la cifra " + p + ".";
        }
        return null;
    }

    /** Descrizione per un tasto di popup: vale il nome (aggiungi, riduci, dai, prendi...), se non ne ha una l'id (m10, num, ok...). */
    public static String describeId(String id, String name) {
        String byName = describe(name);
        if (byName != null) {
            return byName;
        }
        if (id != null && id.length() == 2 && id.charAt(0) == 'k' && Character.isDigit(id.charAt(1))) {
            return "Scrive la cifra " + id.charAt(1) + ".";
        }
        if (id == null) {
            return null;
        }
        String low = id.toLowerCase(Locale.ROOT);
        if (low.matches("c\\d_\\d")) {
            return "Sceglie questa regola.";
        }
        if (low.equals("vip") || low.equals("mvp") || low.equals("deluxe") || low.equals("elite") || low.equals("royal")) {
            return null;   // la lore del grado dice gia' cosa fa il clic (una descrizione generica qui era ripetuta e sbagliata per i gradi bassi)
        }
        if (low.equals("youtuber") || low.equals("streamer") || low.equals("booster") || low.equals("partner")) {
            return "Assegna o toglie questo rank speciale.";
        }
        return BY_ID.get(id);
    }

    /** Il tooltip di un pulsante con la descrizione messa in cima. La lista data non viene cambiata. */
    public static List<String> complete(String name, List<String> lore) {
        return with(describe(name), lore);
    }

    /** Come complete, ma per un tasto di popup con id. */
    public static List<String> completeId(String id, String name, List<String> lore) {
        return with(describeId(id, name), lore);
    }

    private static List<String> with(String desc, List<String> lore) {
        List<String> in = lore == null ? List.of() : lore;
        if (desc == null) {
            return in;
        }
        String dp = plain(desc);
        List<String> out = new ArrayList<>();
        out.add("&7" + desc);
        boolean any = false;
        for (String line : in) {
            String lp = plain(line);
            if (lp.equals(dp)) {
                return in;   // la descrizione c'e' gia'
            }
            // 2.3.0: l'istruzione "clicca per ..." NON si toglie piu': la descrizione dice COSA fa il tasto, la riga col mouse (icona) dice COME si usa.
            // Prima si perdeva e nei tooltip dei popup mancava l'icona del mouse.
            if (lp.isEmpty() && !any) {
                continue;    // niente righe vuote subito dopo la descrizione (ne mettiamo una noi)
            }
            if (!any) {
                out.add("");
                any = true;
            }
            out.add(line);
        }
        return out;
    }

    /** Vero se c'e' una descrizione per questa etichetta. */
    public static boolean has(String name) {
        return describe(name) != null;
    }
}
