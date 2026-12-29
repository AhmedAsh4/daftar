"""Opens Ask Daftar on a fresh Daftar, downloads the model there and types questions."""
import pathlib, re, subprocess, sys, time

APP = "dev.ahmedashraaff.daftar"
shots = pathlib.Path("shots"); shots.mkdir(exist_ok=True); (shots / "README.md").write_text("Pictures from an emulator with invented data.\n")

def adb(*a):
    return subprocess.run(["adb", *a], capture_output=True, text=True).stdout
def clean(t): return re.sub("[\u2066-\u2069\xa0]", lambda m: " " if m[0] == "\xa0" else "", t)
def nodes():
    for _ in range(6):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        found = re.findall(r'text="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', adb("shell", "cat", "/sdcard/ui.xml"))
        if found: return [(clean(t or d), (int(a) + int(c)) // 2, (int(b) + int(e)) // 2) for t, d, a, b, c, e in found if t or d]
        time.sleep(1)
    return []
def texts(): return [n[0] for n in nodes()]
def shot(name): (shots / f"{name}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
def say(title): print(f"::notice title={title}::" + " | ".join(texts())[:900], flush=True)
def fail(why): shot("lost"); sys.exit(f"::error title=Ask::{why}, on: {texts()}")
def tap(*names, last=False):
    for _ in range(15):
        found = [(t, x, y) for t, x, y in nodes() if t.lower() in [n.lower() for n in names]]
        if found:
            _, x, y = found[-1 if last else 0]
            adb("shell", "input", "tap", str(x), str(y)); time.sleep(1.5); return
        time.sleep(1)
    fail(f"none of {names}")
def ask(question, name, until=60):
    tap("Ask Daftar", last=True)
    adb("shell", "input", "text", question.replace(" ", "%s").replace("?", "\\?")); time.sleep(1)
    if name == "typed1": shot("typing")
    start = time.time(); tap("Ask", last=True)
    while time.time() - start < until:
        now = texts()
        if "Stop" not in now and "Reading your question" not in now: break
    else: fail("never answered")
    time.sleep(1); shot(name); print(f"::notice title={question}::{time.time() - start:.1f} s with looking: " + " | ".join(texts())[:700], flush=True)

adb("install", sys.argv[1]); adb("shell", "cmd", "uimode", "night", "no")
adb("shell", "am", "start", "-n", f"{APP}/.ui.MainActivity"); time.sleep(4)
tap("English"); tap("Not now"); time.sleep(3); shot("home"); say("Home")
before = adb("shell", "pidof", APP).strip()
tap("Add transaction"); say("Add")
tap("7"); tap("8"); tap("Close the keypad"); tap("Where", last=True); adb("shell", "input", "text", "UBER"); time.sleep(1); adb("shell", "input", "keyevent", "BACK"); time.sleep(1); say("Typed 78"); shot("add"); tap("Save"); time.sleep(2); say("Saved")
tap("Ask Daftar"); shot("ready"); say("Ask")
tap("How much did I spend this month?"); shot("spent"); say("Spent"); adb("shell", "input", "keyevent", "BACK"); time.sleep(1)
download = next((t for t in texts() if t.startswith("Download ")), None) or fail("no download offered")
tap(download); time.sleep(1); shot("coming"); say("Coming")
for _ in range(240):
    if "Ask Daftar" in texts(): break
    time.sleep(2)
else: fail("the model never became ready")
shot("have"); say("The model is there")
ask("How much did I spend this month?", "typed1")
ask("saraft kam elshahr elly fat", "typed2")
ask("Can I afford a new laptop?", "typed3")
ask("coffee uber last week or so", "typed4")
ask("how much on uber this month", "typed5")
adb("shell", "input", "keyevent", "BACK"); time.sleep(1); adb("shell", "input", "keyevent", "BACK"); time.sleep(1); say("Back on Home")
if adb("shell", "pidof", APP).strip() != before: fail("the app ended")
print("::notice title=Log::" + " ".join(adb("logcat", "-d", "-s", "AndroidRuntime:E", "Daftar:W").split("\n")[-8:])[:900])
