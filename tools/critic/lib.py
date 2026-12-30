"""Drives Daftar on an emulator for the critic: taps, reads the screen, writes down what it saw. Invented data only."""
import datetime, os, pathlib, re, subprocess, sys, time, traceback
import xml.etree.ElementTree as ET

APP = "dev.ahmedashraaff.daftar"
OUT = pathlib.Path(os.environ.get("OUT", "out")); OUT.mkdir(parents=True, exist_ok=True)
LOG = open(OUT / "log.txt", "a", encoding="utf-8")
W, H = 1080, 2400

class Miss(Exception): pass

def log(*a):
    line = " ".join(str(x) for x in a); print(line, flush=True); LOG.write(line + "\n"); LOG.flush()
def adb(*a, t=90):
    try: r = subprocess.run(["adb", *a], capture_output=True, timeout=t)
    except subprocess.TimeoutExpired: return "TIMEOUT"
    return (r.stdout + r.stderr).decode("utf-8", "replace")
def sh(c, t=90): return adb("shell", c, t=t)
def clean(t): return re.sub("[\u2066-\u2069\u200e\u200f\u200b]", "", t or "").replace("\xa0", " ").strip()

class Node:
    def __init__(s, e):
        s.text, s.desc = clean(e.get("text")), clean(e.get("content-desc"))
        s.name = s.text or s.desc
        s.a = e.attrib
        s.x1, s.y1, s.x2, s.y2 = map(int, re.findall(r"\d+", e.get("bounds")))
        s.x, s.y = (s.x1 + s.x2) // 2, (s.y1 + s.y2) // 2
    def on(s, k): return s.a.get(k) == "true"
    def __str__(s):
        marks = ("*" if s.on("checked") or s.on("selected") else "") + ("" if s.on("enabled") else "(off)")
        return s.name + marks

def nodes():
    for _ in range(8):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
        raw = subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui.xml"], capture_output=True).stdout
        try: root = ET.fromstring(raw)
        except ET.ParseError: time.sleep(1); continue
        found = [Node(e) for e in root.iter("node") if e.get("bounds")]
        return [n for n in found if n.x2 > n.x1 and n.y2 > n.y1]
    return []
def named(): return [n for n in nodes() if n.name and n.a.get("package") != "com.android.systemui"]
def texts(): return [n.name for n in named()]
def shot(name):
    p = OUT / f"{name}.png"
    p.write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
def look(name, pic=True):
    now = named()
    log(f"  [{name}]", " | ".join(str(n) for n in now)[:2500])
    if pic: shot(name)
    return [n.name for n in now]

BAD = []
def check(ok, what):
    log("  OK " if ok else "  BAD", what)
    if not ok: BAD.append(what); shot("bad-" + re.sub(r"\W+", "-", what)[:50])
    return ok
def has(what, *want, wait=6):
    now = []
    for _ in range(wait):
        now = texts()
        if all(any(w.lower() in t.lower() for t in now) for w in want): return check(True, f"{what}: {want}")
        time.sleep(1)
    return check(False, f"{what}: wanted {want}, on: {' | '.join(now)[:900]}")
def lacks(what, *no):
    now = texts(); there = [w for w in no if any(w.lower() in t.lower() for t in now)]
    return check(not there, f"{what}: should not show {no}" + (f", shows {there} on {' | '.join(now)[:600]}" if there else ""))

def at(x, y, wait=1.2): sh(f"input tap {x} {y}"); time.sleep(wait)
def down(): sh(f"input swipe 540 1700 540 1000 300"); time.sleep(0.8)
def up(): sh(f"input swipe 540 1000 540 1700 300"); time.sleep(0.8)
def find(name, part=False, last=False, scroll=5, tries=4, minY=0):
    for i in range(tries + scroll):
        ns = [n for n in nodes() if n.y >= minY]
        hit = [n for n in ns if (part and name.lower() in n.name.lower()) or n.name.lower() == name.lower() or n.desc.lower() == name.lower()]
        if hit: return hit[-1 if last else 0]
        if i >= tries - 2 and scroll and i - tries + 2 < scroll: down()
        else: time.sleep(0.8)
    raise Miss(f"no {name!r}, on: {' | '.join(texts())[:900]}")
def tap(name, wait=1.4, **k):
    n = find(name, **k); at(n.x, n.y, wait); return n
def is_there(name, part=False): return any((part and name.lower() in t.lower()) or t.lower() == name.lower() for t in texts())
def back(wait=1.2): sh("input keyevent BACK"); time.sleep(wait)
def home_key(): sh("input keyevent HOME"); time.sleep(1.5)
def typ(text): sh("input text '" + text.replace(" ", "%s").replace("'", "") + "'"); time.sleep(0.8)
KEYS = {"+": "Plus", "-": "Minus", "*": "Times", "/": "Divided by", ".": "Point"}
def digits(s):
    pos = {n.name: (n.x, n.y) for n in nodes()}
    low = {n.name: (n.x, n.y) for n in nodes() if n.y > H * 0.4}
    pos.update(low)
    for c in s:
        k = KEYS.get(c, c)
        if k not in pos: raise Miss(f"no key {k}: {list(pos)[:60]}")
        sh(f"input tap {pos[k][0]} {pos[k][1]}"); time.sleep(0.15)
    time.sleep(0.5)
