"""Installs 0.5.0 on an emulator, lets it read bank messages, then installs the new version over it."""
import datetime, re, subprocess, sys, time

APP = "dev.ahmedashraaff.daftar"

def adb(*a, check=True):
    r = subprocess.run(["adb", *a], capture_output=True, text=True)
    if check and r.returncode: sys.exit(f"::error title=Update::{a}: {r.stderr[:300]}")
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
    sys.exit(f"::error title=Update::no {name!r} on: {[n[0] for n in nodes()]}")

def screen(name, has=(), lacks=()):
    for _ in range(12):
        texts = [n[0] for n in nodes()]
        if all(any(h in t for t in texts) for h in has): break
        time.sleep(1)
    print(f"{name}: {' | '.join(texts)}")
    bad = [h for h in has if not any(h in t for t in texts)] + [f"not {l}" for l in lacks if any(l in t for t in texts)]
    if bad: sys.exit(f"::error title=Update::{name}: expected {bad}")

adb("root", check=False); time.sleep(4); adb("wait-for-device")
yesterday = datetime.datetime.now() - datetime.timedelta(days=1)
text = f"خصم 245.50 جم  من حساب ***4321 في {yesterday:%d/%m} TEST MARKET الرصيد المتاح جم 9,754.50 يمكنك متابعة"
at = int(yesterday.timestamp() * 1000)
def inbox(): return subprocess.run(["adb", "shell", "content query --uri content://sms/inbox --projection address:date"], capture_output=True, text=True)
adb("shell", "appops set com.android.shell WRITE_SMS allow", check=False); adb("shell", "appops set --uid 0 WRITE_SMS allow", check=False)
put = subprocess.run(["adb", "shell", f"content insert --uri content://sms/inbox --bind address:s:CA-Egypt --bind body:s:'{text}' --bind date:l:{at} --bind date_sent:l:{at} --bind type:i:1 --bind read:i:1"], capture_output=True, text=True)
seen = inbox()
print("inbox: " + " ".join((seen.stdout + seen.stderr + " insert: " + put.stdout + put.stderr).split())[:600])
if "CA-Egypt" not in seen.stdout: sys.exit("::error title=Update::the message is not in the inbox")

def crashes(): return adb("logcat", "-b", "crash", "-d", check=False).strip()
adb("uninstall", APP, check=False)
adb("install", "-g", sys.argv[1])
adb("shell", "am", "start", "-n", f"{APP}/.ui.MainActivity")
tap("English")
path = []
for _ in range(12):
    time.sleep(2)
    texts = [n[0] for n in nodes()]
    path.append(texts[0] if texts else "?")
    if "Review" in texts and "Budgets" in texts: break
    for name in ("Not now", "Next"):
        if name in texts: tap(name); break
print(f"0.5.0, set up: {' | '.join(path)}")
def find(name):
    for _ in range(5):
        if any(n[0].lower() == name.lower() for n in nodes()): return
        adb("shell", "input", "swipe", "500", "1700", "500", "900"); time.sleep(1)
def layout():
    """The number of the database's layout is encrypted with the rest, so only its size is told."""
    return adb("shell", f"ls -l /data/data/{APP}/databases", check=False).strip().replace("\n", " | ")
