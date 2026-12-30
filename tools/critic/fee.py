from lib import *

def out(amount, who, ref):
    sms("CA-Egypt", f"Your card/account 2468 was debited by EGP{amount} on {today()} {today('%H:%M')} - IPN transfer to {who} ref {ref}. For details check banki Mobile")
def started(lang="English"):
    adb("logcat", "-c"); fresh(lang, perms=SMS); clear_notes(); time.sleep(3); run_jobs()

def page(name): kill(); route(name); time.sleep(2)

@case
def update_and_split():
    "Records of 1.0.0, the update over them, then a transfer with its fee"
    log(adb("install", "-r", "old.apk")); started(); bank("80.00", "TEST CAFE", "1,000.00", days=-1); out("50.50", "OMAR TEST", "0a1b2c3d")
    page("transactions"); look("old-version"); has("whole in 1.0.0", "50.50"); kill()
    log(adb("install", "-r", "new.apk")); start(wait=8); page("transactions"); look("after-update"); has("still whole after the update", "50.50"); lacks("nothing old is split", "InstaPay fee")
    page("home"); look("home-after-update"); has("balance as before", "949.50")
    out("50.50", "ALI TEST", "1a1b2c3d"); log("  notes:", notes()); check(any("50.00" in n[1] for n in notes()), "told about 50.00")
    restart(); look("home-split"); has("balance fell by 50.50", "899"); page("transactions"); look("list-split"); has("both records", "InstaPay fee", "ALI TEST", "0.50", "50.00")
    out("500.00", "MONA TEST", "2a1b2c3d"); time.sleep(1); page("transactions"); look("list-whole-500"); check(texts().count("InstaPay fee") == 1, "500.00 stays whole")
    page("review"); look("review"); lacks("no question about the fee", "InstaPay fee")

@case
def not_a_fee():
    "The fee opened, and put back into the payment"
    page("transactions"); tap("InstaPay fee"); time.sleep(1); look("fee-open"); tap("More", scroll=0); look("fee-menu"); tap("Did not happen", scroll=0); time.sleep(2)
    page("transactions"); look("fee-put-back"); lacks("one record again", "InstaPay fee"); page("home"); has("balance the same", "399")

@case
def own_accounts():
    "From one bank of the user to the other"
    sms("BanK-AlAhly", f"تم تنفيذ تحويل لحظي من حسابكم رقم 8765 بمبلغ 300.50 جم إلى TEST رقم مرجعي 100000000001 يوم {today('%m-%d')} الساعة {today('%H:%M')}")
    sms("CA-Egypt", f"Your card/account 2468 was credited by EGP300.00 on {today()} {today('%H:%M')} - IPN transfer from TEST ref 3a1b2c3d. For details")
    page("transactions"); look("own-accounts"); has("one transfer and its fee", "Transfer between my accounts", "300.00", "InstaPay fee"); lacks("not twice", "300.50")

@case
def arabic():
    started("العربية"); bank("80.00", "TEST CAFE", "1,000.00", days=-1); out("1,001.00", "علي ت***", "4a1b2c3d"); page("transactions"); look("arabic-list"); has("fee in Arabic", "رسوم إنستاباي")

if __name__ == "__main__":
    adb("root"); time.sleep(3); main(sys.argv[1:])