def field(label, text):
    """Types into a form line. Its label is its description too."""
    n = [x for x in nodes() if x.name == label or x.desc == label]
    if not n: n = [find(label)]
    e = [x for x in nodes() if x.a.get("class", "").endswith("EditText") and (x.desc == label or abs(x.y - n[0].y) < 60)]
    at((e or n)[0].x, (e or n)[0].y); typ(text)

def start(*more, wait=3): sh(f"am start -n {APP}/.ui.MainActivity " + " ".join(more)); time.sleep(wait)
def kill(): sh(f"am force-stop {APP}"); time.sleep(0.5)
def restart(): kill(); start(wait=4)
def route(r): start("--es", "route", r)
def front(): return re.sub(r"\s+", " ", sh("dumpsys activity activities | grep -m1 ResumedActivity"))
def crashes():
    c = adb("logcat", "-b", "crash", "-d")
    if APP in c:
        ls = [re.sub(r"^.*AndroidRuntime: ", "", l) for l in c.splitlines()]; i = max((k for k, l in enumerate(ls) if "FATAL" in l), default=0); check(False, "CRASH " + " / ".join([l for l in ls[i:] if "Caused" in l or "daftar" in l or ls[i:].index(l) < 14][:40])); adb("logcat", "-b", "crash", "-c"); return True
    return False
def grant(*p):
    for x in p: sh(f"pm grant {APP} android.permission.{x}")
SMS = ("READ_SMS", "RECEIVE_SMS", "POST_NOTIFICATIONS")
def fresh(lang="English", perms=()):
    sh(f"pm clear {APP}"); time.sleep(1); grant(*perms); start(wait=5); tap(lang, scroll=0)
    time.sleep(2)
    for w in ("Not now", "Next", "ليس الآن", "التالي"):
        if is_there(w): tap(w, scroll=0); break
    else:
        if is_there("Allow"): at(540, 2180)
    time.sleep(2)
def tab(name): tap(name, last=True, scroll=0)
def settings(row=None):
    restart(); tap("Settings", scroll=0)
    if row: tap(row)
def add(amount, where=None, category=None, kind=None, account=None, save=True):
    tap("Add transaction", scroll=0)
    digits(amount)
    if kind: tap("Close the keypad", scroll=0); tap(kind, scroll=0)
    elif where or category or account: tap("Close the keypad", scroll=0)
    if category: tap("Category", scroll=0); tap(category)
    if account: tap("Cash", scroll=0); tap(account)
    if where: field("From" if kind == "Received" else "Where", where); back()
    if save:
        if is_there("Close the keypad"): tap("Close the keypad", scroll=0)
        tap("Save", scroll=0); time.sleep(1)

# Notifications
def notes():
    d = sh("dumpsys notification --noredact")
    out = []
    for rec in re.split(r"NotificationRecord\(", d)[1:]:
        if APP not in rec[:300]: continue
        g = lambda k: clean((re.search(rf"android\.{k}=(?:String|SpannableString|Builder|CharSequence) \((.*?)\)\n", rec, re.S) or [None, ""])[1])
        acts = [clean(x) for x in re.findall(r'\[\d+\] "(.*?)" ->', rec)]
        ch = (re.search(r"channel=(\w+)", rec) or [None, "?"])[1]
        item = (ch, g("title"), g("text"), tuple(acts))
        if item not in out: out.append(item)
    return out
def shade():
    sh("cmd statusbar expand-notifications"); time.sleep(2)
def shade_nodes(): return [n for n in nodes() if n.name]
def shade_tap(name, part=False):
    for _ in range(3):
        hit = [n for n in shade_nodes() if n.name.lower() == name.lower() or (part and name.lower() in n.name.lower())]
        if hit: at(hit[0].x, hit[0].y, 2); return True
        ex = [n for n in shade_nodes() if n.desc.lower() == "expand"]
        if ex: at(ex[0].x, ex[0].y, 1.5)
        else: time.sleep(1)
    log("   shade:", " | ".join(n.name for n in shade_nodes())[:900]); return False
def close_shade(): sh("cmd statusbar collapse"); time.sleep(1)
def clear_notes(): sh("service call notification 1"); 

# SMS, as the network would bring it
def _bcd(s): return "".join(b + a for a, b in zip(s[::2], s[1::2]))
def _gsm7(s):
    bits = "".join(format(ord(c), "07b")[::-1] for c in s); bits += "0" * (-len(bits) % 8)
    return "".join("%02X" % int(bits[i:i + 8][::-1], 2) for i in range(0, len(bits), 8))
