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
        r("popup.chiavi", "minecraft:gn_popup_profilo", 0xE401, 169);
        r("popup.assegni", "minecraft:gn_popup_profilo", 0xE402, 169);
        r("popup.buoni", "minecraft:gn_popup_profilo", 0xE403, 169);
        r("ovl.deposito_riga1", "minecraft:gn_ovl_profilo", 0xE400, 92);
        r("ovl.deposito_riga2", "minecraft:gn_ovl_profilo", 0xE401, 92);
        r("ovl.deposito_riga3", "minecraft:gn_ovl_profilo", 0xE402, 125);
        r("potenz.bg", "minecraft:gn_potenz", 0xE400, 186);
        r("ric.velo", "minecraft:gn_ric_velo", 0xE400, 186);
        r("liv.base", "minecraft:gn_ric_base", 0xE400, 173);
        r("pas.base", "minecraft:gn_ric_base", 0xE401, 173);
        r("day.base", "minecraft:gn_ric_base", 0xE402, 173);
        r("liv.link_1", "minecraft:gn_ric_link", 0xE400, 69);
        r("liv.link_2", "minecraft:gn_ric_link", 0xE401, 105);
        r("liv.link_3", "minecraft:gn_ric_link", 0xE402, 141);
        r("liv.link_4", "minecraft:gn_ric_link", 0xE403, 154);
        r("liv.link_5", "minecraft:gn_ric_link", 0xE404, 142);
        r("liv.link_6", "minecraft:gn_ric_link", 0xE405, 106);
        r("liv.link_7", "minecraft:gn_ric_link", 0xE406, 70);
        r("pas.plate_1", "minecraft:gn_ric_link", 0xE407, 50);
        r("pas.plate_2", "minecraft:gn_ric_link", 0xE408, 68);
        r("pas.plate_3", "minecraft:gn_ric_link", 0xE409, 86);
        r("pas.plate_4", "minecraft:gn_ric_link", 0xE40A, 104);
        r("pas.plate_5", "minecraft:gn_ric_link", 0xE40B, 122);
        r("pas.plate_6", "minecraft:gn_ric_link", 0xE40C, 140);
        r("pas.plate_7", "minecraft:gn_ric_link", 0xE40D, 158);
        r("pas.bin_1", "minecraft:gn_ric_link", 0xE40E, 50);
        r("pas.bin_2", "minecraft:gn_ric_link", 0xE40F, 68);
        r("pas.bin_3", "minecraft:gn_ric_link", 0xE410, 86);
        r("pas.bin_4", "minecraft:gn_ric_link", 0xE411, 104);
        r("pas.bin_5", "minecraft:gn_ric_link", 0xE412, 122);
        r("pas.bin_6", "minecraft:gn_ric_link", 0xE413, 140);
        r("pas.bin_7", "minecraft:gn_ric_link", 0xE414, 158);
        r("day.plate_1", "minecraft:gn_ric_link", 0xE415, 50);
        r("day.plate_2", "minecraft:gn_ric_link", 0xE416, 68);
        r("day.plate_3", "minecraft:gn_ric_link", 0xE417, 86);
        r("day.plate_4", "minecraft:gn_ric_link", 0xE418, 104);
        r("day.plate_5", "minecraft:gn_ric_link", 0xE419, 122);
        r("day.plate_6", "minecraft:gn_ric_link", 0xE41A, 140);
        r("day.plate_7", "minecraft:gn_ric_link", 0xE41B, 158);
        r("day.bin_1", "minecraft:gn_ric_link", 0xE41C, 50);
        r("day.bin_2", "minecraft:gn_ric_link", 0xE41D, 68);
        r("day.bin_3", "minecraft:gn_ric_link", 0xE41E, 86);
        r("day.bin_4", "minecraft:gn_ric_link", 0xE41F, 104);
        r("day.bin_5", "minecraft:gn_ric_link", 0xE420, 122);
        r("day.bin_6", "minecraft:gn_ric_link", 0xE421, 140);
        r("day.bin_7", "minecraft:gn_ric_link", 0xE422, 158);
        r("liv.done_r1_w8", "minecraft:gn_ric_tag", 0xE400, 38);
        r("liv.done_r1_w10", "minecraft:gn_ric_tag", 0xE401, 40);
        r("liv.done_r1_w12", "minecraft:gn_ric_tag", 0xE402, 42);
        r("liv.done_r1_w14", "minecraft:gn_ric_tag", 0xE403, 44);
        r("liv.done_r1_w16", "minecraft:gn_ric_tag", 0xE404, 46);
        r("liv.done_r1_w18", "minecraft:gn_ric_tag", 0xE405, 48);
        r("liv.done_r1_w20", "minecraft:gn_ric_tag", 0xE406, 50);
        r("liv.done_r2_w8", "minecraft:gn_ric_tag", 0xE407, 38);
        r("liv.done_r2_w10", "minecraft:gn_ric_tag", 0xE408, 40);
        r("liv.done_r2_w12", "minecraft:gn_ric_tag", 0xE409, 42);
        r("liv.done_r2_w14", "minecraft:gn_ric_tag", 0xE40A, 44);
        r("liv.done_r2_w16", "minecraft:gn_ric_tag", 0xE40B, 46);
        r("liv.done_r2_w18", "minecraft:gn_ric_tag", 0xE40C, 48);
        r("liv.done_r2_w20", "minecraft:gn_ric_tag", 0xE40D, 50);
        r("liv.ready_r1_w8", "minecraft:gn_ric_tag", 0xE40E, 52);
        r("liv.ready_r1_w10", "minecraft:gn_ric_tag", 0xE40F, 52);
        r("liv.ready_r1_w12", "minecraft:gn_ric_tag", 0xE410, 52);
        r("liv.ready_r1_w14", "minecraft:gn_ric_tag", 0xE411, 52);
        r("liv.ready_r1_w16", "minecraft:gn_ric_tag", 0xE412, 52);
        r("liv.ready_r1_w18", "minecraft:gn_ric_tag", 0xE413, 52);
        r("liv.ready_r1_w20", "minecraft:gn_ric_tag", 0xE414, 52);
        r("liv.ready_r2_w8", "minecraft:gn_ric_tag", 0xE415, 52);
        r("liv.ready_r2_w10", "minecraft:gn_ric_tag", 0xE416, 52);
        r("liv.ready_r2_w12", "minecraft:gn_ric_tag", 0xE417, 52);
        r("liv.ready_r2_w14", "minecraft:gn_ric_tag", 0xE418, 52);
        r("liv.ready_r2_w16", "minecraft:gn_ric_tag", 0xE419, 52);
        r("liv.ready_r2_w18", "minecraft:gn_ric_tag", 0xE41A, 52);
        r("liv.ready_r2_w20", "minecraft:gn_ric_tag", 0xE41B, 52);
        r("liv.locked_r1_w8", "minecraft:gn_ric_tag", 0xE41C, 38);
        r("liv.locked_r1_w10", "minecraft:gn_ric_tag", 0xE41D, 40);
        r("liv.locked_r1_w12", "minecraft:gn_ric_tag", 0xE41E, 42);
        r("liv.locked_r1_w14", "minecraft:gn_ric_tag", 0xE41F, 44);
        r("liv.locked_r1_w16", "minecraft:gn_ric_tag", 0xE420, 46);
        r("liv.locked_r1_w18", "minecraft:gn_ric_tag", 0xE421, 48);
        r("liv.locked_r1_w20", "minecraft:gn_ric_tag", 0xE422, 50);
        r("liv.locked_r2_w8", "minecraft:gn_ric_tag", 0xE423, 38);
        r("liv.locked_r2_w10", "minecraft:gn_ric_tag", 0xE424, 40);
        r("liv.locked_r2_w12", "minecraft:gn_ric_tag", 0xE425, 42);
        r("liv.locked_r2_w14", "minecraft:gn_ric_tag", 0xE426, 44);
        r("liv.locked_r2_w16", "minecraft:gn_ric_tag", 0xE427, 46);
        r("liv.locked_r2_w18", "minecraft:gn_ric_tag", 0xE428, 48);
        r("liv.locked_r2_w20", "minecraft:gn_ric_tag", 0xE429, 50);
        r("pas.done_w8", "minecraft:gn_ric_tag", 0xE42A, 46);
        r("pas.done_w10", "minecraft:gn_ric_tag", 0xE42B, 47);
        r("pas.done_w12", "minecraft:gn_ric_tag", 0xE42C, 48);
        r("pas.done_w14", "minecraft:gn_ric_tag", 0xE42D, 49);
        r("pas.done_w16", "minecraft:gn_ric_tag", 0xE42E, 50);
        r("pas.done_w18", "minecraft:gn_ric_tag", 0xE42F, 51);
        r("pas.done_w20", "minecraft:gn_ric_tag", 0xE430, 52);
        r("pas.ready_w8", "minecraft:gn_ric_tag", 0xE431, 46);
        r("pas.ready_w10", "minecraft:gn_ric_tag", 0xE432, 47);
        r("pas.ready_w12", "minecraft:gn_ric_tag", 0xE433, 48);
        r("pas.ready_w14", "minecraft:gn_ric_tag", 0xE434, 49);
        r("pas.ready_w16", "minecraft:gn_ric_tag", 0xE435, 50);
        r("pas.ready_w18", "minecraft:gn_ric_tag", 0xE436, 51);
        r("pas.ready_w20", "minecraft:gn_ric_tag", 0xE437, 52);
        r("pas.locked_w8", "minecraft:gn_ric_tag", 0xE438, 46);
        r("pas.locked_w10", "minecraft:gn_ric_tag", 0xE439, 47);
        r("pas.locked_w12", "minecraft:gn_ric_tag", 0xE43A, 48);
        r("pas.locked_w14", "minecraft:gn_ric_tag", 0xE43B, 49);
        r("pas.locked_w16", "minecraft:gn_ric_tag", 0xE43C, 50);
        r("pas.locked_w18", "minecraft:gn_ric_tag", 0xE43D, 51);
        r("pas.locked_w20", "minecraft:gn_ric_tag", 0xE43E, 52);
        r("day.btn_wait", "minecraft:gn_ric_tag", 0xE43F, 138);
        r("day.btn_claimed", "minecraft:gn_ric_tag", 0xE440, 138);
        r("day.btn_ready_t39", "minecraft:gn_ric_tag", 0xE441, 138);
        r("day.btn_ready_t41", "minecraft:gn_ric_tag", 0xE442, 138);
        r("day.btn_ready_t43", "minecraft:gn_ric_tag", 0xE443, 138);
        r("day.btn_ready_t45", "minecraft:gn_ric_tag", 0xE444, 138);
        r("day.btn_ready_t47", "minecraft:gn_ric_tag", 0xE445, 138);
        r("day.btn_ready_t49", "minecraft:gn_ric_tag", 0xE446, 138);
        r("day.btn_ready_t51", "minecraft:gn_ric_tag", 0xE447, 138);
        r("day.btn_ready_t53", "minecraft:gn_ric_tag", 0xE448, 138);
        r("ric.reset", "minecraft:gn_ric_tag2", 0xE400, 162);
        r("items.base", "minecraft:gn_items_base", 0xE400, 186);
        r("items.cat_on_1", "minecraft:gn_items_cat", 0xE400, 38);
        r("items.cat_on_2", "minecraft:gn_items_cat", 0xE401, 74);
        r("items.cat_on_3", "minecraft:gn_items_cat", 0xE402, 110);
        r("items.cat_on_4", "minecraft:gn_items_cat", 0xE403, 146);
        r("items.cat_on_5", "minecraft:gn_items_cat", 0xE404, 182);
        r("items.card_r1", "minecraft:gn_items_r1", 0xE400, 69);
        r("items.vuota_r1", "minecraft:gn_items_r1", 0xE401, 69);
        r("items.card_r2", "minecraft:gn_items_r2", 0xE400, 69);
        r("items.vuota_r2", "minecraft:gn_items_r2", 0xE401, 69);
        r("items.card_r3", "minecraft:gn_items_r3", 0xE400, 69);
        r("items.vuota_r3", "minecraft:gn_items_r3", 0xE401, 69);
        r("items.card_r4", "minecraft:gn_items_r4", 0xE400, 69);
        r("items.vuota_r4", "minecraft:gn_items_r4", 0xE401, 69);
    }
}
