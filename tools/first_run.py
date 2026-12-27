"""Installs Daftar on an emulator that already has a bank message, and goes through its first run."""
import datetime, re, subprocess, sys, time

APP = "dev.ahmedashraaff.daftar"

def adb(*a, check=True):
    r = subprocess.run(["adb", *a], capture_output=True, text=True)
    if check and r.returncode: sys.exit(f"::error title=First run::{a}: {r.stderr[:300]}")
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
    sys.exit(f"::error title=First run::no {name!r} on: {[n[0] for n in nodes()]}")

def screen(name, has=(), lacks=()):
    for _ in range(12):
        texts = [n[0] for n in nodes()]
        if all(any(h in t for t in texts) for h in has): break
        time.sleep(1)
    print(f"::notice title=First run, {name}::{' | '.join(texts)}")
    bad = [h for h in has if not any(h in t for t in texts)] + [f"not {l}" for l in lacks if any(l in t for t in texts)]
    if bad: sys.exit(f"::error title=First run::{name}: expected {bad}")

adb("root", check=False); time.sleep(4); adb("wait-for-device")
yesterday = datetime.datetime.now() - datetime.timedelta(days=1)
text = f"خصم 245.50 جم  من حساب ***4321 في {yesterday:%d/%m} TEST MARKET الرصيد المتاح جم 9,754.50 يمكنك متابعة"
at = int(yesterday.timestamp() * 1000)
def inbox(): return subprocess.run(["adb", "shell", "content query --uri content://sms/inbox --projection address:date"], capture_output=True, text=True)
adb("shell", "appops set com.android.shell WRITE_SMS allow", check=False); adb("shell", "appops set --uid 0 WRITE_SMS allow", check=False)
put = subprocess.run(["adb", "shell", f"content insert --uri content://sms/inbox --bind address:s:CA-Egypt --bind body:s:'{text}' --bind date:l:{at} --bind date_sent:l:{at} --bind type:i:1 --bind read:i:1"], capture_output=True, text=True)
seen = inbox()
print("::notice title=Messages in the inbox::" + " ".join((seen.stdout + seen.stderr + " insert: " + put.stdout + put.stderr).split())[:600])
if "CA-Egypt" not in seen.stdout: sys.exit("::error title=First run::the message is not in the inbox")
adb("uninstall", APP, check=False)
adb("install", sys.argv[1])
adb("shell", "am", "start", "-n", f"{APP}/.ui.MainActivity")
screen("language", ["English"]); tap("English")
screen("messages", ["Daftar reads your bank", "Everything stays", "Allow", "Not now"]); tap("Allow")
asked = []
for _ in range(8):
    question = next((n[0] for n in nodes() if n[0].startswith("Allow Daftar")), None)
    if question: asked.append(question); tap("Allow")
    elif len(asked) == 2: break
    else: time.sleep(1)
print(f"::notice title=Android asked::{' | '.join(asked)}")
screen("Home at zero", ["Cash"], ["245", "9,754"])
time.sleep(10)
adb("shell", "am", "force-stop", APP); adb("shell", "am", "start", "-n", f"{APP}/.ui.MainActivity"); time.sleep(10)
screen("Home, opened again", ["Cash"], ["245", "9,754"])
sent = subprocess.run(["adb", "emu", "sms", "send", "19123", "Purchase of EGP 120.00 at Corner Cafe on card 9082"], capture_output=True, text=True)
print("::notice title=New message::" + " ".join((sent.stdout + sent.stderr).split())); time.sleep(5)
tap("Review"); screen("Review after a new message", ["120"], ["245"]); tap("Home")
tap("Settings")
for _ in range(2): adb("shell", "input", "swipe", "500", "1700", "500", "900"); time.sleep(1)
tap("Import"); screen("Import", ["Choose the file", "Last 90 days of messages"]); tap("Last 90 days of messages")
screen("the question", ["Add the payments"]); tap("Add"); time.sleep(8)
adb("shell", "input", "keyevent", "BACK"); time.sleep(1); adb("shell", "input", "keyevent", "BACK")
screen("Home with the older payment", ["245.50", "9,754.50", "4321"])
tap("Settings")
for _ in range(2): adb("shell", "input", "swipe", "500", "1700", "500", "900"); time.sleep(1)
tap("Import"); screen("Import afterwards", ["Choose the file"], ["Last 90 days"])
