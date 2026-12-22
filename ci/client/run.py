#!/usr/bin/env python3
"""Client Minecraft 1.21.8 VERO in Xvfb + mesa llvmpipe. Uso: run.py <scenario.json> <outdir> [<cartella-pack>]
Installa il client con minecraft-launcher-lib, account offline, collegamento via quickPlay, comandi via xdotool, screenshot (F2 + Xvfb)."""
import json, os, shutil, subprocess, sys, time, uuid, hashlib, glob
import minecraft_launcher_lib as mll

scen = json.load(open(sys.argv[1])); out = os.path.abspath(sys.argv[2]); pack = sys.argv[3] if len(sys.argv) > 3 else ""
os.makedirs(out, exist_ok=True)
MC = os.path.expanduser("~/mcclient"); VER = "1.21.8"; NAME = scen.get("player", "Tester")
SRV = os.environ.get("SRV", "/tmp/srv")
env = dict(os.environ, DISPLAY=":99", LIBGL_ALWAYS_SOFTWARE="1", MESA_GL_VERSION_OVERRIDE="4.5", MESA_GLSL_VERSION_OVERRIDE="450",
           GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="4")
def sh(*a, **k): return subprocess.run(a, env=env, **k)

print("installo", VER, flush=True)
mll.install.install_minecraft_version(VER, MC)
# resource pack come cartella locale + options.txt
os.makedirs(MC + "/resourcepacks", exist_ok=True)
packs = '["vanilla"]'
if pack and os.path.exists(pack + "/pack.mcmeta"):
    shutil.copytree(pack, MC + "/resourcepacks/maniablock5", dirs_exist_ok=True, ignore=shutil.ignore_patterns(".git", "tools", "docs"))
    packs = '["vanilla","file/maniablock5"]'; print("pack caricato")
else:
    print("ATTENZIONE: pack assente, grafica vanilla")
open(MC + "/options.txt", "w").write("\n".join([
    "version:4325", f"resourcePacks:{packs}", "incompatibleResourcePacks:[]", "lang:it_it", "onboardAccessibility:false",
    "tutorialStep:none", "joinedFirstServer:true", "pauseOnLostFocus:false", "renderDistance:4", "simulationDistance:4",
    "maxFps:30", "enableVsync:false", "fullscreen:false", "guiScale:3", "narrator:0", "skipMultiplayerWarning:true",
    "key_key.screenshot:key.keyboard.f2", "soundCategory_master:0.0", ""]))

u = str(uuid.UUID(bytes=hashlib.md5(("OfflinePlayer:" + NAME).encode()).digest(), version=3))
opts = {"username": NAME, "uuid": u, "token": "0", "jvmArguments": ["-Xmx2G", "-Dorg.lwjgl.util.Debug=false"],
        "customResolution": True, "resolutionWidth": "1280", "resolutionHeight": "720"}
cmd = mll.command.get_minecraft_command(VER, MC, opts) + ["--quickPlayMultiplayer", "127.0.0.1:25565"]
open(out + "/client-cmd.txt", "w").write(" ".join(cmd).replace("0 --uuid", "--uuid"))

xvfb = subprocess.Popen(["Xvfb", ":99", "-screen", "0", "1280x720x24", "+extension", "GLX"], stderr=subprocess.DEVNULL)
time.sleep(2)
for th in ("Adwaita", "DMZ-White", "DMZ-Black", "Yaru", "default"):   # cursore a freccia grande e leggibile al posto della "x" di X11
    f = f"/usr/share/icons/{th}/cursors/left_ptr"
    if os.path.exists(f) and sh("xsetroot", "-xcf", f, "40").returncode == 0: print("cursore:", f, flush=True); break
else: sh("xsetroot", "-cursor_name", "left_ptr")
glx = sh("glxinfo", "-B", capture_output=True, text=True).stdout
open(out + "/glxinfo.txt", "w").write(glx); print("\n".join(l for l in glx.splitlines() if "renderer" in l or "OpenGL version" in l), flush=True)
log = open(out + "/client-stdout.log", "w")
cl = subprocess.Popen(cmd, cwd=MC, env=env, stdout=log, stderr=subprocess.STDOUT)

def join_seen():
    try: return any(("%s joined the game" % NAME) in l for l in open(SRV + "/logs/latest.log", errors="ignore"))
    except FileNotFoundError: return False
