"""Shows on an emulator that Home tiles opens, before and after, and that the update keeps what notifications brought in.
Usage: settings_run.py OLD.apk NEW.apk"""
import pathlib, re, subprocess, sys, time

APP = "dev.ahmedashraaff.daftar"
shots = pathlib.Path("shots"); shots.mkdir(exist_ok=True)

def adb(*a, check=False):
    r = subprocess.run(["adb", *a], capture_output=True, text=True)
    if check and r.returncode: sys.exit(f"::error title=Settings::{a}: {(r.stdout + r.stderr)[:300]}")
    return r.stdout + r.stderr
def clean(t): return re.sub("[\u2066-\u2069\u200e\u200f]", "", t).replace("\xa0", " ")
def nodes():
    for _ in range(6):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        found = re.findall(r'text="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', adb("shell", "cat", "/sdcard/ui.xml"))
        if found: return [(clean(t or d), (int(a) + int(c)) // 2, (int(b) + int(e)) // 2) for t, d, a, b, c, e in found if t or d]
        time.sleep(1)
    return []
def texts(): return [n[0] for n in nodes()]
def shot(name): (shots / f"{name}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
def fail(why): shot("lost"); sys.exit(f"::error title=Settings::{why}, on: {texts()}")
def say(title): print(f"::notice title={title}::" + " | ".join(texts())[:700], flush=True)
def tap(name):
    for _ in range(12):
        for text, x, y in nodes():
            if text.lower() == name.lower(): adb("shell", "input", "tap", str(x), str(y)); time.sleep(2); return
        time.sleep(1)
    fail(f"no {name!r}")
def find(name):
    for _ in range(6):
        if name in texts(): return
        adb("shell", "input", "swipe", "500", "1700", "500", "1100"); time.sleep(1)
    fail(f"no {name!r} further down")
def back(): adb("shell", "input", "keyevent", "BACK"); time.sleep(2)
def expect(title, has=(), lacks=()):
    for _ in range(10):
        now = texts()
        if all(any(h in t for t in now) for h in has) and not any(l in now for l in lacks): break
        time.sleep(1)
    else: fail(f"{title}: expected {has} and not {lacks}")
    say(title)
def start(*more): adb("shell", "am", "start", "-n", f"{APP}/.ui.MainActivity", *more); time.sleep(5)
def crashes():
    log = adb("logcat", "-b", "crash", "-d").strip()
    if APP in log: sys.exit("::error title=Settings::" + log[:900].replace("\n", " | "))

adb("root"); time.sleep(4); adb("wait-for-device"); adb("shell", "cmd", "uimode", "night", "yes")
old, new = sys.argv[1:]
adb("install", "-g", old, check=True); start(); tap("English"); tap("Next") if "Next" in texts() else tap("Not now")
time.sleep(3); say("Before: Home")

# A payment from another app's notification, as an older version recorded it. The shell stands in for the app.
adb("shell", "am", "force-stop", APP)
prefs = f"/data/data/{APP}/shared_prefs/settings.xml"
xml = adb("shell", "cat", prefs).replace("</map>", '<set name="notificationApps"><string>com.android.shell</string><string>root</string></set></map>')
pathlib.Path("settings.xml").write_text(xml); adb("push", "settings.xml", "/data/local/tmp/settings.xml"); adb("shell", f"cat /data/local/tmp/settings.xml > {prefs}")
adb("shell", "cmd", "notification", "allow_listener", f"{APP}/{APP}.capture.NotificationRecorder")
start(); adb("shell", "su shell cmd notification post -t Payment paid 'Purchase of EGP 70.00 at Corner Cafe on card 9082'"); time.sleep(6)
print("::notice title=Reads notifications::" + adb("shell", "settings get secure enabled_notification_listeners; grep -c shell " + prefs + "; dumpsys notification | grep -m3 -E 'pkg=(root|com.android.shell)'").replace("\n", " | ")[:700])
tap("Review"); expect("Before: a payment from a notification", ["70.00"]); tap("Home")

tap("Settings"); find("Home tiles"); shot("before-settings")
tap("Home tiles"); time.sleep(2)
now = texts(); say("Before: after a tap on Home tiles")
print(f"::notice title=Before::{'still on Settings, as Ahmed saw' if 'Home tiles' in now else 'NOT REPRODUCED'}")
crashes()

print("::notice title=Installed over it::" + adb("install", "-r", new, check=True).strip().replace("\n", " "))
start()
tap("Review"); expect("After: the payment from a notification is still there", ["70.00"]); shot("after-old-notification"); tap("Home")
expect("After: Home", ["Transactions"], ["Daftar can no longer read app notifications"])
tap("Settings"); find("Home tiles"); expect("After: Settings", ["Ignored messages", "Home tiles"], ["Banks and apps"]); shot("after-settings")
tap("Home tiles"); expect("After: Home tiles", ["Done", "Budgets"], ["Settings", "Back up"]); shot("after-home-tiles")
tap("Done"); expect("After: Done", ["Settings", "Ask Daftar"], ["Done"])
tap("Settings"); find("Home tiles"); tap("Home tiles"); expect("After: Home tiles again", ["Done"], ["Back up"])
back(); expect("After: Back stops arranging", ["Settings", "Ask Daftar"], ["Done"])
back(); time.sleep(1)
front = adb("shell", "dumpsys activity activities | grep -m1 ResumedActivity")
print(f"::notice title=After: Back once more leaves Daftar::{front.strip()}")
if APP in front: fail("Back leads somewhere else")
start(); tap("Settings"); find("Home tiles")
start("--es", "route", "home"); expect("After: an alert that leads Home, from Settings", ["Settings", "Ask Daftar"], ["Back up"])
tap("Ask Daftar"); start("--es", "route", "review"); expect("After: an alert that leads to Review, from Ask", ["70.00"])
tap("Home"); expect("After: Home from there", ["Settings", "Ask Daftar"])
adb("emu", "sms", "send", "19123", "Purchase of EGP 120.00 at Corner Cafe on card 9082"); time.sleep(6)
tap("Review"); expect("After: SMS are still read", ["120.00"])
adb("shell", "su shell cmd notification post -t Payment paid2 'Purchase of EGP 88.00 at Corner Shop on card 9082'"); time.sleep(5)
if any("88.00" in t for t in texts()): fail("a notification was read")
print("::notice title=After::a new notification from the same app is not read")
services = adb("shell", "dumpsys", "package", APP)
print(f"::notice title=Service in the package::{'NotificationRecorder' in services}")
if "NotificationRecorder" in services: fail("the service is still there")
crashes(); print("::notice title=Settings::OK")
