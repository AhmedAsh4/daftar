from lib import *
import sys

@case
def empty_tour():
    "Every page of an empty app"
    fresh(); look("empty-home")
    tap("Ask Daftar"); look("empty-ask")
    for q in ("How much did I spend this month?", "What did I spend the most on?", "Am I spending more than last month?", "My biggest payments this month", "How much do I have now?"):
        tap(q); look("empty-" + re.sub(r"\W+", "-", q)[:20], pic=False); back()
    back(); has("back on Home", "Ask Daftar", "Budgets")
    for t in ("Transactions", "Review", "Budgets"): tab(t); look("empty-" + t)
    tap("Set a limit"); look("empty-set-limit", pic=False); back()
    tab("Home"); tap("Spent"); look("empty-spending"); back()
    for row in ("Accounts", "Categories", "Bills and installments", "Exchange rates", "Ignored messages", "Offline models", "Evening cash check-in", "Back up", "Import", "Export", "Language", "Theme"):
        settings(row); look("empty-" + row.replace(" ", "-"), pic=row in ("Exchange rates", "Offline models", "Export", "Import", "Accounts", "Categories", "Evening cash check-in"))
    settings(); look("settings-top"); down(); down(); look("settings-bottom")

@case
def add_by_hand():
    "Spending, money in, sums, Where, category, the cash balance"
    fresh(); add("120", where="Lunch", category="Eating out"); look("after-120-lunch")
    log("   cash after one lunch and nothing else:", [t for t in texts() if "120" in t])
    add("40+35", where="Taxi", category="Transport"); has("sum worked out", "195")
    add("5000", kind="Received", where="Salary"); look("after-salary")
    has("cash is 5000-195", "4,805")
    tab("Transactions"); look("transactions-by-hand"); has("three payments", "Lunch", "Taxi", "Salary")
    tap("Taxi"); look("edit-taxi"); tap("More"); look("edit-menu", pic=False)
    tap("Did not happen"); time.sleep(1); look("after-did-not-happen", pic=False); lacks("gone from the list", "Taxi")
    is_undo = is_there("Undo"); log("   offers undo after 'Did not happen':", is_undo)
    tap("Search"); typ("Taxi"); look("search-dismissed"); has("search finds it", "Taxi", "Did not happen")
    tap("Did not happen", last=True); tap("More"); tap("It did happen"); back(); back(); tab("Transactions"); has("it is back", "Taxi")

@case
def leaving():
    "What Back and the cross do in the form"
    fresh()
    def show(what): log(f"   {what}:", "keypad" if is_there("Close the keypad") else "", "form" if is_there("Transfer") else "", "asks to leave" if is_there("Leave without saving?") else "", "home" if is_there("Budgets") else "")
    tap("Add transaction"); show("opened"); back(); show("back 1"); back(); show("back 2"); back(); show("back 3"); restart()
    tap("Add transaction"); tap("Close the keypad"); show("keypad closed by its arrow"); back(); show("back 1"); back(); show("back 2"); restart()
    tap("Add transaction"); tap("Close"); show("cross at once"); restart()
    tap("Add transaction"); digits("55"); show("55 typed"); back(); show("back 1"); back(); show("back 2"); shot("leave-question"); restart()
    tap("Add transaction"); digits("55"); tap("Close"); show("55 and the cross"); restart()
    tap("Add transaction"); digits("5/0"); look("divide-by-zero"); restart()

