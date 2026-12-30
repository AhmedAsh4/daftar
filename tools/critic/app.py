from lib import *
import sys

@case
def tiles():
    "Arranging Home: add all, resize, take off, drag, leave"
    fresh(); add("120", where="Lunch", category="Eating out")
    tap("Settings"); tap("Home tiles"); time.sleep(1); look("arranging"); has("arranging opened", "Done")
    for t in ("Latest", "Net worth", "Received", "Vs last month", "Cash in hand", "Top categories", "Coming up"):
        tap(t, last=True, scroll=6)
    up(); up(); up(); look("all-tiles-top"); down(); down(); look("all-tiles-bottom"); up(); up(); up(); up()
    tap("Done"); look("home-all-tiles"); down(); look("home-all-tiles-2"); up(); up()
    for t in ("Net worth", "Cash in hand", "Received", "Vs November"):
        restart()
        try: tap(t, scroll=4); log(f"   tile {t} opens:", " | ".join(texts())[:200])
        except Miss as e: check(False, f"tile {t}: {e}")
    restart(); tap("Received", scroll=4); look("received-filter"); tab("Transactions"); lacks("filter from the tile left on", "Nothing found")
    tab("Home"); tab("Transactions"); look("filter-still-on", pic=False)
    restart(); tap("Settings"); tap("Home tiles"); time.sleep(1); 
    for _ in range(12):
        b = [n for n in nodes() if n.name.startswith("Take ")]
        if not b: break
        at(b[0].x, b[0].y)
    look("no-tiles"); tap("Done"); look("home-without-tiles"); restart(); look("home-without-tiles-restarted", pic=False)

@case
def tile_drag():
    "Dragging a tile with a finger"
    fresh(); add("50", where="A", category="Groceries"); 
    n = find("December", minY=400); sh(f"input draganddrop {n.x} {n.y} {n.x + 60} 420 3500"); time.sleep(2); look("dragged"); 
    if is_there("Done"): tap("Done")
    ns = {x.name: x.y for x in named()}; log("   order now: Spent at", ns.get("Spent"), "Accounts at", ns.get("Accounts"))

@case
def arabic_dark():
    "Language and theme from Settings, all pages again"
    fresh(); add("120", where="Lunch", category="Eating out"); add("300", where="Market", category="Groceries")
    tab("Budgets"); tap("spent"); digits("1000"); tap("Save"); time.sleep(1)
    settings("Theme"); tap("Dark"); time.sleep(2); look("settings-dark"); settings("Language"); tap("العربية"); time.sleep(4); look("settings-ar")
    restart(); look("ar-home"); ts = texts()
    tap("اسأل دفتر", part=True); look("ar-ask"); back()
    for i, t in enumerate(("المعاملات", "المراجعة", "الميزانية")):
        try: tab(t)
        except Miss as e: log("  ", e)
        look(f"ar-tab-{i}")
    restart(); tap("إضافة معاملة"); look("ar-add"); back(); back()
    leftovers = set()
    restart(); tap("الإعدادات"); rows = [t for t in texts()]; log("   rows:", rows)
    for r in ("الحسابات", "التصنيفات", "المدفوعات المتكررة والأقساط", "أسعار العملات", "نماذج تعمل دون إنترنت", "سؤال المساء عن النقدي", "الرسائل المتجاهلة", "نسخة احتياطية", "استيراد", "تصدير"):
        restart(); tap("الإعدادات")
        try: tap(r, part=True); now = look("ar-" + str(len(leftovers)) + r[:6], pic=False); leftovers |= {t for t in now if re.search("[A-Za-z]{4,}", t)}
        except Miss as e: log("  ", str(e)[:300])
    log("   Latin words in Arabic pages:", leftovers)
    restart(); tap("الإعدادات"); down(); down(); tap("اللغة"); tap("English"); time.sleep(3); look("back-to-english", pic=False)

