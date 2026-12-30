from lib import *
import sys

@case
def filters():
    "The filter sheet, coming up, and Review's remaining buttons"
    fresh(perms=SMS); add("120", where="Lunch", category="Eating out"); add("300", where="Market", category="Groceries"); add("900", kind="Received", where="Salary"); 
    tab("Transactions"); tap("Filter"); look("filter-sheet"); now = texts()
    for w in ("Received", "Groceries"):
        if w in now: tap(w, last=True); look("filter-" + w, pic=False)
    back(); look("filtered", pic=False); tap("Filter"); look("filter-again", pic=False)
    c = [t for t in texts() if re.search("clear|reset|all", t, re.I)]; log("   ways to clear:", c)
    if c: tap(c[-1]); time.sleep(1); look("filter-cleared", pic=False)

@case
def review_rest():
    "Different, and All correct"
    fresh(perms=SMS); bank("333.00", "TEST MARKET", "9,000.00"); sms("TestPay", "You paid EGP 333.00 at TEST MARKET successfully. Thank you"); restart(); tab("Review"); undo_now("Different", "different payments", press=False); time.sleep(4); look("after-different", pic=False)
    if is_there("Yes"): tap("Yes"); time.sleep(4)
    undo_now("All correct", "all correct", press=False); time.sleep(5); look("after-all-correct", pic=False); tab("Transactions"); look("list-after", pic=False)

@case
def received_dot():
    "Top categories tile and its filter"
    fresh(); add("120", where="Lunch", category="Eating out"); add("300", where="Market", category="Groceries"); tap("Settings"); tap("Home tiles"); time.sleep(1); tap("Top categories", last=True, scroll=6); tap("Done"); down(); down(); look("top-tile", pic=False); tap("Eating out", last=True); time.sleep(1); look("top-tile-opened", pic=False); tab("Home"); tab("Transactions"); look("transactions-later", pic=False)

if __name__ == "__main__": main(sys.argv[1:])