@case
def turning():
    "Turning the phone and the system ending the app in the form, a repeating payment"
    fresh(); tap("Add transaction"); digits("77"); sh("cmd window user-rotation lock 1; settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); look("add-landscape")
    has("amount kept when turned", "77"); sh("cmd window user-rotation lock 0; settings put system user_rotation 0"); time.sleep(3); has("amount kept when turned back", "77")
    home_key(); sh(f"am kill {APP}"); time.sleep(1); start(); has("amount kept after the system ended the app", "77"); look("after-kill", pic=False)
    if is_there("Close the keypad"): tap("Close the keypad")
    field("Where", "Netflix"); back(); tap("Repeats"); tap("Every month"); tap("Save"); time.sleep(1)
    settings("Bills and installments"); look("bill-from-payment"); has("a bill was made", "Netflix")

@case
def currencies():
    "A payment in dollars, with and without a rate"
    sh("svc wifi disable; svc data disable"); time.sleep(3); fresh()
    tap("Add transaction"); digits("10"); tap("Currency"); look("currency-sheet", pic=False); tap("USD"); look("usd-amount", pic=False)
    tap("Close the keypad"); field("Where", "Web shop"); back(); tap("Save"); time.sleep(1); look("home-usd-no-rate")
    tap("Spent"); look("spending-usd-no-rate", pic=False); back(); tab("Budgets"); look("budgets-usd-no-rate", pic=False); tab("Review"); look("review-usd-no-rate")
    tap("Exchange rates"); look("rates-offline"); tap("USD"); digits("50"); tap("Save"); time.sleep(1); back(); has("question gone", "Nothing to review")
    tab("Home"); has("priced", "500")
    sh("svc wifi enable; svc data enable"); time.sleep(8); run_jobs(); time.sleep(8); settings("Exchange rates"); look("rates-online")

@case
def accounts():
    "Bank, card with a limit, wallet, gold; transfers; joining two; net worth"
    fresh(); settings("Accounts"); tap("Add"); look("new-account", pic=False)
    field("Name", "Test Bank"); back(); tap("Balance now"); digits("10000"); tap("Save", last=True); time.sleep(1); tap("Save"); time.sleep(1); has("bank", "Test Bank", "10,000")
    tap("Add"); field("Name", "Test Card"); back(); tap("Type"); look("types", pic=False); tap("Credit card"); tap("Credit limit"); digits("20000"); tap("Save", last=True); time.sleep(1); look("card-form", pic=False); tap("Save"); time.sleep(1)
    tap("Add"); field("Name", "Test Wallet"); back(); tap("Type"); tap("Wallet"); tap("Balance now"); digits("300"); tap("Save", last=True); time.sleep(1); tap("Save"); time.sleep(1)
    tap("Add"); field("Name", "Ring"); back(); tap("Type"); tap("Gold"); look("gold-form", pic=False); tap("Weight now"); digits("5"); tap("Save", last=True); time.sleep(1); tap("Save"); time.sleep(1); look("accounts")
    tap("Test Card"); look("card-account"); tap("Change"); look("card-change", pic=False); back(); back()
    tap("Test Bank"); tap("Change"); look("bank-change"); log("   a way to delete an account:", [t for t in texts() if re.search("remove|delete", t, re.I)])
    tap("This is the same account as"); look("merge-list", pic=False); tap("Test Wallet"); look("merge-question", pic=False); tap("Cancel"); back(); back(); back(); back()
    tab("Home"); look("home-accounts")
    tap("Add transaction"); digits("1000"); tap("Close the keypad"); tap("Transfer"); look("transfer-form", pic=False); tap("Cash"); tap("Test Bank"); tap("To"); tap("Cash"); tap("Save"); time.sleep(1); look("home-after-transfer", pic=False); has("moved", "9,000", "1,000")
    tap("Add transaction"); digits("250"); tap("Close the keypad"); tap("Cash"); tap("Test Card"); field("Where", "Shoes"); back(); tap("Save"); time.sleep(1); tab("Home"); look("home-card-spend")
    tap("Add transaction"); digits("250"); tap("Close the keypad"); tap("Transfer"); tap("Cash"); tap("Test Bank"); tap("To"); tap("Test Card"); tap("Save"); time.sleep(1); tab("Transactions"); look("transfers-list", pic=False)
    settings("Accounts"); look("accounts-end", pic=False)

@case
def count_cash():
    "Counting cash up and down"
    fresh(); tap("Cash", minY=300); look("cash-account"); tap("Count cash"); look("count-cash", pic=False); digits("500"); tap("Save"); time.sleep(1); has("counted", "500"); look("counted", pic=False)
    tap("Count cash"); digits("380"); look("count-less"); tap("Count 120 as spending"); tap("Save"); time.sleep(1); look("counted-less", pic=False); back(); has("spent", "120"); 

@case
def categories():
    "A new one, one inside it, removing it"
    fresh(); add("60", where="Vet", category="Other"); settings("Categories"); tap("Add"); look("new-category"); field("Name in English", "Pets"); back(); tap("Save"); time.sleep(1); 
    find("Pets", scroll=8); tap("Pets"); tap("Part of"); tap("Home", last=True); tap("Save"); time.sleep(1); look("category-inside", pic=False)
    back(); back(); tab("Transactions"); tap("Vet"); tap("Other"); look("category-grid"); tap("Pets"); tap("Save"); time.sleep(1); has("recategorised", "Pets")
    settings("Categories"); find("Pets", scroll=8); tap("Pets"); tap("Remove"); look("remove-category", pic=False); tap("Remove", last=True); time.sleep(1); back(); back(); tab("Transactions"); look("after-category-gone", pic=False)

@case
def budgets():
    "Limits, warnings, taking them off, older months"
    fresh(perms=("POST_NOTIFICATIONS",)); tab("Budgets"); tap("spent"); look("limit-sheet", pic=False); digits("1000"); tap("Save"); time.sleep(1); has("limit set", "left this month")
    tab("Home"); add("850", where="Shop", category="Shopping"); time.sleep(2); log("  notes:", notes()); check(any("80%" in n[1] for n in notes()), "warned at 80%")
    add("200", where="Shop2", category="Shopping"); time.sleep(2); log("  notes:", notes()); check(any("used up" in n[1] for n in notes()), "warned at 100%")
    tab("Budgets"); look("budget-over"); tap("Shopping"); digits("500"); tap("Save"); time.sleep(2); look("budget-category"); log("  notes:", notes())
    shade(); shot("shade-budget"); ok = shade_tap("The limit for the month is used up", part=True); look("from-budget-note", pic=False)
    tap("over", scroll=0); look("limit-edit", pic=False); tap("Remove"); time.sleep(1); look("limit-gone", pic=False)
    m = [t for t in texts() if re.fullmatch(r"[A-Z][a-z]+", t) and t in "January February March April May June July August September October November December".split()]
    tap(m[0]); look("month-list", pic=False); tap("November"); look("budgets-november")

@case
def merge_two():
    "Same as another transaction"
    fresh(); add("99", where="Alpha"); add("99", where="Beta"); tab("Transactions"); tap("Beta"); tap("More"); tap("Same as another transaction"); look("merge-sheet", pic=False); tap("Alpha", last=True); time.sleep(2); look("merged", pic=False); back(); back(); tab("Transactions"); look("after-merge", pic=False)

@case
def payback():
    "Money back for a purchase"
    fresh(); add("600", where="Dinner", category="Eating out"); tap("Add transaction"); digits("400"); tap("Close the keypad"); tap("Received"); tap("Income"); look("income-kind", pic=False); tap("Paying me back"); time.sleep(1); look("payback-sheet"); tap("Dinner"); look("payback-picked", pic=False); tap("Save", last=True); time.sleep(1); look("payback-form", pic=False); tap("Save"); time.sleep(1); look("home-after-payback", pic=False)
    has("only my part counts", "200"); tab("Transactions"); tap("Dinner"); look("dinner-yours"); has("my part", "Yours 200")

@case
def spending_page():
    "Charts with two months of payments"
    fresh(); add("300", where="Groceries shop", category="Groceries")
    tap("Add transaction"); digits("900"); tap("Close the keypad"); field("Where", "Old shop"); back(); tap("Category"); tap("Shopping"); tap("Date"); look("date-picker", pic=False)
    tap("Change to previous month"); 
    d = [n for n in nodes() if re.search(r"\b10\b", n.name) and "December" not in n.name and n.on("enabled")]
    at(d[0].x, d[0].y); tap("Save", last=True); time.sleep(1); look("dated-back", pic=False); tap("Save"); time.sleep(1)
    tap("Spent"); look("pace"); at(540, 1100); look("pace-tapped", pic=False); tap("Months"); look("months"); tap("Days"); look("days")
    tap("Yesterday: nothing"); look("day-picked", pic=False)
    tap("Pace"); tap("Groceries", scroll=3); look("category-page"); restart()
    for q in ("How much did I spend this month?", "What did I spend the most on?", "Am I spending more than last month?", "My biggest payments this month", "How much do I have now?"):
        tap("Ask Daftar"); tap(q); look("ask-" + re.sub(r"\W+", "-", q)[:22]); back(); back()
    tap("Ask Daftar"); tap("How much did I spend this month?"); tap("December"); look("ask-dates", pic=False); tap("November"); has("asks November", "900"); tap("Spent"); look("ask-kinds", pic=False); tap("Received"); look("ask-received-none", pic=False)

if __name__ == "__main__": main(sys.argv[1:])
