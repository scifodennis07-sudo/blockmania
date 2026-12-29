package it.blockmania;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeSet;

/**
 * Prova a mano (senza Bukkit e senza JUnit), dalla cartella del repo:
 * javac -d out src/main/java/it/blockmania/GnCmdLayout.java src/main/java/it/blockmania/ChequeRules.java src/test/java/it/blockmania/NumeriAssegniCheck.java
 * java -cp out it.blockmania.NumeriAssegniCheck
 * Controlla (2.0.4): 1) OVUNQUE c'e' un numero da scegliere ci sono -10 -1 [numero] +1 +10 sugli slot esatti e attaccati al campo;
 * 2) popup assegni = 7 celle tipo (niente blockshell); 3) assegni: 7 tipi, slot machine solo coin / blockcoin; 4) sorgenti: nessun popup senza +-.
 * Esce con codice 1 se un'attesa non torna.
 */
public final class NumeriAssegniCheck {

    private static int fails;
    private static int checks;

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        Field f = GnCmdLayout.class.getDeclaredField("RECT");
        f.setAccessible(true);
        Map<String, int[]> rect = (Map<String, int[]>) f.get(null);

        // 1) ogni popup con un campo "num" (tranne il tastierino "scrivi", che E' la scrittura) ha i 4 tasti, adiacenti al campo e con gli slot esatti
        TreeSet<String> pops = new TreeSet<>();
        for (String k : rect.keySet()) {
            if (k.endsWith(".num")) {
                pops.add(k.substring(0, k.length() - 4));
            }
        }
        pops.remove("scrivi");
        pops.remove("buoni");   // 2.1.1: i buoni non hanno piu' il numero (grado + durata)
        for (String p : pops) {
            int[] num = rect.get(p + ".num");
            String[] ids = {"m10", "m1", "p1", "p10"};
            int[] dx = {-36, -18, num[2], num[2] + 18};
            for (int i = 0; i < 4; i++) {
                int[] r = rect.get(p + "." + ids[i]);
                ok(p + ": esiste " + ids[i], r != null);
                if (r == null) {
                    continue;
                }
                ok(p + ": " + ids[i] + " attaccato al campo (x, y)", r[0] == num[0] + dx[i] && r[1] == num[1] && r[2] == 18 && r[3] == 18);
                int slot = ((r[1] - 32) / 18) * 9 + (r[0] - 14) / 18;
                int[] sl = GnCmdLayout.slots(p, ids[i]);
                ok(p + ": " + ids[i] + " = esattamente lo slot " + slot, sl.length == 1 && sl[0] == slot);
            }
            int[] back = rect.get(p + ".back");
            ok(p + ": i numeri stanno sopra INDIETRO / DAI", back != null && num[1] < back[1]);
        }
        for (String need : new String[]{"chiavi", "assegni", "qty", "qtyvar", "numero", "cmdnum", "riduci", "vipdurata"}) {
            ok("popup con numero coperto: " + need, pops.contains(need));
        }

        // 2) assegni: 7 celle (item0..item6), niente item7 (blockshell)
        for (int i = 0; i < 7; i++) {
            ok("assegni: cella item" + i, GnCmdLayout.slots("assegni", "item" + i).length == 1);
        }
        ok("assegni: NIENTE item7", GnCmdLayout.slots("assegni", "item7").length == 0);
        ok("chiavi: 4 celle", GnCmdLayout.slots("chiavi", "item3").length == 1 && GnCmdLayout.slots("chiavi", "item4").length == 0);
        ok("buoni: 5 celle", GnCmdLayout.slots("buoni", "item4").length == 1 && GnCmdLayout.slots("buoni", "item5").length == 0);
        for (int i = 0; i < 4; i++) {
            ok("buoni: durata dur" + i, GnCmdLayout.slots("buoni", "dur" + i).length == 3);
        }
        ok("buoni: niente numero ne' +-", !pops.contains("buoni") && GnCmdLayout.slots("buoni", "num").length == 0 && GnCmdLayout.slots("buoni", "p1").length == 0);

