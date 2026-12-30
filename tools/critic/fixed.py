from lib import *
import glob, sys
def close_dialog():
    for w in ("Close", "OK"):
        if is_there(w): tap(w, scroll=0); time.sleep(2); return
def deny():
    for x in nodes():
        if re.search("don.t allow", x.name, re.I): at(x.x, x.y, 2); return

@case
def sms_help():
    "Android refuses SMS: the sheet, App info, and back"
    apk = sys.argv[1]; adb("uninstall", APP); adb("push", apk, "/data/local/tmp/d.apk"); log(sh("pm install --package-source 4 /data/local/tmp/d.apk").strip())
    start(wait=5); tap("English"); time.sleep(2); tap("Allow"); time.sleep(3); look("1-android-refuses"); close_dialog(); deny(); time.sleep(1)
    look("2-sheet"); has("the help", "Android blocked SMS access", "Tap the three dots at the top", "Tap Allow restricted settings", "Open App info")
    back(2); look("3-sheet-closed", pic=False); tap("Allow"); time.sleep(3); close_dialog(); deny(); has("the help comes back", "Android blocked SMS access")
    tap("Open App info"); time.sleep(3); start(wait=3); look("empty-handed", pic=False); close_dialog(); deny(); has("still there after coming back empty-handed", "Android blocked SMS access")
    tap("Open App info"); time.sleep(3); tap("More options"); time.sleep(1); look("4-menu"); tap("Allow restricted settings"); time.sleep(2); back(3)
    look("5-asked-again"); has("Android asks now", "SMS messages"); tap("Allow", last=True); time.sleep(3); look("6-after")
    if is_there("Allow", part=True): deny(); time.sleep(2); look("7-after", pic=False)
    has("SMS can be read", "Add transaction"); log(sh(f"dumpsys package {APP} | grep READ_SMS").strip()[:300]); crashes()

@case
def sms_user_says_no():
    "After the block is lifted, a user who says no twice is sent to App info, not to the help"
    apk = sys.argv[1]; adb("uninstall", APP); adb("push", apk, "/data/local/tmp/d.apk"); sh("pm install --package-source 4 /data/local/tmp/d.apk"); sh(f"cmd appops set {APP} ACCESS_RESTRICTED_SETTINGS allow")
    start(wait=5); tap("English"); time.sleep(2); tap("Allow"); time.sleep(3); look("no-1"); deny(); time.sleep(1); deny(); time.sleep(2); look("no-1-after", pic=False); lacks("no help", "Android blocked")
    if not is_there("Settings"): tap("Not now")
    tap("Settings", scroll=0); tap("Read bank messages"); time.sleep(2); deny(); look("no-2", pic=False); time.sleep(1)
    if not is_there("App info"): tap("Read bank messages"); time.sleep(3); look("no-3", pic=False)
    has("App info", "App info"); lacks("no help", "Android blocked"); crashes()

@case
def sms_help_settings():
    "The same from Settings, in Arabic and dark"
    apk = sys.argv[1]; adb("uninstall", APP); adb("push", apk, "/data/local/tmp/d.apk"); sh("pm install --package-source 4 /data/local/tmp/d.apk"); sh("cmd uimode night yes")
    start(wait=5); tap("العربية"); time.sleep(3); tap("ليس الآن"); time.sleep(2); tap("الإعدادات"); look("ar-settings", pic=False); r = [n for n in nodes() if "رسائل البنك" in n.name]; at(r[0].x, r[0].y, 3); close_dialog(); look("ar-sheet"); has("the help", "أندرويد منع قراءة الرسائل"); sh("cmd uimode night no"); crashes()

@case
def arabic_menu():
    "What Android itself calls it in Arabic"
    adb("root"); time.sleep(4); sh("setprop persist.sys.locale ar-EG; setprop ctl.restart zygote"); time.sleep(60)
    apk = sys.argv[1]; adb("uninstall", APP); adb("push", apk, "/data/local/tmp/d.apk"); log(sh("pm install --package-source 4 /data/local/tmp/d.apk").strip())
    start(wait=6); tap("العربية"); time.sleep(3); tap("سماح"); time.sleep(3); look("ar-refused"); b = [n for n in nodes() if n.on("clickable") and n.y > 1000]; at(b[-1].x, b[-1].y, 2); look("ar-next"); deny()
    b = [n for n in nodes() if n.name.startswith("عدم") or "عدم السماح" in n.name]
    if b: at(b[0].x, b[0].y, 2)
    look("ar-help"); sh(f"am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:{APP}"); time.sleep(5); m = [n for n in nodes() if n.y < 330 and n.on("clickable")]; log([(str(x), x.x) for x in m])
    b = min(m, key=lambda x: x.x); at(b.x, b.y, 2); look("ar-menu")