_ref = [1]
def sms(sender, text, wait=4):
    now = datetime.datetime.strptime(sh("date +%y%m%d%H%M%S").strip(), "%y%m%d%H%M%S")
    packed = _gsm7(sender); oa = "%02X" % ((len(sender) * 7 + 3) // 4) + "D0" + packed
    ts = _bcd(now.strftime("%y%m%d%H%M%S")) + "80"  # +2 hours: 08 quarters, nibbles swapped
    u = text.encode("utf-16-be"); parts = [u[i:i + 132] for i in range(0, len(u), 132)]
    _ref[0] = (_ref[0] + 1) % 250; pdus = []
    for i, p in enumerate(parts):
        if len(parts) == 1: first, ud = "04", p.hex().upper()
        else: first, ud = "44", "050003%02X%02X%02X" % (_ref[0], len(parts), i + 1) + p.hex().upper()
        pdus.append("00" + first + oa + "0008" + ts + "%02X" % (len(ud) // 2) + ud)
    sender_dex(); ms = sh("date +%s").strip() + "000"; body = text.replace("'", "")
    sh(f"content insert --uri content://sms/inbox --bind address:s:'{sender}' --bind body:s:'{body}' --bind date:l:{ms} --bind date_sent:l:{ms} --bind type:i:1 --bind read:i:1")
    r = sh(f"CLASSPATH=/data/local/tmp/sms.jar app_process / SendSms {APP} " + " ".join(pdus))
    if "sent" not in r: log("   sms failed:", r[-600:])
    time.sleep(wait)
_dex = []
def sender_dex():
    "Builds the little sender once and puts it on the emulator"
    if _dex: return
    import glob, tempfile
    home = os.environ["ANDROID_HOME"]; here = pathlib.Path(__file__).parent; d = tempfile.mkdtemp()
    jar = sorted(glob.glob(home + "/platforms/android-3[4-6]/android.jar"))[-1]; d8 = sorted(glob.glob(home + "/build-tools/*/d8"))[-1]
    for c in (["javac", "-source", "11", "-target", "11", "-cp", jar, "-d", d, str(here / "SendSms.java")], [d8, "--lib", jar, "--output", d + "/sms.jar", d + "/SendSms.class"]):
        r = subprocess.run(c, capture_output=True, text=True)
        if r.returncode: log("  build:", r.stdout[-500:], r.stderr[-800:])
    adb("push", d + "/sms.jar", "/data/local/tmp/sms.jar"); _dex.append(1)
def today(fmt="%d/%m", days=0):
    now = datetime.datetime.strptime(sh("date +%Y%m%d%H%M%S").strip(), "%Y%m%d%H%M%S")
    return (now + datetime.timedelta(days=days)).strftime(fmt)
def bank(amount, shop, left, last4="2468", days=0): # Invented, in Crédit Agricole Egypt's wording
    sms("CA-Egypt", f"خصم {amount} جم  من حساب ***{last4} فى {today(days=days)} {shop} الرصيد المتاح جم {left} يمكنك")
def instapay_in(amount, who, ref="100000000002"):
    sms("BanK-AlAhly", f"تم إضافة تحويل لحظي لحسابكم رقم 8765 بمبلغ {amount} جم من {who} رقم مرجعي {ref} يوم {today('%m-%d')} الساعة {today('%H:%M')}")

# Time and background work
def clock(text):
    """Sets the phone's clock, such as '2026-12-31 09:05'."""
    d = datetime.datetime.strptime(text, "%Y-%m-%d %H:%M"); sh("settings put global auto_time 0")
    log("  clock:", sh("date " + d.strftime("%m%d%H%M%Y.00")).strip()); sh("am broadcast -a android.intent.action.TIME_SET"); time.sleep(2)
def run_jobs():
    "Work is planned by time since start, which a moved clock doesn't touch, so the app is started again as after a restart of the phone"
    restart(); time.sleep(5)

def undo_now(name, what, press=True, **k):
    "Taps, and at once looks for Undo, which only stays a few seconds"
    tap(name, wait=0.3, **k); u = [n for n in nodes() if n.name == "Undo"]; check(u, f"undo offered: {what}")
    if u and press: at(u[0].x, u[0].y, 2)
CASES = []
def case(f): CASES.append(f); return f
def main(only=None):
    adb("root"); time.sleep(4); adb("wait-for-device")
    sh("settings put global window_animation_scale 0; settings put global transition_animation_scale 0")
    for f in CASES:
        if only and f.__name__ not in only: continue
        log(f"\n=== {f.__name__}: {(f.__doc__ or '').strip()}"); t = time.time()
        try: f()
        except Miss as e: check(False, f"{f.__name__} stopped: {e}")
        except Exception as e: check(False, f"{f.__name__} broke: {type(e).__name__} {e}"); log(traceback.format_exc()[-1200:])
        close_shade(); crashes(); log(f"  ({time.time() - t:.0f} s)")
    log(f"\n{len(BAD)} BAD"); [log(" -", b[:400]) for b in BAD]
