package it.blockmania.discord;

/**
 * Una valutazione dell'assistenza vocale, chiusa e votata. Leggibile da Tickets / statistiche staff
 * tramite DiscordBot.valutazioni().
 *
 * @param ts       momento del voto (millisecondi)
 * @param staff    nome visualizzato su Discord di chi ha chiuso (a lui vanno le stelle)
 * @param stelle   da 1 a 5
 * @param player   nome del player che ha votato
 * @param durataMs durata totale dell'assistenza
 * @param id       numero dell'assistenza
 * @param reparto  reparto indicato dallo staffer ("da indicare" se mai impostato)
 * @param commento commento facoltativo del player (vuoto se assente)
 */
public record Valutazione(long ts, String staff, int stelle, String player, long durataMs, int id,
                          String reparto, String commento) {}
