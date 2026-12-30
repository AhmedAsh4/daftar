from lib import *
import sys
def ops(tag): log(f"   {tag}:", re.sub(r"\s+", " ", sh(f"cmd appops get {APP} ACCESS_RESTRICTED_SETTINGS; cmd appops get {APP} android:access_restricted_settings; dumpsys package {APP} | grep -E 'packageSource|READ_SMS'"))[:400])
@case
def restricted():
    "What Android tells about its block, before and after, and whether the way out works"
    apk = sys.argv[1]; adb("uninstall", APP); adb("push", apk, "/data/local/tmp/d.apk"); log(sh("pm install --package-source 4 /data/local/tmp/d.apk").strip()); ops("installed")
    start(wait=5); tap("English"); time.sleep(2); tap("Allow"); time.sleep(2); look("1-asked"); ops("dialog up")
    if is_there("OK"): tap("OK"); time.sleep(2)
    look("2-after"); ops("after OK")
    for x in nodes():
        if re.search("don.t allow", x.name, re.I): at(x.x, x.y, 2); break
    look("3-then"); ops("then")
    sh(f"am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:{APP}"); time.sleep(3); m = [n for n in nodes() if "more" in n.name.lower()]; log("   dots:", [str(x) for x in m])
    if m: at(m[-1].x, m[-1].y, 2); look("4-menu"); 
    if is_there("Allow restricted settings"): tap("Allow restricted settings"); time.sleep(2); look("5-allowed"); ops("allowed")
    restart(); look("6-app", pic=False)
    if is_there("English"): tap("English"); time.sleep(2)
    if is_there("Allow"): tap("Allow")
    else: tap("Settings"); tap("Read bank messages")
    time.sleep(2); look("7-asked-again"); ops("asked again")
if __name__ == "__main__": main(["restricted"])
