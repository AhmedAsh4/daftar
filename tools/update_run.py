"""Installs 0.4.0 on an emulator, lets it read a bank message, then installs the new version over it."""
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
    print(f"::notice title=Update, {name}::{' | '.join(texts)}")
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
print("::notice title=Messages in the inbox::" + " ".join((seen.stdout + seen.stderr + " insert: " + put.stdout + put.stderr).split())[:600])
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
print(f"::notice title=0.4.0, set up::{' | '.join(path)}")
time.sleep(15)
tap("Transactions"); screen("0.4.0 has the payment", ["245.50"])
adb("shell", "am", "force-stop", APP); adb("logcat", "-b", "crash", "-c", check=False)
print("::notice title=Installed over it::" + adb("install", "-r", sys.argv[2]).strip().replace("\n", " "))
adb("shell", "am", "start", "-n", f"{APP}/.ui.MainActivity"); time.sleep(8)
if crashes(): sys.exit("::error title=Update::" + crashes()[:900].replace("\n", " | "))
screen("Home after the update", ["Transactions", "Review", "Budgets"])
for tab in ("Transactions", "Review", "Budgets", "Home"):
    tap(tab)
    print(f"::notice title=After the update, {tab}::{' | '.join(n[0] for n in nodes())[:900]}")
tap("Transactions"); screen("the payment is still there", ["245.50"])
def opens(steps, shows):
    """Goes there from Home, and fails if the app is gone."""
    adb("shell", "am", "force-stop", APP); adb("shell", "am", "start", "-n", f"{APP}/.ui.MainActivity"); time.sleep(5)
    for step in steps:
        for _ in range(5):
            if any(n[0].lower() == step.lower() for n in nodes()): break
            adb("shell", "input", "swipe", "500", "1700", "500", "900"); time.sleep(1)
        tap(step)
    print(f"::notice title={' > '.join(steps)}::{' | '.join(n[0] for n in nodes())[:900]}")
    if crashes(): sys.exit("::error title=Update::" + crashes()[:900].replace("\n", " | "))
    if not any(shows in n[0] for n in nodes()): sys.exit(f"::error title=Update::{steps} does not show {shows}")
opens(["Spent"], "245.50")
opens(["Settings"], "Language")
opens(["Settings", "Import"], "Choose the file")
opens(["Add transaction"], "Save")
print("::notice title=Version::" + " ".join(re.findall(r"version(?:Name|Code)=\S+", adb("shell", "dumpsys", "package", APP))[:2]))
if crashes(): sys.exit("::error title=Update::" + crashes()[:900].replace("\n", " | "))
print("::notice title=Update::OK")