        // 3) regole degli assegni
        ok("7 tipi", ChequeRules.KINDS.size() == 7);
        ok("niente blockshell", !ChequeRules.KINDS.contains("blockshell"));
        for (String k : ChequeRules.KINDS) {
            ok("slot machine solo coin / blockcoin: " + k, ChequeRules.slotMachine(k) == (k.equals("coin") || k.equals("blockcoin")));
        }
        // slot machine: rulli veri (niente &k), una cifra alla volta, lenti
        int first = 30, gap = 16, step = 3, slow = 3;
        String f0 = ChequeRules.frame("45", 0, "&e", first, gap, step, slow, false);
        ok("frame: niente &k", !f0.contains("&k") && f0.matches("&e\\+&e\\d&e\\d"));
        ok("frame: prima cifra ferma", ChequeRules.frame("45", first, "&e", first, gap, step, slow, false).matches("&e\\+&e&l4&e\\d"));
        ok("frame: tutte ferme", ChequeRules.frame("45", first + gap, "&e", first, gap, step, slow, false).equals("&e+&e&l4&e&l5"));
        ok("frame: font custom senza grassetto", !ChequeRules.frame("45", first + gap, "&e", first, gap, step, slow, true).contains("&l"));
        boolean scorre = true;
        for (int t = 0; t < first - 1; t++) {   // la cifra che gira va avanti di 1 (mod 10) a ogni scatto e non salta
            int a = ChequeRules.digitAt('4', first, t, step, slow) - '0';
            int b = ChequeRules.digitAt('4', first, t + 1, step, slow) - '0';
            int d = Math.floorMod(b - a, 10);
            scorre &= d == 0 || d == 1;
        }
        ok("rullo: scorre di una cifra alla volta", scorre);
        ok("rullo: si ferma sulla cifra giusta", ChequeRules.digitAt('7', 20, 20, step, slow) == '7' && ChequeRules.digitAt('7', 20, 99, step, slow) == '7');
        ok("rullo: una cifra alla volta", ChequeRules.stopTick(0, first, gap) < ChequeRules.stopTick(1, first, gap));

        // 4) sorgenti
        String chiavi = read("src/main/java/it/blockmania/ChiaviPopups.java");
        for (String id : new String[]{"m10", "m1", "p1", "p10"}) {
            ok("ChiaviPopups lega " + id, chiavi.contains("\"" + id + "\""));
        }
        ok("ChiaviPopups: i +- non consegnano (solo redraw)", !chiavi.contains("\"p10\", \"&a+10\", null, () -> give("));
        ok("ChiaviPopups: popup buoni con grado + durata", chiavi.contains("drawBuoni") && chiavi.contains("\"dur\" + i"));
        String cb = read("src/main/java/it/blockmania/ChiaviBuoni.java");
        ok("ChiaviBuoni: 7 / 14 / 30 / permanente", cb.contains("BUONI_DURATE = {7, 14, 30, 0}"));
        ok("ChiaviBuoni: un grado piu' alto non si abbassa", cb.contains("have > want"));
        String cmd = read("src/main/java/it/blockmania/CmdPopups.java");
        ok("CmdPopups: nessun ramo 'solo tastierino' (spec.typed)", !cmd.contains("s.spec.typed"));
        String pow = read("src/main/java/it/blockmania/UserProfilePowers.java");
        ok("askNumber: popup numero al posto dell'incudine", pow.contains("getCmdPopups().number(staff"));
        String rew = read("src/main/java/it/blockmania/Rewards.java");
        ok("Rewards: tipi da ChequeRules", rew.contains("ChequeRules.KINDS"));
        ok("Rewards: slot machine in Title", rew.contains("p.showTitle(Title.title(") && !rew.contains("sendActionBar(LegacyComponentSerializer.legacyAmpersand().deserialize(\n                        frame("));
        ok("Rewards: palle riempite (setAmmo al massimo)", rew.contains("a.setAmmo(player, kind, max);"));
        ok("Rewards: niente blockshell negli assegni", !rew.contains("giveShellStaff(player, 1, value)"));
        String cfg = read("src/main/resources/config.yml");
        String che = cfg.substring(cfg.indexOf("\ncheques:\n"), cfg.indexOf("\nassegni:\n"));
        ok("config: cheques senza blockshell", !che.contains("blockshell:"));
        String items = read("src/main/java/it/blockmania/ItemsGui.java");
        ok("ItemsGui: assegno reale", items.contains("chequeKindForCmd(cmd)") && items.contains("typeForModel(material, cmd)"));
        ok("ItemsGui: tutti i CMD col numero", items.contains("\"CMD \" + cmd") && items.contains("plain(material, cmd)"));

        System.out.println(checks + " controlli");
        if (fails > 0) {
            System.out.println("FALLITI: " + fails);
            System.exit(1);
        }
        System.out.println("NumeriAssegniCheck OK");
    }

    private static String read(String p) throws Exception {
        return Files.readString(Path.of(p));
    }

    private static void ok(String what, boolean cond) {
        checks++;
        if (!cond) {
            fails++;
            System.out.println("FAIL: " + what);
        }
    }
}
