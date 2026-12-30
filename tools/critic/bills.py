from lib import *
import sys

def bill(name, amount, ends=None, on=None, remind=False, account=None, every=None, day=None):
    settings("Bills and installments"); tap("Add"); digits(amount); tap("Close the keypad")
    if account: tap("Cash"); tap(account)
    field("Name", name); back()
    if every: tap("Repeats"); tap(every)
    if ends: tap("Ends"); tap("After a number of payments"); digits(ends); tap("Save", last=True); time.sleep(1)
    if on: tap("On the day"); tap(on)
    if remind: tap("Remind me the day before")
    if day is not None: pick_day(day)
    look("bill-" + name.replace(" ", "-"), pic=name == "Rent"); tap("Save"); time.sleep(2)
def pick_day(days):
    "Moves the next payment to so many days from today"
    d = today("%A, %B ", days) + str(int(today("%d", days))); tap("Next payment"); time.sleep(1)
    for _ in range(3):
        hit = [n for n in nodes() if d in n.name]
        if hit: at(hit[0].x, hit[0].y); tap("Save", last=True); return
        tap("Change to next month")
    raise Miss("no day " + d)
def new_account(name, amount):
    settings("Accounts"); tap("Add"); field("Name", name); back(); tap("Balance now"); digits(amount); tap("Save", last=True); time.sleep(1); tap("Save"); time.sleep(1)

@case
def bill_menu():
    "Making bills; paid, skip and remove, each with undo; installments in net worth"
    fresh(perms=SMS); settings("Bills and installments"); look("no-bills"); bill("Rent", "3000"); bill("Fridge", "500", ends="10", on="Ask me", remind=True); look("bills"); 
    settings("Accounts"); look("accounts-owe"); has("installments owed", "Installments", "5,000")
    for what, word in (("Paid", "Paid"), ("Skip this time", "Skipped"), ("Remove", "Removed")):
        settings("Bills and installments"); tap("Fridge"); tap("More"); look("bill-menu", pic=False); tap(what); time.sleep(0.5); now = look("bill-" + word, pic=False); check("Undo" in now, f"undo after {what}")
        if "Undo" in now: tap("Undo"); time.sleep(1); look(f"undone-{word}", pic=False); check(any("10 left" in t or "10" in t for t in texts()), f"as before after undoing {what}")
    settings("Bills and installments"); tap("Fridge"); tap("More"); tap("Paid"); time.sleep(6); tap("Fridge"); look("bill-history", pic=False); tab_home(); look("home-coming", pic=False); tab("Transactions"); look("coming-in-list")
def tab_home(): restart()

@case
def due_days():
    "9 in the morning: written down, asked, reminded the day before, waiting for the bank"
    fresh(perms=SMS); new_account("Test Bank", "9000"); clock(today("%Y-%m-%d") + " 08:00")
    bill("Rent", "3000", on="Write it down"); bill("Fridge", "500", ends="10", on="Ask me"); bill("Internet", "400", account="Test Bank", day=2, remind=True); clear_notes()
    run_jobs(); log("  notes at 8, today:", notes()); check(not notes(), "quiet before the day")
    clock(today("%Y-%m-%d", 1) + " 09:03"); restart(); run_jobs(); n = notes(); log("  notes on the day:", n); shade(); shot("shade-bills")
    check(any("Rent" in x[1] and "Not paid" in x[3] for x in n), "Rent written down and told"); check(any("Did you pay" in x[1] and "Fridge" in x[1] for x in n), "asks about Fridge"); check(any("Internet" in x[1] and "tomorrow" in x[1] for x in n), "reminds of Internet the day before")
    shade_tap("Not yet"); close_shade(); time.sleep(1); log("  notes after Not yet:", notes()); restart(); tab("Review"); look("review-after-not-yet", pic=False); tab("Transactions"); look("list-on-the-day", pic=False)
    shade(); shade_tap("Not paid"); close_shade(); time.sleep(1); restart(); tab("Transactions"); look("after-not-paid", pic=False); tab("Review"); look("review-not-paid")
    clock(today("%Y-%m-%d", 3) + " 09:03"); run_jobs(); n = notes(); log("  notes three days later:", n); check(any("Did you pay" in x[1] for x in n), "asks again after three days"); shade(); shade_tap("Paid"); close_shade(); time.sleep(1); settings("Bills and installments"); look("bills-after-paid", pic=False)
    clock(today("%Y-%m-%d", 1) + " 09:03"); run_jobs(); restart(); tab("Review"); look("review-waiting"); has("asks about the bank bill that never came", "Internet")

@case
def bank_pays_bill():
    "A bank message pays a bill, and with another amount"
    fresh(perms=SMS); bank("10.00", "TEST CAFE", "5,000.00"); time.sleep(1); accs = "CA"
    settings("Accounts"); names = look("accs", pic=False); acc = next((t for t in names if "2468" in t), None)
    clock(today("%Y-%m-%d") + " 10:00"); bill("TEST GYM", "300", account=acc, day=0) if acc else None
    bank("300.00", "TEST GYM", "4,700.00"); settings("Bills and installments"); look("bill-paid-by-bank"); tap("TEST GYM"); look("bill-linked", pic=False); restart(); tab("Review"); look("review-bill", pic=False)
    clock(today("%Y-%m-%d", 30) + " 10:00"); bank("345.00", "TEST GYM", "4,355.00"); log("  notes, other amount:", notes()); settings("Bills and installments"); look("bill-second", pic=False)

@case
def repeats_noticed():
    "The same shop three months running"
    fresh(perms=SMS); base = today("%Y-%m-%d")
    for m in (60, 30, 0):
        clock((datetime.datetime.strptime(base, "%Y-%m-%d") + datetime.timedelta(days=60 - m)).strftime("%Y-%m-%d") + " 12:00"); bank("199.00", "TEST TV", "5,000.00")
    restart(); tab("Review"); look("review-repeats"); has("asks if it repeats", "repeat every month"); tap("Yes"); time.sleep(1); look("repeats-yes", pic=False)

if __name__ == "__main__": main(sys.argv[1:])
