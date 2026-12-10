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
def say(text):
    sh("xdotool", "key", "slash" if text.startswith("/") else "t"); time.sleep(0.6)
    sh("xdotool", "type", "--delay", "40", text[1:] if text.startswith("/") else text); time.sleep(0.4)
    sh("xdotool", "key", "Return")

rec = None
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
        if st.get("cmd"): say(st["cmd"])
        if st.get("key"): sh("xdotool", "key", st["key"])
        if st.get("rec") == "start":
            rec = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-f", "x11grab", "-framerate", "20", "-video_size", "1280x720",
                                    "-i", ":99", "-c:v", "libx264", "-preset", "veryfast", "-crf", "30", "-pix_fmt", "yuv420p",
                                    f"{out}/{st['name']}.mp4"], env=env, stdin=subprocess.PIPE)
        for a in st.get("actions", []):
            d = a["do"]
            if d == "look":   # muove la visuale a piccoli passi (mouse catturato dal gioco)
                n = a.get("steps", 20)
                for _ in range(n):
                    sh("xdotool", "mousemove_relative", "--", str(a.get("dx", 0)), str(a.get("dy", 0))); time.sleep(a.get("gap", 0.05))
            elif d == "click":
                for _ in range(a.get("n", 1)):
                    sh("xdotool", "click", str(a.get("button", 3))); time.sleep(a.get("gap", 0.7))
            elif d == "keydown": sh("xdotool", "keydown", a["key"])
            elif d == "keyup": sh("xdotool", "keyup", a["key"])
            elif d == "key": sh("xdotool", "key", a["key"])
            elif d == "sleep": time.sleep(a.get("s", 1))
        if st.get("rec") == "stop" and rec:
            time.sleep(1); rec.stdin.write(b"q"); rec.stdin.flush(); rec.wait(timeout=30); rec = None
        time.sleep(st.get("wait", 2) + 2)
        if st.get("gui"): sh("xdotool", "mousemove", "1270", "715"); time.sleep(0.8)   # via il mouse dagli slot (niente tooltip)
        how = shot("%02d_%s" % (i, st["name"])); rep["steps"].append({"name": st["name"], "shot": how}); print(i, st["name"], how, flush=True)
shutil.copy(MC + "/logs/latest.log", out + "/client-latest.log") if os.path.exists(MC + "/logs/latest.log") else None
json.dump(rep, open(out + "/client-result.json", "w"))
cl.terminate(); xvfb.terminate()
sys.exit(0 if ok else 1)
