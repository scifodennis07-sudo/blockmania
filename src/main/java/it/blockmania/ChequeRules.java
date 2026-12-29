package it.blockmania;

import java.util.List;

/**
 * Regole degli ASSEGNI senza Bukkit (cosi' si provano a mano): i 7 tipi, quali hanno la slot machine dei numeri e il fotogramma della slot machine.
 * L'assegno blockshell NON esiste. Solo coin e blockcoin hanno numero a sorte + slot machine (Title); le palle e il colpo potenziato "fullano".
 */
final class ChequeRules {

    /** Ordine = cmd 3..9 (config cheques.<tipo>.cmd). */
    static final List<String> KINDS = List.of("standardball", "doubleball", "ghostball", "explosionball", "coin", "blockcoin", "power");

    private ChequeRules() { }

    /** True solo per coin e blockcoin: numero a sorte + slot machine in Title. */
    static boolean slotMachine(String kind) {
        return kind.equals("coin") || kind.equals("blockcoin");
    }

    /** Tick a cui si ferma la cifra i (0 = la prima, da sinistra): una alla volta. */
    static int stopTick(int i, int first, int gap) {
        return first + i * gap;
    }

    /** Durata totale della slot machine (tick in cui si ferma l'ultima cifra). */
    static int totalTicks(int digits, int first, int gap) {
        return stopTick(Math.max(0, digits - 1), first, gap);
    }

    /**
     * La cifra che si vede nel rullo della cifra "target" (che si ferma al tick "stop") al tick "tick".
     * Il rullo gira DAVVERO: ogni "step" tick passa alla cifra dopo (0 1 2 ... 9 0 1 ...), poi negli ultimi scatti rallenta
     * (ogni scatto prima dello stop dura "slow" tick in piu' del precedente: l'ultimo e' il piu' lento) e si ferma sulla cifra giusta.
     * Dopo lo stop resta sempre la cifra vera. Niente caratteri a caso.
     */
    static char digitAt(char target, int stop, int tick, int step, int slow) {
        if (tick >= stop) {
            return target;
        }
        step = Math.max(1, step);
        int count = 1;                 // l'arrivo sul target (tick = stop) e' dopo "tick"
        int arrival = stop;
        for (int j = 1; ; j++) {
            int interval = step + Math.max(0, slow - j + 1);
            arrival -= interval;       // quando il rullo e' arrivato alla cifra "target - j"
            if (arrival <= tick) {
                break;
            }
            count++;
        }
        return (char) ('0' + Math.floorMod((target - '0') - count, 10));
    }

    /** True se la cifra i e' appena arrivata allo stop proprio a questo tick (per il suono di "blocco"). */
    static boolean stopsNow(int i, int tick, int first, int gap) {
        return tick == stopTick(i, first, gap);
    }

    /**
     * Un fotogramma della slot machine (riga grande del Title) al tick "tick": "+" e le cifre; ogni cifra gira finche' non arriva il suo
     * stop (una alla volta da sinistra: first, first+gap, ...) e poi resta ferma. Le cifre ferme sono in grassetto col colore pieno;
     * se customFont e' vero (font del pack con le cifre disegnate) niente grassetto: le ferme col colore pieno, quelle che girano in grigio.
     */
    static String frame(String digits, int tick, String color, int first, int gap, int step, int slow, boolean customFont) {
        if (customFont) {
            color = "&f";   // le cifre dipinte hanno i loro colori: il testo deve essere bianco (il colore le tingerebbe)
        }
        StringBuilder sb = new StringBuilder(color).append("+");
        for (int i = 0; i < digits.length(); i++) {
            boolean stopped = tick >= stopTick(i, first, gap);
            char d = digitAt(digits.charAt(i), stopTick(i, first, gap), tick, step, slow);
            if (stopped) {
                sb.append(color).append(customFont ? "" : "&l").append(d);
            } else {
                sb.append(customFont ? "&7" : color).append(d);
            }
        }
        return sb.toString();
    }
}
