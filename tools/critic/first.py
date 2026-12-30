from lib import *
import sys

@case
def allow_sms():
    "First run: the SMS question, allowed"
    sh(f"pm clear {APP}"); start(wait=5); look("welcome"); tap("English"); time.sleep(3); look("welcome-sms"); tap("Allow"); time.sleep(2); look("system-question")
    for _ in range(3):
        n = [x for x in nodes() if re.fullmatch("allow", x.name, re.I) and "permission" in x.a.get("package", "")]
        if not n: break
        at(n[0].x, n[0].y, 2)
    look("after-allow"); log("  ", front())

@case
def refuse_sms():
    "First run: refused, then asked again from Settings"
    sh(f"pm clear {APP}"); start(wait=5); tap("English"); time.sleep(3); tap("Allow"); time.sleep(2)
    for _ in range(3):
        n = [x for x in nodes() if re.search("don.t allow", x.name, re.I)]
        if not n: break
        at(n[0].x, n[0].y, 2)
    look("after-refuse"); restart(); tap("Settings"); look("settings-refused"); tap("Read bank messages"); time.sleep(2); look("asked-again", pic=False)
    n = [x for x in nodes() if re.search("don.t allow", x.name, re.I)]
    if n: at(n[0].x, n[0].y, 2)
    log("  ", front()); look("refused-twice"); restart(); tap("Settings"); tap("Read bank messages"); time.sleep(3); log("  ", front()); look("third-time")

@case
def restricted():
    "Installed from a file, as everyone will: Android refuses SMS before it asks"
    apk = sys.argv[1]; adb("uninstall", APP); adb("push", apk, "/data/local/tmp/d.apk"); log("  install:", sh("pm install --package-source 4 /data/local/tmp/d.apk"))
    log("  appops:", sh(f"cmd appops get {APP} ACCESS_RESTRICTED_SETTINGS")); start(wait=5); tap("English"); time.sleep(3); tap("Allow"); time.sleep(3); log("  ", front()); look("restricted-question")
    for w in ("Close", "OK"):
        if is_there(w): tap(w); time.sleep(2); break
    log("  ", front()); look("restricted-after"); back(2); look("restricted-back"); 
    restart(); look("restricted-restart", pic=False)

@case
def background_line():
    "Let Daftar run in the background, notifications"
    fresh(); settings("Let Daftar run in the background"); time.sleep(2); look("background-question"); 
    if is_there("Allow"): tap("Allow"); time.sleep(2)
    look("background-after", pic=False); lacks("line gone once allowed", "Let Daftar run"); settings("Allow notifications"); time.sleep(2); look("notify-question", pic=False)

@case
def widget():
    "Placing the widget and using it"
    fresh(); add("120", where="Lunch", category="Eating out"); home_key(); sh("input swipe 540 1300 540 1301 1500"); time.sleep(2); look("launcher-menu", pic=False)
    tap("Widgets", part=True, scroll=0); time.sleep(3); 
    for _ in range(8):
        if is_there("Daftar", part=True): break
        down()
    tap("Daftar", part=True, scroll=0); time.sleep(2); look("widget-picker"); n = [x for x in nodes() if re.search(r"4 ?[×x] ?2|Daftar", x.name)]
    p = n[-1]; sh(f"input draganddrop {p.x} {p.y - 250} 540 900 3000"); time.sleep(4); home_key(); look("widget-placed")
    log("  hosts:", re.findall(r"provider.*?daftar[^\n]*", sh("dumpsys appwidget"))[:4])
    tap("Groceries", scroll=0, part=True); time.sleep(3); look("quick-add"); digits("45"); tap("Save"); time.sleep(1); look("quick-saved"); time.sleep(8); look("widget-updated")
    tap("Shopping", scroll=0, part=True) if is_there("Shopping", part=True) else tap("Transport", part=True); time.sleep(2); digits("30"); tap("Save"); time.sleep(0.7); tap("Undo"); time.sleep(3); look("widget-after-undo", pic=False)
    n = [x for x in named() if "You have" in x.name]; 
    if n: at(n[0].x, n[0].y, 3); log("  tap on the amounts:", front())

if __name__ == "__main__": main(sys.argv[2:])
