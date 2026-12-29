"""Taps the microphone on the Add screen of a fresh Daftar, with no voice model yet."""
import re, subprocess, sys, time

APP = "dev.ahmedashraaff.daftar"

def adb(*a, check=True):
    r = subprocess.run(["adb", *a], capture_output=True, text=True)
    if check and r.returncode: sys.exit(f"::error title=Voice::{a}: {r.stderr[:300]}")
    return r.stdout

def nodes():
    for _ in range(6):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
        found = re.findall(r'text="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', adb("shell", "cat", "/sdcard/ui.xml", check=False))
        if found: return [(t or d, (int(a) + int(c)) // 2, (int(b) + int(e)) // 2) for t, d, a, b, c, e in found if t or d]
        time.sleep(1)
    return []

def tap(name, times=15):
    for _ in range(times):
        for text, x, y in nodes():
            if text.lower() == name.lower():
                adb("shell", "input", "tap", str(x), str(y)); time.sleep(2); return
        time.sleep(1)
    sys.exit(f"::error title=Voice::no {name!r} on: {[n[0] for n in nodes()]}")

def screen(name, has=(), lacks=()):
    for _ in range(12):
        texts = [n[0] for n in nodes()]
        if all(any(h in t for t in texts) for h in has): break
        time.sleep(1)
    print(f"::notice title=Voice, {name}::{' | '.join(texts)}")
    bad = [h for h in has if not any(h in t for t in texts)] + [f"not {l}" for l in lacks if any(l in t for t in texts)]
    if bad: sys.exit(f"::error title=Voice::{name}: expected {bad}")


import pathlib
shots = pathlib.Path("shots"); shots.mkdir(exist_ok=True); (shots / "README.md").write_text("Pictures from an emulator with invented data.\n")

def shot(name):
    (shots / f"{name}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)

def clean(t): return re.sub("[\u2066-\u2069\xa0]", "", t)
def texts(): return [clean(n[0]) for n in nodes()]
def pid(): return adb("shell", "pidof", APP, check=False).strip()
def tap_any(*names):
    for _ in range(15):
        for t, x, y in nodes():
            if clean(t).lower() in [n.lower() for n in names]: adb("shell", "input", "tap", str(x), str(y)); return clean(t)
        time.sleep(1)
    shot("lost"); sys.exit(f"::error title=Voice::none of {names} on: {texts()}")

print("::notice title=Heard on the emulator::" + " ".join(subprocess.run(["adb", "logcat", "-d", "-s", "DaftarHeard:I"], capture_output=True, text=True).stdout.split("\n")[-11:])[:3000])
adb("uninstall", APP, check=False); adb("install", sys.argv[1])
adb("shell", "cmd", "uimode", "night", "yes")
adb("shell", "am", "start", "-n", f"{APP}/.ui.MainActivity")
tap("English"); tap("Not now"); time.sleep(3); shot("home")
before = pid()
tap_any("Add transaction", "Add"); time.sleep(2); shot("add")
print("::notice title=Add screen::" + " | ".join(texts()))
tap_any("Close", "Speak") if "Speak" not in texts() else tap_any("Speak")
time.sleep(2); shot("offer"); print("::notice title=After a tap on the microphone::" + " | ".join(texts()))
download = next((t for t in texts() if t.startswith("Download ")), None)
if not download: sys.exit("::error title=Voice::no download offered")
tap_any(download); time.sleep(0.3); shot("coming"); print("::notice title=While it comes::" + " | ".join(texts()))
for _ in range(60):
    now = texts()
    if "Speak" in now and "Cancel" in now and not any(t.startswith("Download ") for t in now): break
    time.sleep(1)
else: shot("stuck"); sys.exit("::error title=Voice::it never became ready: " + " | ".join(texts()))
shot("ready"); print("::notice title=Ready::" + " | ".join(texts()))
tap_any("Speak"); time.sleep(2); shot("permission"); asked = texts(); print("::notice title=Permission::" + " | ".join(asked))
tap_any("While using the app"); time.sleep(1.2); shot("listening"); print("::notice title=Listening::" + " | ".join(texts()))
stop = next(((x, y) for t, x, y in nodes() if clean(t) == "Stop"), None)
subprocess.run(["paplay", "voice/1.wav"]); time.sleep(1)
if stop: adb("shell", "input", "tap", str(stop[0]), str(stop[1]))
time.sleep(6); shot("after"); print("::notice title=Afterwards::" + " | ".join(texts()))
if pid() != before: sys.exit("::error title=Voice::the app ended")
tap_any("Speak"); time.sleep(1); print("::notice title=The next tap::" + " | ".join(texts())); shot("again")
time.sleep(3)
adb("shell", "input", "keyevent", "BACK"); time.sleep(1)
errors = adb("logcat", "-d", "-s", "AndroidRuntime:E", "Daftar:W", check=False)
print("::notice title=Log::" + " ".join(errors.split("\n")[-8:])[:900])
