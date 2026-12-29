package it.blockmania;

import java.util.List;
import java.util.Random;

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

    /** Un fotogramma della slot machine (riga grande del Title): le prime "revealed" cifre sono ferme (grassetto), le altre girano a caso. */
    static String frame(String digits, int revealed, String color, Random rnd) {
        StringBuilder sb = new StringBuilder(color).append("+");
        for (int i = 0; i < digits.length(); i++) {
            if (i < revealed) {
                sb.append(color).append("&l").append(digits.charAt(i));
            } else {
                sb.append(color).append("&k").append(rnd.nextInt(10));
            }
        }
        return sb.toString();
    }
}
