package it.blockmania;

import java.util.HashMap;
import java.util.Map;

/** GENERATO da tools/popup_griglia.py del pack (ramo fix-slot-popup): ogni tasto e' un rettangolo di slot INTERI (griglia 18 px: x = 14 + 18c, y = 32 + 18r),
 *  gli slot che lo attivano sono TUTTI e SOLO quelli dentro il rettangolo; righe di testo (font gp_y<N> / gpn_y<N>). NON modificare a mano. */
final class GnCmdLayout {
    private static final Map<String, int[]> RECT = new HashMap<>();
    private static final Map<String, int[]> SLOT = new HashMap<>();
    private static final Map<String, Integer> ROW = new HashMap<>();

    private GnCmdLayout() { }

    /** {x, y, larghezza, altezza} in px immagine. */
    static int[] rect(String popup, String id) {
        return RECT.get(popup + "." + id);
    }

    /** Slot della chest che rispondono a quel tasto (vuoto se non esiste). */
    static int[] slots(String popup, String id) {
        int[] s = SLOT.get(popup + "." + id);
        return s == null ? new int[0] : s;
    }

    /** y finale (px immagine) di una riga di testo / numeri del popup. */
    static int row(String popup, String what) {
        Integer y = ROW.get(popup + "." + what);
        if (y == null) {
            throw new IllegalArgumentException("riga sconosciuta: " + popup + "." + what);
        }
        return y;
    }

    private static void r(String p, String id, int x, int y, int w, int h, int... slots) {
        RECT.put(p + "." + id, new int[]{x, y, w, h});
        SLOT.put(p + "." + id, slots);
    }

    private static void y(String p, String what, int y) {
        ROW.put(p + "." + what, y);
    }

