package it.blockmania;

import java.util.HashMap;
import java.util.Map;

/** GENERATO da tools/layout_popup_comandi.py del pack (ramo gui-popup-comandi): tasti dei popup comandi (px immagine, gia' spostati),
 *  slot della chest 54 che li coprono e righe di testo (font gp_y<N> / gpn_y<N>). NON modificare a mano. */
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
        r("completo", "x", 32, 35, 23, 16, 1);
        r("completo", "info", 135, 35, 23, 16, 7);
        r("completo", "back", 33, 123, 58, 13, 46, 47, 48);
        r("completo", "ok", 99, 123, 58, 13, 50, 51, 52);
        r("completo", "give", 32, 65, 62, 12, 19, 20, 21);
        r("completo", "remove", 97, 65, 61, 12, 23, 24, 25);
        r("completo", "set", 32, 80, 62, 12, 30);
        r("completo", "full", 97, 80, 61, 12, 34);
        r("completo", "infinite", 32, 95, 62, 12, 28, 29);
        r("completo", "reset", 97, 95, 61, 12, 32, 33);
        y("completo", "title", 40);
        y("completo", "cap1", 55);
        y("completo", "cap2", 112);
        r("ridotto", "x", 32, 42, 23, 16, 1, 10);
        r("ridotto", "info", 135, 42, 23, 16, 7, 16);
        r("ridotto", "back", 33, 115, 58, 13, 37, 38, 39, 46, 47, 48);
        r("ridotto", "ok", 99, 115, 58, 13, 41, 42, 43, 50, 51, 52);
        r("ridotto", "give", 32, 72, 62, 12, 19, 20, 21);
        r("ridotto", "remove", 97, 72, 61, 12, 23, 24, 25);
        r("ridotto", "set", 32, 87, 62, 12, 28, 29, 30);
        r("ridotto", "reset", 97, 87, 61, 12, 32, 33, 34);
        y("ridotto", "title", 47);
        y("ridotto", "cap1", 62);
        y("ridotto", "cap2", 104);
        r("sanzioni", "x", 32, 42, 23, 16, 1, 10);
        r("sanzioni", "info", 135, 42, 23, 16, 7, 16);
        r("sanzioni", "back", 33, 116, 58, 13, 37, 38, 39, 46, 47, 48);
        r("sanzioni", "ok", 99, 116, 58, 13, 41, 42, 43, 50, 51, 52);
        r("sanzioni", "add", 32, 73, 62, 12, 19, 20, 21);
        r("sanzioni", "remove", 97, 73, 61, 12, 23, 24, 25);
        r("sanzioni", "riduci", 32, 88, 126, 12, 28, 29, 30, 31, 32, 33, 34);
        y("sanzioni", "title", 47);
        y("sanzioni", "stato", 62);
        y("sanzioni", "cap", 105);
        r("riduci", "x", 32, 32, 23, 16, 1);
        r("riduci", "info", 135, 32, 23, 16, 7);
        r("riduci", "back", 33, 134, 58, 13, 48);
        r("riduci", "ok", 99, 134, 58, 13, 50);
        r("riduci", "add", 32, 63, 62, 12, 21);
        r("riduci", "remove", 97, 63, 61, 12, 25);
        r("riduci", "riduci", 32, 78, 126, 12, 19, 20, 22, 23, 24);
        r("riduci", "u_min", 32, 102, 40, 12, 37, 38);
        r("riduci", "u_ore", 75, 102, 40, 12, 39, 40, 41);
        r("riduci", "u_giorni", 118, 102, 40, 12, 42, 43);
        r("riduci", "m10", 32, 117, 20, 12, 46);
        r("riduci", "m1", 55, 117, 18, 12, 47);
        r("riduci", "num", 76, 117, 38, 12, 49);
        r("riduci", "p1", 117, 117, 18, 12, 51);
        r("riduci", "p10", 138, 117, 20, 12, 52);
        y("riduci", "title", 37);
        y("riduci", "stato", 52);
        y("riduci", "cap", 94);
        y("riduci", "num", 119);
        r("warn", "x", 32, 40, 23, 16, 1, 10);
        r("warn", "info", 135, 40, 23, 16, 7, 16);
        r("warn", "back", 33, 118, 58, 13, 46, 47, 48);
        r("warn", "ok", 99, 118, 58, 13, 50, 51, 52);
        r("warn", "add", 32, 71, 62, 12, 19, 20, 21);
        r("warn", "remove", 97, 71, 61, 12, 23, 24, 25);
        r("warn", "t0", 38, 89, 18, 12, 28, 29);
        r("warn", "t1", 70, 89, 18, 12, 30);
        r("warn", "t2", 101, 89, 18, 12, 32);
        r("warn", "t3", 133, 89, 18, 12, 33, 34);
        y("warn", "title", 45);
        y("warn", "cap1", 60);
        y("warn", "cap2", 107);
        r("numero", "x", 32, 47, 23, 16, 10);
        r("numero", "info", 135, 47, 23, 16, 16);
        r("numero", "back", 33, 111, 58, 13, 37, 38, 39);
        r("numero", "ok", 99, 111, 58, 13, 41, 42, 43);
        r("numero", "m10", 32, 87, 20, 12, 28);
        r("numero", "m1", 55, 87, 18, 12, 29);
        r("numero", "num", 76, 87, 38, 12, 30, 31, 32);
        r("numero", "p1", 117, 87, 18, 12, 33);
        r("numero", "p10", 138, 87, 20, 12, 34);
        y("numero", "title", 52);
        y("numero", "cap1", 68);
        y("numero", "cap2", 77);
        y("numero", "num", 89);
        r("conferma", "x", 32, 49, 23, 16, 10);
        r("conferma", "info", 135, 49, 23, 16, 16);
        r("conferma", "back", 33, 109, 58, 13, 37, 38, 39);
        r("conferma", "ok", 99, 109, 58, 13, 41, 42, 43);
        y("conferma", "title", 54);
        y("conferma", "l1", 75);
        y("conferma", "l2", 85);
        r("lista", "x", 32, 37, 23, 16, 1);
        r("lista", "info", 135, 37, 23, 16, 7);
        r("lista", "c0_0", 34, 58, 22, 12, 10);
        r("lista", "c0_1", 59, 58, 22, 12, 11, 12);
        r("lista", "c0_2", 84, 58, 22, 12, 13);
        r("lista", "c0_3", 109, 58, 22, 12, 14, 15);
        r("lista", "c0_4", 134, 58, 22, 12, 16);
        r("lista", "c1_0", 34, 73, 22, 12, 19);
        r("lista", "c1_1", 59, 73, 22, 12, 20, 21);
        r("lista", "c1_2", 84, 73, 22, 12, 22);
        r("lista", "c1_3", 109, 73, 22, 12, 23, 24);
        r("lista", "c1_4", 134, 73, 22, 12, 25);
        r("lista", "c2_0", 34, 88, 22, 12, 28);
        r("lista", "c2_1", 59, 88, 22, 12, 29, 30);
        r("lista", "c2_2", 84, 88, 22, 12, 31);
        r("lista", "c2_3", 109, 88, 22, 12, 32, 33);
        r("lista", "c2_4", 134, 88, 22, 12, 34);
        r("lista", "c3_0", 34, 103, 22, 12, 37);
        r("lista", "c3_1", 59, 103, 22, 12, 38, 39);
        r("lista", "c3_2", 84, 103, 22, 12, 40);
        r("lista", "c3_3", 109, 103, 22, 12, 41, 42);
        r("lista", "c3_4", 134, 103, 22, 12, 43);
        r("lista", "prev", 50, 118, 21, 16, 47);
        r("lista", "next", 119, 118, 21, 16, 51);
        y("lista", "title", 42);
        y("lista", "c0", 61);
        y("lista", "c1", 76);
        y("lista", "c2", 91);
        y("lista", "c3", 106);
        y("lista", "pag", 123);
        r("scrivi", "x", 32, 32, 23, 16, 1);
        r("scrivi", "info", 135, 32, 23, 16, 7);
        r("scrivi", "back", 33, 130, 58, 13, 46, 47, 48);
        r("scrivi", "ok", 99, 130, 58, 13, 50, 51, 52);
        r("scrivi", "k1", 32, 72, 22, 12, 19);
        r("scrivi", "k2", 58, 72, 22, 12, 20, 21);
        r("scrivi", "k3", 84, 72, 22, 12, 22);
        r("scrivi", "k4", 110, 72, 22, 12, 23, 24);
        r("scrivi", "k5", 136, 72, 22, 12, 25);
        r("scrivi", "k6", 32, 87, 22, 12, 28);
        r("scrivi", "k7", 58, 87, 22, 12, 29, 30);
        r("scrivi", "k8", 84, 87, 22, 12, 31);
        r("scrivi", "k9", 110, 87, 22, 12, 32, 33);
        r("scrivi", "k0", 136, 87, 22, 12, 34);
        r("scrivi", "del", 32, 102, 70, 12, 37, 38, 39, 40);
        r("scrivi", "clr", 105, 102, 53, 12, 41, 42, 43);
        r("scrivi", "num", 32, 52, 126, 14, 10, 11, 12, 13, 14, 15, 16);
        y("scrivi", "title", 37);
        y("scrivi", "cap", 119);
        y("scrivi", "num", 55);
        r("qty", "x", 36, 43, 23, 16, 1, 10);
        r("qty", "info", 131, 43, 23, 16, 7, 16);
        r("qty", "back", 36, 117, 56, 13, 46, 47, 48);
        r("qty", "ok", 98, 117, 56, 13, 50, 51, 52);
        r("qty", "m10", 36, 91, 18, 12, 28);
        r("qty", "m1", 60, 91, 16, 12, 29, 30);
        r("qty", "num", 82, 91, 26, 12, 31);
        r("qty", "p1", 114, 91, 16, 12, 32, 33);
        r("qty", "p10", 136, 91, 18, 12, 34);
        r("qty", "item", 87, 69, 16, 16, 22);
        y("qty", "title", 48);
        y("qty", "nome", 107);
        y("qty", "num", 93);
        r("qtyvar", "x", 36, 40, 23, 16, 1);
        r("qtyvar", "info", 131, 40, 23, 16, 7);
        r("qtyvar", "back", 36, 116, 56, 13, 38, 46, 47, 48);
        r("qtyvar", "ok", 98, 116, 56, 13, 41, 50, 51, 52);
        r("qtyvar", "m10", 36, 98, 18, 12, 28, 37);
        r("qtyvar", "m1", 60, 98, 16, 12, 39);
        r("qtyvar", "num", 82, 98, 26, 12, 31, 40);
        r("qtyvar", "p1", 114, 98, 16, 12, 42);
        r("qtyvar", "p10", 136, 98, 18, 12, 34, 43);
        r("qtyvar", "item", 87, 69, 16, 16, 22);
        r("qtyvar", "la", 64, 71, 16, 12, 21);
        r("qtyvar", "ra", 109, 71, 16, 12, 23);
        y("qtyvar", "title", 45);
        y("qtyvar", "nome", 58);
        y("qtyvar", "sub", 89);
        y("qtyvar", "num", 100);
    }
}
