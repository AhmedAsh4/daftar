from lib import *
import sys

@case
def search_amount():
    "Searching for an amount the way it is written on screen"
    fresh(); add("1240", where="Fridge shop"); restart(); tab("Transactions"); has("shown as", "1,240"); tap("Search"); typ("1240"); has("without a comma", "Fridge shop"); 
    tap("Clear"); typ("1,240"); look("search-comma"); has("with the comma it is shown with", "Fridge shop")

@case
def other_currency():
    "Pounds moved into a dollar account, and dollars spent from pounds"
    fresh(); time.sleep(6); run_jobs(); settings("Accounts"); tap("Add"); field("Name", "Dollars"); back(); tap("Currency"); tap("USD"); tap("Balance now"); digits("100"); tap("Save", last=True); time.sleep(1); tap("Save"); time.sleep(1)
    tap("Add"); field("Name", "Test Bank"); back(); tap("Balance now"); digits("10000"); tap("Save", last=True); time.sleep(1); tap("Save"); time.sleep(1); look("worth-before")
    restart(); tap("Add transaction"); digits("5000"); tap("Close the keypad"); tap("Transfer"); tap("Cash"); tap("Test Bank"); tap("To"); tap("Dollars"); look("transfer-to-dollars", pic=False); tap("Save"); time.sleep(1); settings("Accounts"); look("worth-after")
    restart(); tap("Add transaction"); digits("10"); tap("Currency"); tap("USD"); tap("Close the keypad"); tap("Cash"); tap("Test Bank"); field("Where", "Web shop"); back(); tap("Save"); time.sleep(1); look("home-after-dollar-spend"); settings("Accounts"); look("worth-after-spend", pic=False)

@case
def same_account_transfer():
    "A transfer with nowhere to go"
    fresh(); tap("Add transaction"); digits("100"); tap("Close the keypad"); tap("Transfer"); tap("Save"); time.sleep(1); look("transfer-to-nobody", pic=False); tab("Transactions"); look("transfer-to-nobody-list", pic=False)

@case
def bill_date_and_edit():
    "Changing and leaving a bill; how many payments with the money keypad"
    fresh(); settings("Bills and installments"); tap("Add"); digits("900"); tap("Close the keypad"); field("Name", "Loan"); back(); tap("Ends"); tap("After a number of payments"); look("how-many", pic=True); digits("2.5"); look("how-many-half", pic=False); back(); back(); back(); back(); look("leaving-bill", pic=False)

@case
def many():
    "120 payments: does the list and the chart stay quick"
    fresh(); sh("true")
    w = '\ufeffDate,Time,Type,Amount,Currency,In pounds,Account,To account,Category,Where\r\n'
    base = datetime.datetime.strptime(today("%Y-%m-%d"), "%Y-%m-%d")
    for i in range(1500):
        d = base - datetime.timedelta(days=i // 4); w += f"{d:%Y-%m-%d},{8 + i % 12:02d}:{i % 60:02d}:{i % 59:02d},Spending,{20 + i % 300}.00,EGP,{20 + i % 300}.00,Cash,,{['Groceries', 'Eating out', 'Transport', 'Shopping'][i % 4]},Shop {i % 40}\r\n"
    p = OUT / "many.csv"; p.write_text(w, encoding="utf-8"); adb("push", str(p), "/sdcard/Download/many.csv"); sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/many.csv"); time.sleep(3)
    settings("Import"); tap("Choose the file"); time.sleep(3)
    if not is_there("many.csv"): tap("Show roots"); tap("Downloads"); time.sleep(2)
    tap("many.csv"); time.sleep(4); look("many-check"); b = [n for n in named() if n.name.startswith("Add ")]; at(b[-1].x, b[-1].y, 6); look("many-added", pic=False)
    restart(); look("many-home"); tab("Transactions"); look("many-list", pic=False); sh("dumpsys gfxinfo " + APP + " reset"); [down() for _ in range(6)]; log(re.findall(r"(Total frames.*|Janky frames:.*|90th.*|99th.*)", sh("dumpsys gfxinfo " + APP))[:4]); tab("Home"); tap("Spent"); look("many-pace"); tap("Months"); look("many-months"); tap("Days"); look("many-days"); restart(); tab("Budgets"); look("many-budgets"); settings("Spent") if False else None
    settings("Import"); tap("Daftar"); tap("Remove", last=True); time.sleep(5); look("many-taken-back", pic=False)

@case
def ask_open():
    "Opening Ask Daftar and its ready questions on this Android"
    fresh(); tap("Ask Daftar"); time.sleep(3); look("ask-open")
    if crashes(): return
    for q in ("How much did I spend this month?", "What did I spend the most on?", "Am I spending more than last month?", "My biggest payments this month", "How much do I have now?"):
        tap(q); look("ask-" + re.sub(r"\W+", "-", q)[:20], pic=False); back()

@case
def old_tour():
    "Every page but Ask, on this Android"
    fresh(perms=("READ_SMS", "RECEIVE_SMS")); 
    for t in ("Transactions", "Review", "Budgets"): tab(t); look("tour-" + t)
    tap("Set a limit"); look("tour-set-limit", pic=False); back(); tab("Home"); tap("Spent"); look("tour-spending", pic=False); back(); crashes()
    for row in ("Accounts", "Categories", "Bills and installments", "Exchange rates", "Ignored messages", "Offline models", "Evening cash check-in", "Back up", "Import", "Export", "Language", "Theme"):
        settings(row); look("tour-" + row.replace(" ", "-"), pic=row in ("Export", "Offline models")); crashes()
    bank("used", 250) if False else None

@case
def ask_model():
    "Ask Daftar with its model: download, typed questions, a question it can't answer, chips"
    fresh(); add("120", where="Lunch", category="Eating out"); add("300", where="Market", category="Groceries"); tap("Ask Daftar"); d = [t for t in texts() if t.startswith("Download")]; tap(d[0]); time.sleep(3); look("ask-downloading")
    for _ in range(90):
        if not is_there("Download", part=True) and not is_there("Cancel"): break
        time.sleep(3)
    look("ask-has-model")
    for q in ("how much did I spend on groceries this month", "what did I pay at Lunch", "should I buy a car", "how much did I spend yesterday"):
        e = [n for n in nodes() if n.a.get("class", "").endswith("EditText") or n.name == "Ask Daftar"]; at(e[-1].x, e[-1].y); typ(q); t = time.time(); sh("input keyevent ENTER")
        for _ in range(40):
            if not is_there("Stop"): break
            time.sleep(1)
        time.sleep(2); look("typed-" + q.replace(" ", "-")[:24]); log(f"   took about {time.time() - t:.0f} s"); crashes()

@case
def big_text():
    "The largest text size"
    fresh(); add("120", where="Lunch", category="Eating out"); sh("settings put system font_scale 2.0"); restart(); look("huge-home", pic=True); tap("Spent"); look("huge-spending"); back(); tab("Transactions"); look("huge-list"); tab("Budgets"); look("huge-budgets"); tab("Home"); tap("Add transaction"); look("huge-add"); tap("Close the keypad"); look("huge-form"); restart(); tap("Settings"); look("huge-settings"); settings("Offline models"); look("huge-models"); sh("settings put system font_scale 1.0")

if __name__ == "__main__": main(sys.argv[1:])