@case
def fixed_currency():
    "Pounds into a dollar account and dollars from pounds move both"
    fresh(); time.sleep(6); restart(); settings("Accounts"); tap("Add"); field("Name", "Dollars"); back(); tap("Currency"); tap("USD"); tap("Balance now"); digits("100"); tap("Save", last=True); time.sleep(1); tap("Save"); time.sleep(1)
    tap("Add"); field("Name", "Test Bank"); back(); tap("Balance now"); digits("10000"); tap("Save", last=True); time.sleep(1); tap("Save"); time.sleep(1); look("worth-before")
    restart(); tap("Add transaction"); digits("5000"); tap("Close the keypad"); tap("Transfer"); tap("Cash"); tap("Test Bank"); tap("To"); tap("Dollars"); tap("Save"); time.sleep(1); settings("Accounts"); look("worth-after-transfer")
    restart(); tap("Add transaction"); digits("10"); tap("Currency"); tap("USD"); tap("Close the keypad"); tap("Cash"); tap("Test Bank"); field("Where", "Web shop"); back(); tap("Save"); time.sleep(1); look("home"); settings("Accounts"); look("worth-after-spend"); crashes()

@case
def cash_question():
    "The evening question: new, below zero, pocket change, plenty"
    def evening(what, asks, text):
        clock(today("%Y-%m-%d") + " 21:05"); restart(); time.sleep(6); n = [x for x in notes() if x[0] == "cash"]; log("  ", what, n); check(bool(n) == asks, f"{what}: {'asks' if asks else 'stays silent'}")
        if n: check(("should have" in n[0][2]) == text, f"{what}: {'says' if text else 'does not say'} what there should be")
    def eve(): clock(today("%Y-%m-%d") + " 20:50"); fresh(perms=SMS)
    eve(); evening("nothing written down", True, False); shade(); shot("shade-new"); close_shade()
    eve(); add("120", where="Lunch"); evening("spent more than known", True, False)
    eve(); tap("Cash", minY=300); tap("Count cash"); digits("30"); tap("Save"); time.sleep(1); evening("30 in hand", False, False)
    eve(); tap("Cash", minY=300); tap("Count cash"); digits("500"); tap("Save"); time.sleep(1); evening("500 in hand", True, True); crashes()

@case
def models_page():
    "Offline models without a file of one's own"
    fresh(); settings("Offline models"); look("models"); lacks("cut", "From a file", "own")
    tap("Voice entry"); 
    for _ in range(60):
        if is_there("Remove") : break
        time.sleep(2)
    look("voice-here"); has("fetched", "tinyasr"); grant("RECORD_AUDIO"); restart(); tap("Add transaction"); tap("Speak", scroll=0); time.sleep(3); look("listening", pic=False)
    if is_there("Stop"): tap("Stop"); time.sleep(6)
    look("heard-silence"); crashes()

@case
def update():
    "The app as it is on main, then this one over it: records stay, and balances change as told"
    d = "/tmp/up"; os.makedirs(d, exist_ok=True); sign = sorted(glob.glob(os.environ["ANDROID_HOME"] + "/build-tools/*/apksigner"))[-1]
    subprocess.run(["keytool", "-genkeypair", "-keystore", d + "/k", "-storepass", "android", "-alias", "k", "-keyalg", "RSA", "-dname", "CN=test", "-validity", "30"], check=True)
    for n in ("old", "apk"): subprocess.run([sign, "sign", "--ks", d + "/k", "--ks-pass", "pass:android", "--out", f"{d}/{n}.apk", f"{n}/daftar.apk"], check=True)
    adb("uninstall", APP); log(adb("install", d + "/old.apk").strip()); fresh(); time.sleep(6); restart()
    settings("Accounts"); tap("Add"); field("Name", "Dollars"); back(); tap("Currency"); tap("USD"); tap("Balance now"); digits("100"); tap("Save", last=True); time.sleep(1); tap("Save"); time.sleep(1)
    tap("Add"); field("Name", "Test Bank"); back(); tap("Balance now"); digits("10000"); tap("Save", last=True); time.sleep(1); tap("Save"); time.sleep(1)
    restart(); add("250", where="Fridge shop", category="Groceries"); tap("Add transaction"); digits("5000"); tap("Close the keypad"); tap("Transfer"); tap("Cash"); tap("Test Bank"); tap("To"); tap("Dollars"); tap("Save"); time.sleep(1)
    look("old-home"); tab("Transactions"); look("old-list", pic=False); settings("Accounts"); look("old-accounts")
    log(adb("install", "-r", d + "/apk.apk").strip()); restart(); look("new-home"); tab("Transactions"); look("new-list", pic=False); has("records stay", "Fridge shop"); settings("Accounts"); look("new-accounts"); crashes()
    log(adb("install", "-r", d + "/old.apk").strip()); restart(); look("back-to-old", pic=False); crashes()
if __name__ == "__main__": main(sys.argv[2:])
