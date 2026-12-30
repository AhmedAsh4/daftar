from lib import *
import sys

def start_sms(): adb("logcat", "-c"); fresh(perms=SMS); clear_notes(); time.sleep(3); run_jobs()

@case
def one_payment():
    "A bank message, its notification and each button on it"
    start_sms(); bank("245.50", "TEST MARKET", "9,754.50"); n = notes(); log("  notes:", n); check(any("245.50" in x[1] for x in n), "told about the payment")
    look("home-first-sms"); shade(); shot("shade-payment"); shade_tap("Correct"); close_shade(); time.sleep(1); check(not notes(), "gone after Correct"); tab("Review"); has("nothing left", "Nothing to review")
    bank("80.00", "TEST CAFE", "9,674.50"); shade(); shade_tap("Change"); time.sleep(3); look("from-change"); check(is_there("Save"), "Change opens the form"); back(); back()
    restart(); bank("70.00", "TEST SHOP", "9,604.50"); shade(); shade_tap("Not spending"); time.sleep(2); log("  notes:", notes()); shade(); shot("shade-what-was-it"); shade_tap("Cash withdrawal"); close_shade(); time.sleep(1); restart(); tab("Transactions"); look("after-withdrawal"); has("now a withdrawal", "Cash withdrawal")
    bank("60.00", "TEST SHOP", "9,544.50"); shade(); shade_tap("Not spending"); time.sleep(2); shade(); shade_tap("My own transfer"); close_shade(); bank("50.00", "TEST SHOP", "9,494.50"); shade(); shade_tap("Not spending"); time.sleep(2); shade(); shade_tap("Did not happen"); close_shade(); restart(); tab("Transactions"); look("after-three-answers"); tab("Home"); look("home-balance", pic=False)

@case
def money_from_people():
    "Money in: paying me back, or income, from the notification and in Review"
    start_sms(); bank("600.00", "TEST GRILL", "9,000.00"); instapay_in("300.00", "SARA TEST"); log("  notes:", notes()); shade(); shot("shade-money-in"); shade_tap("Paying me back"); close_shade(); time.sleep(1); restart(); tab("Review"); look("review-paid-back"); 
    if is_there("Money back from SARA TEST", part=True) or is_there("SARA TEST"): tap("SARA TEST", part=True); time.sleep(1); look("what-was-paid-back"); tap("TEST GRILL"); tap("Save", last=True); time.sleep(2); look("matched", pic=False); has("undo offered", "Undo")
    instapay_in("5000.00", "TEST COMPANY", "100000000009"); restart(); tab("Review"); look("review-income"); tap("Income"); time.sleep(1); look("answered-income", pic=False); tap("Undo"); time.sleep(1); look("undone-income", pic=False)
    instapay_in("120.00", "SARA TEST", "100000000010"); time.sleep(1); log("  notes, same person again:", notes())

@case
def doubts():
    "The same payment twice, an unknown bank, and saying no"
    start_sms(); bank("333.00", "TEST MARKET", "9,000.00"); sms("TestPay", "You paid EGP 333.00 at TEST MARKET successfully. Thank you"); log("  notes:", notes()); restart(); tab("Review"); look("review-double"); 
    if is_there("Same payment"): tap("Same payment"); time.sleep(1); look("after-same", pic=False)
    sms("TestPay", "You paid EGP 88.00 at CORNER CAFE successfully. Thank you"); log("  notes:", notes()); restart(); tab("Review"); look("review-guess"); tap("Yes"); time.sleep(1); look("guess-yes", pic=False)
    sms("TestPay", "You paid EGP 99.00 at CORNER CAFE successfully. Thank you"); restart(); tab("Review"); tap("No"); look("guess-no"); tap("Not a payment"); time.sleep(1); look("guess-dismissed", pic=False); has("undo", "Undo"); tap("Undo"); time.sleep(1); has("asked again", "99")
    tap("No"); tap("My own transfer"); time.sleep(1); tab("Transactions"); look("list-after-doubts", pic=False)

@case
def ignored():
    "Messages that are not payments: looking, bringing one back, muting, sharing"
    start_sms(); sms("TestShop", "Big sale! Everything from EGP 199 this weekend only, visit us now"); sms("TestNet", "Your bundle renews soon. Price EGP 260. Reply STOP to cancel"); sms("CA-Egypt", "عميلنا العزيز، نتمنى لك يوما سعيدا"); sms("FriendApp", "See you at 5")
    log("  notes:", notes()); restart(); tab("Review"); look("review-after-ads", pic=False); settings("Ignored messages"); look("ignored"); 
    tap("TestShop"); look("ignored-sheet"); tap("Never payments"); time.sleep(1); look("after-never"); tap("TestShop"); look("muted-sheet", pic=False); log("   a way to unmute:", [t for t in texts()]); back()
    tap("TestNet"); tap("Share", last=True); time.sleep(1); look("share-page"); tap("Share", last=True); time.sleep(2); look("share-chooser", pic=False); back(); back(); 
    settings("Ignored messages"); tap("Share an unreadable message"); look("choose-message", pic=False); back(); tap("TestNet"); tap("This was a payment"); time.sleep(2); look("was-a-payment"); 