def shot(tag):
    time.sleep(1.0)
    # principale: cattura dello schermo Xvfb (niente messaggio "Schermata salvata" in chat); se fallisce, F2
    r = sh("import", "-window", "root", f"{out}/{tag}.png")
    if r.returncode == 0: return "xvfb"
    before = set(glob.glob(MC + "/screenshots/*.png"))
    sh("xdotool", "key", "F2"); time.sleep(2.5)
    new = sorted(set(glob.glob(MC + "/screenshots/*.png")) - before)
    if new: shutil.copy(new[-1], f"{out}/{tag}.png"); return "F2"
    return "nessuno"
def con(line):
    """Comando alla console del server (in.fifo): silenzioso, non compare nella chat del client. Si apre e si CHIUDE il fifo a ogni
    comando: `tail -f` lo passa a java solo alla chiusura dello scrittore."""
    try:
        with open(SRV + "/in.fifo", "w") as f: f.write(line.lstrip("/") + "\n")
    except OSError as e: print("con fallito:", e, flush=True)
def say(text):
    sh("xdotool", "key", "slash" if text.startswith("/") else "t"); time.sleep(0.6)
    sh("xdotool", "type", "--delay", "40", text[1:] if text.startswith("/") else text); time.sleep(0.4)
    sh("xdotool", "key", "Return")


