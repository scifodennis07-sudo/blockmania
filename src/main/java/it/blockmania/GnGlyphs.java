package it.blockmania;

import java.util.HashMap;
import java.util.Map;

/** GENERATO da tools/cabla_gui_nuove.py del pack (ramo gui-nuove): glifi dei nuovi PNG (font gn_*), avanzamento reale gia' calcolato. NON modificare a mano. */
final class GnGlyphs {
    record G(String font, char ch, int adv) { }

    private static final Map<String, G> M = new HashMap<>();

    private GnGlyphs() { }

    static G get(String key) {
        G g = M.get(key);
        if (g == null) {
            throw new IllegalArgumentException("glifo sconosciuto: " + key);
        }
        return g;
    }

    private static void r(String key, String font, int code, int adv) {
        M.put(key, new G(font, (char) code, adv));
    }

    static {
        r("miniere.link_1", "minecraft:gn_miniere", 0xE400, 37);
        r("miniere.link_2", "minecraft:gn_miniere", 0xE401, 67);
        r("miniere.link_3", "minecraft:gn_miniere", 0xE402, 91);
        r("miniere.link_4", "minecraft:gn_miniere", 0xE403, 121);
        r("miniere.link_5", "minecraft:gn_miniere", 0xE404, 145);
        r("miniere.entrata_start", "minecraft:gn_miniere", 0xE405, 14);
        r("miniere.entrata_on", "minecraft:gn_miniere", 0xE406, 14);
        r("miniere.entrata_off", "minecraft:gn_miniere", 0xE407, 14);
        r("miniere.uscita_on", "minecraft:gn_miniere", 0xE408, 182);
        r("miniere.uscita_off", "minecraft:gn_miniere", 0xE409, 182);
        r("miniere.vuoto_1", "minecraft:gn_miniere", 0xE40A, 37);
        r("miniere.vuoto_2", "minecraft:gn_miniere", 0xE40B, 67);
        r("miniere.vuoto_3", "minecraft:gn_miniere", 0xE40C, 91);
        r("miniere.vuoto_4", "minecraft:gn_miniere", 0xE40D, 121);
        r("miniere.vuoto_5", "minecraft:gn_miniere", 0xE40E, 145);
        r("miniere.stato_done_r1", "minecraft:gn_miniere_stato", 0xE400, 27);
        r("miniere.stato_done_r2", "minecraft:gn_miniere_stato", 0xE401, 27);
        r("miniere.stato_current_r1", "minecraft:gn_miniere_stato", 0xE402, 53);
        r("miniere.stato_current_r2", "minecraft:gn_miniere_stato", 0xE403, 53);
        r("miniere.stato_locked_r1", "minecraft:gn_miniere_stato", 0xE404, 27);
        r("miniere.stato_locked_r2", "minecraft:gn_miniere_stato", 0xE405, 27);
        r("miniere.stato_empty_r1", "minecraft:gn_miniere_stato", 0xE406, 50);
        r("miniere.stato_empty_r2", "minecraft:gn_miniere_stato", 0xE407, 50);
        r("velo.profilo", "minecraft:gn_velo_profilo", 0xE400, 186);
        r("popup.deposito", "minecraft:gn_popup_profilo", 0xE400, 169);
        r("ovl.deposito_riga1", "minecraft:gn_ovl_profilo", 0xE400, 92);
        r("ovl.deposito_riga2", "minecraft:gn_ovl_profilo", 0xE401, 92);
        r("ovl.deposito_riga3", "minecraft:gn_ovl_profilo", 0xE402, 125);
        r("potenz.bg", "minecraft:gn_potenz", 0xE400, 186);
    }
}
