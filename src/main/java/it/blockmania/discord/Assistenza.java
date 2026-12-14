package it.blockmania.discord;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Una assistenza vocale (aperta, oppure chiusa in attesa del voto). Usata solo dal thread del bot. */
final class Assistenza {

    /** Una riga dello storico: orario e testo gia' completo (con il tempo trascorso). */
    record Riga(long ts, String testo) {}

    final int id;
    String playerId;
    String playerName;
    boolean fake;

    String respId;
    String respName;
    /** Chi l'ha iniziata (non cambia con i passaggi). */
    String iniziataDa;
    /** Taggati / ex responsabili che hanno accesso alla stanza: id -> nome. */
    final Map<String, String> aiutanti = new LinkedHashMap<>();
    /** Nomi di chi ha collaborato (restano anche dopo un passaggio). */
    final Set<String> collaboratori = new LinkedHashSet<>();
    /** Chi e' stato taggato / a cui e' stata passata e non e' ancora entrato: id -> ora del tag. */
    final Map<String, Long> inAttesaDiEntrare = new LinkedHashMap<>();

    long attesaDal;
    long inizio;
    long chiusaAlle;
    String reparto = "da indicare";
    String motivo = "da indicare";

    String roomId;
    String cardMsgId;

    boolean chiusa;
    String chiusaDaId;
    String chiusaDaNome;
    long eliminaStanzaAlle;
    boolean stanzaEliminata;

    boolean votoInSospeso;
    boolean dmFallito;
    int stelle;
    long votataAlle;
    String commento = "";

    final List<Riga> storico = new ArrayList<>();

    /** Ultima scheda disegnata (per non rimandare modifiche identiche). */
    transient String ultimaScheda;
    transient boolean schedaInInvio;

    Assistenza(int id) {
        this.id = id;
    }
}