@case
def export_import():
    "CSV out, checked, in again, Wallet's file, undo, take back later"
    fresh(); add("120", where="Lunch, big", category="Eating out"); add("5000", kind="Received", where="=Salary")
    settings("Export"); look("export"); tap("Dates"); look("export-dates", pic=False); tap("All", last=True); tap("Save the file"); time.sleep(3); look("saver", pic=False); tap("Save", last=True); time.sleep(3); has("saved", "File saved")
    f = sh("ls /sdcard/Download /sdcard/Documents 2>/dev/null | grep csv").split(); log("   file:", f)
    log(sh(f"cat /sdcard/Download/{f[0]}") if f else "no file")
    settings("Import"); look("import"); tap("Choose the file"); time.sleep(3); look("picker", pic=False)
    if f:
        if not is_there(f[0]): 
            tap("Show roots"); tap("Downloads"); time.sleep(2)
        tap(f[0]); time.sleep(3); look("own-file-again"); has("knows it has it", "Nothing new")
    w = "account;category;currency;amount;ref_currency_amount;type;payment_type;payment_type_local;note;date;gps_latitude;gps_longitude;gps_accuracy_in_meters;warranty_in_month;transfer;payee;labels;envelope_id;custom_category\n"
    rows = [("Wallet Cash", "Groceries", "EGP", "-150.00", "-150.00", "Expenses", "milk and bread", "2026-10-02T10:00:00.000Z", "false", "1000", "false"),
            ("Wallet Cash", "Taxi", "EGP", "-60.00", "-60.00", "Expenses", "", "2026-10-03T10:00:00.000Z", "false", "4001", "false"),
            ("Wallet Bank", "Wage, invoices", "EGP", "9000.00", "9000.00", "Income", "", "2026-10-01T08:00:00.000Z", "false", "10000", "false"),
            ("Wallet Bank", "Transfer, withdraw", "EGP", "-500.00", "-500.00", "Expenses", "", "2026-10-04T08:00:00.000Z", "true", "20001", "false"),
            ("Wallet Cash", "Transfer, withdraw", "EGP", "500.00", "500.00", "Income", "", "2026-10-04T08:00:00.000Z", "true", "20001", "false"),
            ("Wallet Bank", "My own thing", "USD", "-10.00", "-500.00", "Expenses", "game", "2026-10-05T08:00:00.000Z", "false", "0", "true")]
    for a, c, cur, am, ref, ty, note, date, tr, env, own in rows: w += f"{a};{c};{cur};{am};{ref};{ty};CASH;Cash;{note};{date};;;;0;{tr};;;{env};{own}\n"
    p = OUT / "wallet.csv"; p.write_text(w); adb("push", str(p), "/sdcard/Download/wallet.csv"); sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/wallet.csv"); time.sleep(3)
    settings("Import"); tap("Choose the file"); time.sleep(3)
    if not is_there("wallet.csv"): tap("Show roots"); tap("Downloads"); time.sleep(2)
    tap("wallet.csv"); time.sleep(3); look("wallet-file"); b = [n for n in named() if n.name.startswith("Add ")]
    tap(b[-1].name); time.sleep(2); look("wallet-added"); 
    settings("Import"); look("imported-before"); settings("Accounts"); look("accounts-after-import", pic=False)
    settings("Import"); tap("Wallet"); look("take-back", pic=False); tap("Remove", last=True); time.sleep(2); look("taken-back", pic=False); settings("Accounts"); look("accounts-after-take-back", pic=False)
    adb("push", "/etc/hostname", "/sdcard/Download/other.csv"); settings("Import"); tap("Choose the file"); time.sleep(3)
    if is_there("other.csv"): tap("other.csv"); time.sleep(3); look("wrong-file", pic=False)

