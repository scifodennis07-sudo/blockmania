package it.blockmania.discord;

/** Un player in coda nella vocale "Attesa assistenza". Usato solo dal thread del bot. */
final class Waiter {
    /** ID Discord, oppure "fake:nome" per il player finto dei test. */
    final String id;
    String name;
    boolean fake;
    long joinedAt;
    /** Soprannome che aveva prima del timer (null = nessuno). */
    String origNick;
    /** Nome da mostrare davanti al timer. */
    String baseName;
    boolean nickChanged;
    boolean nickBlocked;
    String lastNick;
    boolean roleAdded;
    /** true mentre lo staffer lo sta prendendo in carico (non si puo' prendere due volte). */
    transient boolean taking;

    Waiter(String id, String name, boolean fake, long joinedAt) {
        this.id = id;
        this.name = name;
        this.baseName = name;
        this.fake = fake;
        this.joinedAt = joinedAt;
    }
}