    static {
        r("completo", "x", 32, 32, 18, 18, 1);
        r("completo", "bar", 50, 32, 90, 18);
        r("completo", "info", 140, 32, 18, 18, 7);
        r("completo", "give", 32, 68, 54, 18, 19, 20, 21);
        r("completo", "remove", 104, 68, 54, 18, 23, 24, 25);
        r("completo", "set", 32, 86, 54, 18, 28, 29, 30);
        r("completo", "full", 104, 86, 54, 18, 32, 33, 34);
        r("completo", "infinite", 32, 104, 54, 18, 37, 38, 39);
        r("completo", "reset", 104, 104, 54, 18, 41, 42, 43);
        r("completo", "back", 32, 122, 54, 18, 46, 47, 48);
        r("completo", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("completo", "title", 38);
        y("completo", "cap1", 53);
        y("completo", "cap2", 60);
        r("ridotto", "x", 32, 32, 18, 18, 1);
        r("ridotto", "bar", 50, 32, 90, 18);
        r("ridotto", "info", 140, 32, 18, 18, 7);
        r("ridotto", "give", 32, 68, 54, 18, 19, 20, 21);
        r("ridotto", "remove", 104, 68, 54, 18, 23, 24, 25);
        r("ridotto", "set", 32, 86, 54, 18, 28, 29, 30);
        r("ridotto", "reset", 104, 86, 54, 18, 32, 33, 34);
        r("ridotto", "back", 32, 122, 54, 18, 46, 47, 48);
        r("ridotto", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("ridotto", "title", 38);
        y("ridotto", "cap1", 56);
        y("ridotto", "cap2", 110);
        r("sanzioni", "x", 32, 32, 18, 18, 1);
        r("sanzioni", "bar", 50, 32, 90, 18);
        r("sanzioni", "info", 140, 32, 18, 18, 7);
        r("sanzioni", "add", 32, 68, 54, 18, 19, 20, 21);
        r("sanzioni", "remove", 104, 68, 54, 18, 23, 24, 25);
        r("sanzioni", "riduci", 32, 86, 126, 18, 28, 29, 30, 31, 32, 33, 34);
        r("sanzioni", "back", 32, 122, 54, 18, 46, 47, 48);
        r("sanzioni", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("sanzioni", "title", 38);
        y("sanzioni", "stato", 56);
        y("sanzioni", "cap", 110);
        r("riduci", "x", 32, 32, 18, 18, 1);
        r("riduci", "bar", 50, 32, 90, 18);
        r("riduci", "info", 140, 32, 18, 18, 7);
        r("riduci", "add", 32, 50, 54, 18, 10, 11, 12);
        r("riduci", "remove", 104, 50, 54, 18, 14, 15, 16);
        r("riduci", "riduci", 32, 68, 126, 18, 19, 20, 21, 22, 23, 24, 25);
        r("riduci", "u_min", 32, 86, 36, 18, 28, 29);
        r("riduci", "u_ore", 68, 86, 54, 18, 30, 31, 32);
        r("riduci", "u_giorni", 122, 86, 36, 18, 33, 34);
        r("riduci", "m10", 32, 104, 18, 18, 37);
        r("riduci", "m1", 50, 104, 18, 18, 38);
        r("riduci", "num", 68, 104, 54, 18, 39, 40, 41);
        r("riduci", "p1", 122, 104, 18, 18, 42);
        r("riduci", "p10", 140, 104, 18, 18, 43);
        r("riduci", "back", 32, 122, 54, 18, 46, 47, 48);
        r("riduci", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("riduci", "title", 35);
        y("riduci", "stato", 42);
        y("riduci", "num", 109);
        y("riduci", "numt", 110);
        r("cmdnum", "x", 32, 32, 18, 18, 1);
        r("cmdnum", "bar", 50, 32, 90, 18);
        r("cmdnum", "info", 140, 32, 18, 18, 7);
        r("cmdnum", "give", 32, 50, 54, 18, 10, 11, 12);
        r("cmdnum", "remove", 104, 50, 54, 18, 14, 15, 16);
        r("cmdnum", "set", 32, 68, 54, 18, 19, 20, 21);
        r("cmdnum", "m10", 32, 86, 18, 18, 28);
        r("cmdnum", "m1", 50, 86, 18, 18, 29);
        r("cmdnum", "num", 68, 86, 54, 18, 30, 31, 32);
        r("cmdnum", "p1", 122, 86, 18, 18, 33);
        r("cmdnum", "p10", 140, 86, 18, 18, 34);
        r("cmdnum", "back", 32, 122, 54, 18, 46, 47, 48);
        r("cmdnum", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("cmdnum", "title", 38);
        y("cmdnum", "rng", 74);
        y("cmdnum", "cap", 110);
        y("cmdnum", "num", 91);
        y("cmdnum", "numt", 92);
        r("warn", "x", 32, 32, 18, 18, 1);
        r("warn", "bar", 50, 32, 90, 18);
        r("warn", "info", 140, 32, 18, 18, 7);
        r("warn", "add", 32, 68, 54, 18, 19, 20, 21);
        r("warn", "remove", 104, 68, 54, 18, 23, 24, 25);
        r("warn", "t0", 32, 86, 18, 18, 28);
        r("warn", "t1", 68, 86, 18, 18, 30);
        r("warn", "t2", 104, 86, 18, 18, 32);
        r("warn", "t3", 140, 86, 18, 18, 34);
        r("warn", "back", 32, 122, 54, 18, 46, 47, 48);
        r("warn", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("warn", "title", 38);
        y("warn", "cap1", 56);
        y("warn", "cap2", 110);
        r("numero", "x", 32, 50, 18, 18, 10);
        r("numero", "bar", 50, 50, 90, 18);
        r("numero", "info", 140, 50, 18, 18, 16);
        r("numero", "m10", 32, 86, 18, 18, 28);
        r("numero", "m1", 50, 86, 18, 18, 29);
        r("numero", "num", 68, 86, 54, 18, 30, 31, 32);
        r("numero", "p1", 122, 86, 18, 18, 33);
        r("numero", "p10", 140, 86, 18, 18, 34);
        r("numero", "back", 32, 104, 54, 18, 37, 38, 39);
        r("numero", "ok", 104, 104, 54, 18, 41, 42, 43);
        y("numero", "title", 56);
        y("numero", "cap1", 71);
        y("numero", "cap2", 78);
        y("numero", "num", 91);
        y("numero", "numt", 92);
        r("conferma", "x", 32, 50, 18, 18, 10);
        r("conferma", "bar", 50, 50, 90, 18);
        r("conferma", "info", 140, 50, 18, 18, 16);
        r("conferma", "back", 32, 104, 54, 18, 37, 38, 39);
        r("conferma", "ok", 104, 104, 54, 18, 41, 42, 43);
        y("conferma", "title", 56);
        y("conferma", "l1", 74);
        y("conferma", "l2", 92);
        r("lista", "x", 32, 32, 18, 18, 1);
        r("lista", "bar", 50, 32, 90, 18);
        r("lista", "info", 140, 32, 18, 18, 7);
        r("lista", "c0_0", 50, 50, 18, 18, 11);
        r("lista", "c0_1", 68, 50, 18, 18, 12);
        r("lista", "c0_2", 86, 50, 18, 18, 13);
        r("lista", "c0_3", 104, 50, 18, 18, 14);
        r("lista", "c0_4", 122, 50, 18, 18, 15);
        r("lista", "c1_0", 50, 68, 18, 18, 20);
        r("lista", "c1_1", 68, 68, 18, 18, 21);
        r("lista", "c1_2", 86, 68, 18, 18, 22);
        r("lista", "c1_3", 104, 68, 18, 18, 23);
        r("lista", "c1_4", 122, 68, 18, 18, 24);
        r("lista", "c2_0", 50, 86, 18, 18, 29);
        r("lista", "c2_1", 68, 86, 18, 18, 30);
        r("lista", "c2_2", 86, 86, 18, 18, 31);
        r("lista", "c2_3", 104, 86, 18, 18, 32);
        r("lista", "c2_4", 122, 86, 18, 18, 33);
        r("lista", "c3_0", 50, 104, 18, 18, 38);
        r("lista", "c3_1", 68, 104, 18, 18, 39);
        r("lista", "c3_2", 86, 104, 18, 18, 40);
        r("lista", "c3_3", 104, 104, 18, 18, 41);
        r("lista", "c3_4", 122, 104, 18, 18, 42);
        r("lista", "prev", 50, 122, 18, 18, 47);
        r("lista", "next", 122, 122, 18, 18, 51);
        y("lista", "title", 38);
        y("lista", "c0", 56);
        y("lista", "c1", 74);
        y("lista", "c2", 92);
        y("lista", "c3", 110);
        y("lista", "pag", 127);
        r("scrivi", "x", 32, 32, 18, 18, 1);
        r("scrivi", "bar", 50, 32, 90, 18);
        r("scrivi", "info", 140, 32, 18, 18, 7);
        r("scrivi", "num", 32, 50, 126, 18, 10, 11, 12, 13, 14, 15, 16);
        r("scrivi", "k1", 32, 68, 18, 18, 19);
        r("scrivi", "k2", 50, 68, 18, 18, 20);
        r("scrivi", "k3", 68, 68, 18, 18, 21);
        r("scrivi", "k4", 86, 68, 18, 18, 22);
        r("scrivi", "k5", 104, 68, 18, 18, 23);
        r("scrivi", "k6", 32, 86, 18, 18, 28);
        r("scrivi", "k7", 50, 86, 18, 18, 29);
        r("scrivi", "k8", 68, 86, 18, 18, 30);
        r("scrivi", "k9", 86, 86, 18, 18, 31);
        r("scrivi", "k0", 104, 86, 18, 18, 32);
        r("scrivi", "del", 122, 68, 36, 18, 24, 25);
        r("scrivi", "clr", 122, 86, 36, 18, 33, 34);
        r("scrivi", "back", 32, 122, 54, 18, 46, 47, 48);
        r("scrivi", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("scrivi", "title", 38);
        y("scrivi", "num", 55);
        y("scrivi", "cap", 110);
        r("qty", "x", 32, 32, 18, 18, 1);
        r("qty", "bar", 50, 32, 90, 18);
        r("qty", "info", 140, 32, 18, 18, 7);
        r("qty", "item", 86, 68, 18, 18, 22);
        r("qty", "m10", 32, 104, 18, 18, 37);
        r("qty", "m1", 50, 104, 18, 18, 38);
        r("qty", "num", 68, 104, 54, 18, 39, 40, 41);
        r("qty", "p1", 122, 104, 18, 18, 42);
        r("qty", "p10", 140, 104, 18, 18, 43);
        r("qty", "back", 32, 122, 54, 18, 46, 47, 48);
        r("qty", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("qty", "title", 38);
        y("qty", "nome", 56);
        y("qty", "sub", 92);
        y("qty", "num", 109);
        y("qty", "numt", 110);
        r("qtyvar", "x", 32, 32, 18, 18, 1);
        r("qtyvar", "bar", 50, 32, 90, 18);
        r("qtyvar", "info", 140, 32, 18, 18, 7);
        r("qtyvar", "item", 86, 68, 18, 18, 22);
        r("qtyvar", "la", 68, 68, 18, 18, 21);
        r("qtyvar", "ra", 104, 68, 18, 18, 23);
        r("qtyvar", "m10", 32, 104, 18, 18, 37);
        r("qtyvar", "m1", 50, 104, 18, 18, 38);
        r("qtyvar", "num", 68, 104, 54, 18, 39, 40, 41);
        r("qtyvar", "p1", 122, 104, 18, 18, 42);
        r("qtyvar", "p10", 140, 104, 18, 18, 43);
        r("qtyvar", "back", 32, 122, 54, 18, 46, 47, 48);
        r("qtyvar", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("qtyvar", "title", 38);
        y("qtyvar", "nome", 56);
        y("qtyvar", "sub", 92);
        y("qtyvar", "num", 109);
        y("qtyvar", "numt", 110);
        r("chiavi", "x", 32, 32, 18, 18, 1);
        r("chiavi", "bar", 50, 32, 90, 18);
        r("chiavi", "info", 140, 32, 18, 18, 7);
        r("chiavi", "item0", 32, 68, 18, 18, 19);
        r("chiavi", "item1", 68, 68, 18, 18, 21);
        r("chiavi", "item2", 104, 68, 18, 18, 23);
        r("chiavi", "item3", 140, 68, 18, 18, 25);
        r("chiavi", "m10", 32, 104, 18, 18, 37);
        r("chiavi", "m1", 50, 104, 18, 18, 38);
        r("chiavi", "num", 68, 104, 54, 18, 39, 40, 41);
        r("chiavi", "p1", 122, 104, 18, 18, 42);
        r("chiavi", "p10", 140, 104, 18, 18, 43);
        r("chiavi", "back", 32, 122, 54, 18, 46, 47, 48);
        r("chiavi", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("chiavi", "title", 38);
        y("chiavi", "cap1", 56);
        y("chiavi", "cap2", 92);
        y("chiavi", "num", 109);
        y("chiavi", "numt", 110);
        r("assegni", "x", 32, 32, 18, 18, 1);
        r("assegni", "bar", 50, 32, 90, 18);
        r("assegni", "info", 140, 32, 18, 18, 7);
        r("assegni", "item0", 32, 68, 18, 18, 19);
        r("assegni", "item1", 50, 68, 18, 18, 20);
        r("assegni", "item2", 68, 68, 18, 18, 21);
        r("assegni", "item3", 86, 68, 18, 18, 22);
        r("assegni", "item4", 104, 68, 18, 18, 23);
        r("assegni", "item5", 122, 68, 18, 18, 24);
        r("assegni", "item6", 140, 68, 18, 18, 25);
        r("assegni", "m10", 32, 104, 18, 18, 37);
        r("assegni", "m1", 50, 104, 18, 18, 38);
        r("assegni", "num", 68, 104, 54, 18, 39, 40, 41);
        r("assegni", "p1", 122, 104, 18, 18, 42);
        r("assegni", "p10", 140, 104, 18, 18, 43);
        r("assegni", "back", 32, 122, 54, 18, 46, 47, 48);
        r("assegni", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("assegni", "title", 38);
        y("assegni", "cap1", 56);
        y("assegni", "cap2", 92);
        y("assegni", "num", 109);
        y("assegni", "numt", 110);
        r("buoni", "x", 32, 32, 18, 18, 1);
        r("buoni", "bar", 50, 32, 90, 18);
        r("buoni", "info", 140, 32, 18, 18, 7);
        r("buoni", "item0", 50, 68, 18, 18, 20);
        r("buoni", "item1", 68, 68, 18, 18, 21);
        r("buoni", "item2", 86, 68, 18, 18, 22);
        r("buoni", "item3", 104, 68, 18, 18, 23);
        r("buoni", "item4", 122, 68, 18, 18, 24);
        r("buoni", "m10", 32, 104, 18, 18, 37);
        r("buoni", "m1", 50, 104, 18, 18, 38);
        r("buoni", "num", 68, 104, 54, 18, 39, 40, 41);
        r("buoni", "p1", 122, 104, 18, 18, 42);
        r("buoni", "p10", 140, 104, 18, 18, 43);
        r("buoni", "back", 32, 122, 54, 18, 46, 47, 48);
        r("buoni", "ok", 104, 122, 54, 18, 50, 51, 52);
        y("buoni", "title", 38);
        y("buoni", "cap1", 56);
        y("buoni", "cap2", 92);
        y("buoni", "num", 109);
        y("buoni", "numt", 110);
    }
}