@case
def backup_restore():
    "Backup, wrong words, restore, what is kept, and what a restore does to the settings"
    fresh(); add("120", where="Before backup"); settings("Back up"); look("backup", pic=False); field("Passphrase", "short"); look("backup-short", pic=False)
    for _ in range(5): sh("input keyevent DEL")
    typ("correct horse"); n = find("Passphrase again"); at(n.x, n.y); typ("correct horse"); back(); look("backup-ready"); tap("Back up", last=True); time.sleep(3); look("backup-saver", pic=False); tap("Save", last=True); time.sleep(4); has("saved", "Backup saved")
    f = [x for x in sh("ls /sdcard/Download").split() if x.endswith(".db")]; log("   file:", f)
    restart(); add("77", where="After backup"); 
    def restore(words):
        settings("Back up"); tap("Restore a backup"); time.sleep(1); look("restore", pic=False); tap("Choose the backup file"); time.sleep(3)
        if not is_there(f[0]): tap("Show roots"); tap("Downloads"); time.sleep(2)
        tap(f[0]); time.sleep(2); field("Passphrase", words); back(); look("restore-ready", pic=False); tap("Restore a backup", last=True); look("restore-ask", pic=False); tap("Replace"); time.sleep(6)
    restore("wrong horse!"); has("says it is wrong", "Wrong passphrase"); look("restore-wrong", pic=False)
    restore("correct horse"); time.sleep(4); look("after-restore"); log("  ", front()); crashes(); restart(); tab("Transactions"); look("restored-list"); has("old is back", "Before backup"); lacks("newer is gone", "After backup")
    log("   left on the phone:", sh(f"ls -la /data/data/{APP}/databases"))

@case
def backup_kill():
    "The system ends the app while the file is being chosen"
    fresh(); add("120", where="Before backup"); settings("Back up"); field("Passphrase", "correct horse"); n = find("Passphrase again"); at(n.x, n.y); typ("correct horse"); back(); tap("Back up", last=True); time.sleep(3)
    pid = sh(f"pidof {APP}").strip(); sh(f"kill -9 {pid}"); time.sleep(2); log("   ended:", pid, "now:", sh(f"pidof {APP}").strip()); look("killed-while-choosing", pic=False); tap("Save", last=True); time.sleep(5); look("after-killed-save"); log(sh("ls -la /sdcard/Download")); time.sleep(3); look("after-killed-save-2", pic=False); crashes()

@case
def lock():
    "App lock: no phone lock, on, cancel, wait, notifications, lock taken off the phone"
    def pin(): time.sleep(1); typ("1234"); sh("input keyevent ENTER"); time.sleep(3)
    fresh(perms=("POST_NOTIFICATIONS",)); settings(); down(); down(); look("lock-without-pin", pic=False)
    log("  ", sh("locksettings set-pin 1234").strip()); settings(); n = find("App lock", part=True); at(n.x, n.y, 3); look("lock-prompt"); log("  ", front())
    pin(); look("lock-on"); kill(); start(wait=4); look("locked-start"); back(2); look("lock-cancelled"); check(not is_there("Budgets"), "nothing shows while locked")
    if is_there("Unlock"): tap("Unlock"); time.sleep(2)
    pin(); has("unlocked", "Budgets")
    home_key(); time.sleep(5); start(); has("back at once stays open", "Budgets"); sh("input keyevent APP_SWITCH"); time.sleep(2); shot("recents-while-locked-app"); home_key(); time.sleep(65); start(); time.sleep(2); look("after-a-minute"); check(not is_there("Budgets"), "locks after a minute away")
    pin(); has("open again", "Budgets"); kill(); route("review"); pin(); look("notification-target-after-unlock", pic=False); log("   wrong pin:"); kill(); start(wait=4); typ("9999"); sh("input keyevent ENTER"); time.sleep(3); look("wrong-pin", pic=False); check(not is_there("Budgets"), "a wrong PIN opens nothing")
    pin(); log("  ", sh("locksettings clear --old 1234").strip()); kill(); start(wait=4); look("phone-lock-removed"); 
    if is_there("Settings"): tap("Settings"); down(); down(); look("lock-after-pin-removed", pic=False)