tap("Settings"); find("Import"); tap("Import"); tap("Last 90 days of messages"); tap("Add"); time.sleep(10)
adb("shell", "am", "force-stop", APP); adb("shell", "am", "start", "-n", f"{APP}/.ui.MainActivity"); time.sleep(5)
adb("emu", "sms", "send", "19123", "Purchase of EGP 120.00 at Corner Cafe on card 9082"); time.sleep(5)
tap("Transactions"); screen("0.5.0 has the payment", ["245.50"])
tap("Review"); screen("0.5.0 has the question", ["120"])
tap("Home"); screen("0.5.0 Home", ["9,754"])
print("::notice title=Files before::" + layout())
# What a phone with the message reading model would have. The app's own user owns it.
owner = adb("shell", f"stat -c %U /data/data/{APP}/files").strip()
adb("shell", f"mkdir -p /data/data/{APP}/files/models && head -c 1000000 /dev/zero > /data/data/{APP}/files/models/reader.gguf && chown -R {owner}:{owner} /data/data/{APP}/files/models && restorecon -R /data/data/{APP}/files/models")
def models(): return adb("shell", f"ls /data/data/{APP}/files/models", check=False).split()
print(f"::notice title=Models before::{models()}")
adb("shell", "am", "force-stop", APP); adb("logcat", "-b", "crash", "-c", check=False)
print("::notice title=Installed over it::" + adb("install", "-r", sys.argv[2]).strip().replace("\n", " "))
adb("shell", "am", "start", "-n", f"{APP}/.ui.MainActivity"); time.sleep(8)
if crashes(): sys.exit("::error title=Update::" + crashes()[:900].replace("\n", " | "))
screen("Home after the update", ["Transactions", "Review", "Budgets"])
for tab in ("Transactions", "Review", "Budgets", "Home"):
    tap(tab)
    print(f"after the update, {tab}: {' | '.join(n[0] for n in nodes())[:900]}")
tap("Transactions"); screen("the payment is still there", ["245.50"])
tap("Review"); screen("the question is still there", ["120"])
tap("Home"); screen("the balance is still there", ["9,754"])
print("::notice title=Files after::" + layout())
print(f"::notice title=Models after::{models()}")
if "reader.gguf" in models(): sys.exit("::error title=Update::the old model is still there")
def opens(steps, shows):
    """Goes there from Home, and fails if the app is gone."""
    adb("shell", "am", "force-stop", APP); adb("shell", "am", "start", "-n", f"{APP}/.ui.MainActivity"); time.sleep(5)
    for step in steps:
        for _ in range(5):
            if any(n[0].lower() == step.lower() for n in nodes()): break
            adb("shell", "input", "swipe", "500", "1700", "500", "900"); time.sleep(1)
        tap(step)
    print(f"{' > '.join(steps)}: {' | '.join(n[0] for n in nodes())[:900]}")
    if crashes(): sys.exit("::error title=Update::" + crashes()[:900].replace("\n", " | "))
    if not any(shows in n[0] for n in nodes()): sys.exit(f"::error title=Update::{steps} does not show {shows}")
opens(["Spent"], "245.50")
print("::notice title=Records::the payment, the question and the balance are all there after the update")
opens(["Settings"], "Categories")
opens(["Settings", "Import"], "Choose the file")
opens(["Settings", "Offline models"], "Voice entry")
adb("shell", "pm", "grant", APP, "android.permission.RECORD_AUDIO", check=False)
opens(["Add transaction"], "Speak")
opens(["Add transaction", "Speak"], "Download")
print("::notice title=Voice offered::" + " | ".join(n[0] for n in nodes())[:300])
tap(next(n[0] for n in nodes() if n[0].startswith("Download ")))
for _ in range(60):
    texts = [n[0] for n in nodes()]
    if "Speak" in texts and "Cancel" in texts and not any(t.startswith("Download ") for t in texts): break
    time.sleep(1)
else: sys.exit(f"::error title=Update::the voice model never came: {texts}")
tap("Speak"); texts = [n[0] for n in nodes()]
if "Stop" not in texts: sys.exit(f"::error title=Update::it does not listen: {texts}")
tap("Stop"); time.sleep(6); print("::notice title=After speaking, to a silent microphone::" + " | ".join(n[0] for n in nodes())[:300])
print(f"::notice title=Models with voice::{models()}")
print("::notice title=Version::" + " ".join(re.findall(r"version(?:Name|Code)=\S+", adb("shell", "dumpsys", "package", APP))[:2]))
if crashes(): sys.exit("::error title=Update::" + crashes()[:900].replace("\n", " | "))
print("::notice title=Update::OK")