# ---------------------------------------------------------------- pilota delle clip
W, H, SCALE = 1280, 720, int(os.environ.get("GUI_SCALE", "3"))
mouse = [640, 360]; mlog = []; rec = None; rec_t0 = 0
def slot_xy(n, rows=6):
    """Centro (pixel schermo) dello slot rawSlot n di un contenitore a `rows` righe (GUI scale intero, finestra W x H)."""
    sw = -(-W // SCALE); sh = -(-H // SCALE); ih = 114 + rows * 18
    left = (sw - 176) // 2; top = (sh - ih) // 2
    if n < rows * 9: x = 8 + 18 * (n % 9); y = 18 + 18 * (n // 9)
    else:
        m = n - rows * 9
        x = 8 + 18 * (m % 9); y = ih - 82 + 18 * (m // 9) if m < 27 else ih - 24
    return (left + x + 9) * SCALE, (top + y + 9) * SCALE
def img_xy(xi, yi):
    """Pixel schermo del punto (xi, yi) in coordinate IMMAGINE 256x256 del pack (come i rettangoli di GnCmdLayout): slot 0 = x14..32, y32..50."""
    sx, sy = slot_xy(0)
    return sx + SCALE * (xi - 23), sy + SCALE * (yi - 41)
anv_n = 0
def anvil_xy(n):   # incudine vanilla: 0 = testo, 1 = foglio, 2 = risultato
    sw = -(-W // SCALE); sh = -(-H // SCALE); left = (sw - 176) // 2; top = (sh - 166) // 2
    return (left + (27, 76, 134)[n] + 8) * SCALE, (top + 47 + 8) * SCALE
def mark(ev):
    if rec and rec_t0: mlog.append([round(time.time() - rec_t0, 3)] + ev)
def move(x, y, dur=0.6):
    x, y = int(x), int(y); x0, y0 = mouse; n = max(4, int(dur * 40)); args = ["xdotool"]
    mark(["m0", x0, y0, x, y])
    for i in range(1, n + 1):
        t = i / n; t = t * t * (3 - 2 * t)
        args += ["mousemove", str(int(x0 + (x - x0) * t)), str(int(y0 + (y - y0) * t)), "sleep", "%.3f" % (dur / n)]
    sh(*args); mouse[:] = [x, y]
    mark(["m1", x, y])
def click(button=1, shift=False):
    if shift: sh("xdotool", "keydown", "shift"); time.sleep(0.15)
    mark(["click", mouse[0], mouse[1], button])
    sh("xdotool", "click", str(button))
    if shift: time.sleep(0.1); sh("xdotool", "keyup", "shift")
def reg():
    r = sh("import", "-window", "root", "-crop", "120x300+0+250", "+repage", "-scale", "1x1", "-format", "%[fx:mean*255]", "info:", capture_output=True, text=True)
    try: return float(r.stdout.strip())
    except ValueError: return 0.0
def strip():
    r = sh("import", "-window", "root", "-crop", "296x10+4+703", "+repage", "-scale", "1x1", "-format", "%[fx:mean*255]", "info:", capture_output=True, text=True)
    try: return float(r.stdout.strip())
    except ValueError: return 0.0
def no_gui():
    """True se nessuna schermata e' aperta: '/' apre la chat (barra scura in basso) solo senza GUI; poi si richiude con Esc."""
    b = strip(); sh("xdotool", "key", "slash"); time.sleep(0.7); a = strip()
    if a < b * 0.8 - 1:
        sh("xdotool", "key", "Escape"); time.sleep(0.5); return True
    return False
def act(a):
    d = a["do"]
    if d == "sleep": time.sleep(a.get("s", 1))
    elif d == "cmd":
        if a.get("open"):
            b = reg()
            for t in range(3):
                say(a["text"]); time.sleep(a.get("wait", 0.5) + 1.5)
                if reg() < b * 0.9: break
                print("riprovo comando", a["text"], flush=True)
        else:
            if a["text"]: say(a["text"])
        time.sleep(a.get("wait", 0.5))
    elif d == "con": con(a["text"]); time.sleep(a.get("wait", 0.5))
    elif d == "key": sh("xdotool", "key", a["key"]); time.sleep(a.get("wait", 0.3))
    elif d == "keydown": sh("xdotool", "keydown", a["key"])
    elif d == "keyup": sh("xdotool", "keyup", a["key"])
    elif d == "look":
        for _ in range(a.get("steps", 20)):
            sh("xdotool", "mousemove_relative", "--", str(a.get("dx", 0)), str(a.get("dy", 0))); time.sleep(a.get("gap", 0.05))
    elif d == "click":
        for _ in range(a.get("n", 1)): sh("xdotool", "click", str(a.get("button", 3))); time.sleep(a.get("gap", 0.7))
    elif d == "move": move(a["x"], a["y"], a.get("dur", 0.6))
    elif d in ("slot", "hover"):   # muove il mouse sullo slot, aspetta (tooltip), poi clicca (slot) e aspetta l'effetto
        x, y = slot_xy(a["n"], a.get("rows", 6)); x += a.get("dx", 0); y += a.get("dy", 0)
        move(x, y, a.get("dur", 0.7)); time.sleep(a.get("hover", 0.8))
        if d == "slot": click(a.get("button", 1), a.get("shift", False))
        time.sleep(a.get("after", 1.4 if d == "slot" else 0))
    elif d in ("pxclick", "pxhover"):   # click / passaggio su un PUNTO DISEGNATO (coordinate immagine del pack): prova che il disegno e' cliccabile dove si vede
        x, y = img_xy(a["x"], a["y"])
        move(x, y, a.get("dur", 0.7)); time.sleep(a.get("hover", 0.6))
        if d == "pxclick": click(a.get("button", 1), a.get("shift", False))
        time.sleep(a.get("after", 1.4 if d == "pxclick" else 0))
    elif d == "shotrects":   # screenshot con sopra i rettangoli dei pulsanti (magenta) e gli slot cliccabili dichiarati nel Java (ciano)
        shot(a["name"]); cmd = ["convert", f"{out}/{a['name']}.png"]
        for (X, Y, Wd, Hh, slots) in a["rects"]:
            for n in slots:
                x, y = slot_xy(n); cmd += ["-fill", "none", "-stroke", "#00ffff", "-strokewidth", "1", "-draw", f"rectangle {x-26},{y-26} {x+26},{y+26}"]
            x0, y0 = img_xy(X, Y); cmd += ["-stroke", "#ff00ff", "-strokewidth", "2", "-draw", f"rectangle {x0+1:.0f},{y0+1:.0f} {x0 + SCALE*Wd - 2:.0f},{y0 + SCALE*Hh - 2:.0f}"]
        sh(*cmd, f"{out}/{a['name']}_slot.png")
    elif d == "anvil":   # scrive nell'incudine e (send) preme il risultato
        move(640, 192, 0.5); time.sleep(0.3); click(1); time.sleep(0.4)
        sh("xdotool", "key", "ctrl+a"); time.sleep(0.2)
        if a.get("text"): sh("xdotool", "type", "--delay", str(a.get("delay", 70)), a["text"])
        time.sleep(a.get("pause", 1.2))
        global anv_n
        anv_n += 1; shot("anvil_text%d" % anv_n)
        if a.get("send", True):
            x, y = anvil_xy(2); move(x, y, 0.6); time.sleep(0.6); click(1); time.sleep(a.get("after", 1.5))
    elif d == "anvilcancel":
        x, y = anvil_xy(0); move(x, y, 0.5); time.sleep(0.4); click(1); time.sleep(1.0)
    elif d == "cursor": mark(["show" if a.get("show", True) else "hide"])
    elif d == "shot": shot(a["name"])
    elif d == "grid":   # screenshot con la griglia degli slot (esplorazione)
        r = shot(a["name"]); rows = a.get("rows", 6)
        cmd = ["convert", f"{out}/{a['name']}.png"]
        for n in range(rows * 9 + 36):
            x, y = slot_xy(n, rows); cmd += ["-fill", "none", "-stroke", "#00ffff" if n < rows * 9 else "#ff00ff", "-draw", f"rectangle {x-26},{y-26} {x+26},{y+26}",
                                             "-stroke", "none", "-fill", "yellow", "-pointsize", "12", "-annotate", f"+{x-22}+{y-12}", str(n)]
        sh(*cmd, f"{out}/{a['name']}_grid.png")
    elif d == "closeall":   # chiude ogni schermata: finche' '/' non apre la chat, alterna click sulla X (slot 1) ed Esc
        for i in range(10):
            if no_gui(): break
            if i % 2 == 0:
                x, y = slot_xy(1); sh("xdotool", "mousemove", str(x), str(y)); time.sleep(0.25); sh("xdotool", "click", "1"); time.sleep(0.6)
            sh("xdotool", "key", "Escape"); time.sleep(0.8)
        sh("xdotool", "mousemove", "640", "360"); mouse[:] = [640, 360]; time.sleep(0.4)
    elif d == "reset":   # chiude ogni GUI (popup compresi): Esc ripetuti, ogni 3 tentativi un click sulla X (slot 1) del popup
        for sl in a.get("slots", [1]):
            x, y = slot_xy(sl); sh("xdotool", "mousemove", str(x), str(y)); time.sleep(0.25); sh("xdotool", "click", "1"); time.sleep(0.5)
        sh("xdotool", "mousemove", "640", "360"); mouse[:] = [640, 360]; time.sleep(0.4)
    else: print("azione sconosciuta", d, flush=True)

def rec_start(name, cursor0=True):
    global rec, rec_t0
    import threading
    mlog.clear(); rec_t0 = 0
    rec = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-nostats", "-progress", "pipe:1", "-stats_period", "0.05", "-f", "x11grab", "-framerate", "25",
                            "-draw_mouse", "0", "-video_size", "1280x720", "-i", ":99", "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
                            "-pix_fmt", "yuv420p", f"{out}/{name}.mp4"], env=env, stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    def rd():
        global rec_t0
        for line in rec.stdout:
            if line.startswith(b"frame=") and not rec_t0:
                try:
                    if int(line.split(b"=")[1]) >= 1: rec_t0 = time.time() - 0.04
                except ValueError: pass
    threading.Thread(target=rd, daemon=True).start()
    for _ in range(100):
        if rec_t0: break
        time.sleep(0.05)
    if not rec_t0: rec_t0 = time.time()
    mouse[:] = [640, 360]
    mark(["show" if cursor0 else "hide"]); mark(["m1", 640, 360])
def rec_stop(name):
    global rec
    if not rec: return
    time.sleep(0.8); rec.stdin.write(b"q"); rec.stdin.flush(); rec.wait(timeout=30); rec = None
    json.dump(mlog, open(f"{out}/{name}.mouse.json", "w"))

t0 = time.time(); ok = False
while time.time() - t0 < 420:
    if cl.poll() is not None: print("client terminato, codice", cl.returncode); break
    if join_seen(): ok = True; break
    time.sleep(3)
print("join:", ok, "dopo %ds" % (time.time() - t0), flush=True)
rep = {"joined": ok, "steps": []}
if ok:
    sh("xdotool", "mousemove", "640", "360"); time.sleep(15)   # caricamento chunk su llvmpipe
    for i, st in enumerate(scen["steps"], 1):
        try:
            if st.get("cmd"): say(st["cmd"])
            if st.get("con"): con(st["con"])
            if st.get("key"): sh("xdotool", "key", st["key"])
            for a in st.get("pre", []): act(a)
            if st.get("rec") == "start" or st.get("clip"): rec_start(st["name"], st.get("cursor0", True))
            for a in st.get("actions", []): act(a)
            if st.get("rec") == "stop" or st.get("clip"): rec_stop(st["name"] if st.get("clip") else "")
            for a in st.get("post", []): act(a)
        except Exception as e:
            print("ERRORE nel passo", st.get("name"), e, flush=True)
            try: rec_stop(st.get("name", "x"))
            except Exception: pass
        time.sleep(st.get("wait", 2))
        if st.get("gui"): sh("xdotool", "mousemove", "1270", "715"); time.sleep(0.8)
        if st.get("noshot"): rep["steps"].append({"name": st["name"], "shot": "-"}); print(i, st["name"], flush=True); continue
        how = shot("%02d_%s" % (i, st["name"])); rep["steps"].append({"name": st["name"], "shot": how}); print(i, st["name"], how, flush=True)
shutil.copy(MC + "/logs/latest.log", out + "/client-latest.log") if os.path.exists(MC + "/logs/latest.log") else None
json.dump(rep, open(out + "/client-result.json", "w"))
cl.terminate(); xvfb.terminate()
sys.exit(0 if ok else 1)