@case
def lock_steps():
    "Unlocking step by step, first plainly, then after Back"
    def pin(): time.sleep(1); typ("1234"); sh("input keyevent ENTER"); time.sleep(4)
    fresh(); log("  ", sh("locksettings set-pin 1234").strip()); settings(); n = find("App lock", part=True); at(n.x, n.y, 3); pin()
    kill(); start(wait=5); look("s1-start"); pin(); look("s2-after-pin")
    if not is_there("Budgets"): pin(); look("s3-after-second-pin")
    if not is_there("Budgets"): tap("Unlock"); pin(); look("s4-after-unlock-button")
    kill(); start(wait=5); back(3); look("b1-after-back"); back(3); look("b2-after-second-back")
    if is_there("Unlock"): tap("Unlock"); time.sleep(2); look("b3-unlock-pressed", pic=False)
    pin(); look("b4-after-pin"); 
    if not is_there("Budgets"): pin(); look("b5-after-second-pin")
    home_key(); time.sleep(3); start(wait=4); look("h1-back-at-once"); home_key(); time.sleep(65); start(wait=4); look("h2-after-a-minute"); pin(); look("h3-after-pin")
    sh("locksettings clear --old 1234")

@case
def rotate_pages():
    "Every main page sideways and with large text"
    fresh(); add("120", where="Lunch", category="Eating out"); sh("settings put system font_scale 1.5"); restart(); look("big-text-home"); tab("Budgets"); look("big-text-budgets"); tap("Home"); tap("Add transaction"); look("big-text-add"); back(); back(); sh("settings put system font_scale 1.0")
    sh("cmd window user-rotation lock 1; settings put system accelerometer_rotation 0; settings put system user_rotation 1"); restart(); look("land-home"); tab("Budgets"); look("land-budgets"); tab("Home"); tap("Spent"); look("land-spending"); back(); tap("Add transaction"); look("land-add"); 
    try: digits("5"); tap("Close the keypad"); tap("Save"); 
    except Miss as e: check(False, f"cannot save sideways: {e}")
    sh("cmd window user-rotation lock 0; settings put system user_rotation 0")

@case
def models():
    "Offline models without internet, a wrong file, and the microphone refused"
    fresh(); settings("Offline models"); look("models"); sh("svc wifi disable; svc data disable"); time.sleep(3); tap("Voice entry"); time.sleep(5); look("model-offline"); 
    if is_there("Cancel"): tap("Cancel"); time.sleep(1)
    look("model-cancelled", pic=False); sh("svc wifi enable; svc data enable"); time.sleep(6)
    n = [x for x in nodes() if x.name == "Voice entry"]; at(n[-1].x, n[-1].y, 3); look("own-model-picker", pic=False)
    if is_there("wallet.csv"): tap("wallet.csv"); time.sleep(3); look("own-model-wrong")
    restart(); tap("Add transaction"); tap("Speak"); time.sleep(1); look("voice-offer"); b = [t for t in texts() if t.startswith("Download ")]; 
    if b:
        tap(b[0]); 
        for _ in range(60):
            if not is_there("Download", part=True) and is_there("Speak"): break
            time.sleep(2)
        look("voice-ready", pic=False); tap("Speak", last=True); time.sleep(2); look("mic-permission"); 
        n = [x for x in nodes() if re.search("don.t allow", x.name, re.I)]
        if n: at(n[0].x, n[0].y, 2)
        look("mic-refused"); tap("Speak"); time.sleep(2); look("mic-asked-again", pic=False); n = [x for x in nodes() if re.search("don.t allow", x.name, re.I)]
        if n: at(n[0].x, n[0].y, 3); log("  ", front()); look("mic-refused-twice", pic=False)

if __name__ == "__main__": main(sys.argv[1:])