@case
def older_messages():
    "The last 90 days, from Import"
    adb("root"); at_ = int(time.time() * 1000) - 5 * 86400000
    d = today(days=-5); body = f"خصم 432.10 جم  من حساب ***2468 فى {d} OLD MARKET الرصيد المتاح جم 5,000.00 يمكنك"
    sh("appops set com.android.shell WRITE_SMS allow; appops set --uid 0 WRITE_SMS allow")
    log("  ", sh(f"content insert --uri content://sms/inbox --bind address:s:CA-Egypt --bind body:s:'{body}' --bind date:l:{at_} --bind date_sent:l:{at_} --bind type:i:1 --bind read:i:1"))
    start_sms(); tab("Transactions"); lacks("old message left alone", "OLD MARKET"); settings("Import"); look("import-with-older"); tap("Last 90 days of messages"); look("older-ask", pic=False); tap("Add"); time.sleep(8); look("older-after", pic=False); restart(); tab("Transactions"); has("old one read", "OLD MARKET"); tab("Review"); look("review-history"); settings("Import"); look("older-line-gone", pic=False)

@case
def losing_access():
    "SMS access switched off later"
    start_sms(); bank("20.00", "TEST CAFE", "1,000.00"); sh(f"pm revoke {APP} android.permission.READ_SMS; pm revoke {APP} android.permission.RECEIVE_SMS"); time.sleep(1); restart(); look("lost-sms"); run_jobs(); log("  notes:", notes()); shade(); shot("shade-lost"); shade_tap("Daftar can no longer read bank messages"); time.sleep(2); look("from-lost-note", pic=False)
    restart(); tap("Daftar can no longer read bank messages"); time.sleep(2); look("lost-tapped")

@case
def cash_checkin():
    "The evening question: with cash, without, answering, nothing, don't remember"
    clock(today("%Y-%m-%d") + " 20:50"); fresh(perms=SMS); add("120", where="Lunch"); clock(today("%Y-%m-%d") + " 21:05"); run_jobs(); log("  notes with cash below zero:", notes()); check(any(n[0] == "cash" for n in notes()), "asks in the evening after a day of spending cash")
    clock(today("%Y-%m-%d") + " 20:50"); fresh(perms=SMS); tap("Cash", minY=300); tap("Count cash"); digits("500"); tap("Save"); time.sleep(1); clock(today("%Y-%m-%d") + " 21:05"); run_jobs(); log("  notes with 500:", notes()); check(any(n[0] == "cash" for n in notes()), "asks when 500 in hand")
    shade(); shot("shade-cash"); 
    if shade_tap("Answer"): typ("lunch 120, taxi 40"); shot("shade-reply"); b = [n for n in shade_nodes() if n.desc.lower() == "send"]; (at(b[0].x, b[0].y, 3) if b else sh("input keyevent ENTER")); time.sleep(2); log("  notes:", notes()); close_shade()
    restart(); has("cash went down", "340"); look("after-reply", pic=False); shade(); shade_tap("Undo"); close_shade(); time.sleep(1); restart(); has("undone", "500")
    clock(today("%Y-%m-%d", 1) + " 21:06"); run_jobs(); log("  notes next day:", notes()); shade(); shade_tap("Don't remember"); time.sleep(3); look("dont-remember", pic=False); digits("450"); tap("Save"); time.sleep(1); log("  notes:", notes())
    clock(today("%Y-%m-%d", 1) + " 21:06"); run_jobs(); shade(); 
    if shade_tap("Answer"): typ("some food"); b = [n for n in shade_nodes() if n.desc.lower() == "send"]; (at(b[0].x, b[0].y, 3) if b else sh("input keyevent ENTER")); time.sleep(2); log("  notes unreadable:", notes()); shade(); shade_tap("Nothing was saved", part=True); time.sleep(3); look("fix-the-answer")
    clock(today("%Y-%m-%d", 1) + " 21:06"); run_jobs(); shade(); shade_tap("Nothing today"); close_shade(); time.sleep(1); log("  notes after nothing:", notes())

if __name__ == "__main__": main(sys.argv[1:])
