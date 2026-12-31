"""Measures a bench build of Daftar on an emulator, and saves what it works out from invented data.

    ./gradlew :app:assembleBench
    py -3 tools/bench/bench.py before.json --apk app/build/outputs/apk/bench/app-bench.apk
    py -3 tools/bench/bench.py --compare before.json after.json

Only for an emulator: it needs `adb root`, sets the clock and clears the data of the bench app. Emulator times say how two
builds compare, not how long anything takes on a phone. Name parts, such as `startup sms`, to run only those. Without
--apk it goes on with the app and the data of the last run.
"""

import argparse
import hashlib
import json
import re
import statistics
import struct
import subprocess
import sys
import tempfile
import time
import zipfile
from pathlib import Path

APP = "dev.ahmedashraaff.daftar.bench"
MAIN = f"{APP}/dev.ahmedashraaff.daftar.ui.MainActivity"
HOME = "Accounts|Spent|Shopping|Free until payday|After"
NOW = 1797760800000  # Seed.kt's NOW
DATA = f"/data/data/{APP}"
SAVED = "/data/local/tmp/daftar-bench"
RUNS = 10


def adb(*arguments: str, check: bool = True) -> str:
    done = subprocess.run(["adb", *arguments], capture_output=True, encoding="utf-8", errors="replace")
    if check and done.returncode:
        raise SystemExit(f"adb {arguments}: {done.stderr or done.stdout}")
    return done.stdout.replace("\r", "")


def shell(command: str) -> str:
    return adb("shell", command, check=False)


def call(method: str, argument: str = "-", **extras) -> dict:
    more = "".join(f" --extra {name}:{'i' if isinstance(value, int) else 's'}:'{value}'" for name, value in extras.items())
    said = shell(f"content call --uri content://{APP} --method {method} --arg '{argument}'{more}")
    found = re.search(r"\{out=(\{.*\})\}\]", said, re.S)
    if not found:
        raise SystemExit(f"{method} {argument}: {said[-800:]}")
    result = json.loads(found[1])
    if "error" in result:
        raise SystemExit(f"{method} {argument}: {result['error']}")
    return result


def saved(name: str) -> str:
    return shell(f"cat {DATA}/files/bench/{name}")


def summary(values: list) -> dict:
    return {"median": round(statistics.median(values), 2), "min": round(min(values), 2), "max": round(max(values), 2), "runs": len(values)}


def draw(is_on: bool):
    """The emulator draws in software, which hides what the app itself takes. Off for all but frames and memory."""
    shell(f"setprop debug.hwui.drawing_enabled {int(is_on)}")


def set_clock():
    shell(f"cmd alarm set-time {NOW}")


def stop():
    shell(f"am force-stop {APP}")


def restore():
    """Puts back the data as it was seeded."""
    stop()
    shell(f"rm -rf {DATA}/databases {DATA}/shared_prefs {DATA}/no_backup; cp -a {SAVED}/* {DATA}/")
    set_clock()


def start(marker: str = HOME) -> tuple[float, float]:
    """Starts the app from nothing. Returns the milliseconds to the first frame and to a filled Home."""
    stop()
    said = shell(f"am start -W -n {MAIN} --es marker '{marker}'")
    if "LaunchState: COLD" not in said:
        raise SystemExit(said)
    return float(re.search(r"TotalTime: (\d+)", said)[1]), call("filled")["ms"]


def compile_app():
    """Compiles the app as a phone does in the first night after installing it, by the profile inside the APK."""
    stop()
    shell(f"am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE {APP}/androidx.profileinstaller.ProfileInstallReceiver")
    time.sleep(2)
    stop()
    shell(f"cmd package compile -m speed-profile -f {APP}")


def set_up(apk: str | None):
    if not adb("get-serialno").startswith("emulator-"):
        raise SystemExit("This is not an emulator")
    adb("root")
    time.sleep(1)
    adb("wait-for-device")
    shell("settings put global auto_time 0; settings put global auto_time_zone 0; cmd alarm set-timezone Africa/Cairo; svc power stayon true; wm dismiss-keyguard")
    # No rates may arrive while it is measured.
    shell("cmd connectivity airplane-mode enable")
    for name in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        shell(f"settings put global {name} 0")
    draw(False)
    if not apk and shell(f"ls {SAVED} 2>/dev/null").strip():
        return  # What the last run installed and seeded.
    if apk:
        adb("install", "-r", "-g", apk)
    stop()
    shell(f"pm clear {APP}")
    for name in ("RECEIVE_SMS", "READ_SMS", "POST_NOTIFICATIONS", "RECORD_AUDIO"):
        shell(f"pm grant {APP} android.permission.{name}")
    shell(f"appops set {APP} WRITE_SMS allow; appwidget grantbind --package {APP} --user 0")
    shell("content delete --uri content://sms")
    compile_app()
    set_clock()
    print(call("seed")["totals"])
    call("settle")
    stop()
    # The scan of the empty inbox at the first start can note that Daftar starts today, and it then reads nothing older.
    shell(f"sed -i /startsAt/d {DATA}/shared_prefs/capture.xml")
    shell(f"rm -rf {SAVED}; mkdir -p {SAVED}; cp -a {DATA}/databases {DATA}/shared_prefs {DATA}/no_backup {SAVED}/")


# What each part measures.

def results(_) -> dict:
    """Not a time: everything the app says about the seeded data, which must never change."""
    restore()
    found = {"calculations": call("golden") and saved("golden.txt"), "recording": call("replay") and saved("replay.txt")}
    start()
    # Badge and cards arrive on their own.
    call("settle")
    found["home"] = call("tree") and saved("tree.txt")
    for name, route, marker, places in SCREENS:
        call("route", route, marker=marker)
        for place in places:
            if place:
                call("scroll", str(place))
            call("settle")
            call("tree")
            found[f"{name} {place}"] = saved("tree.txt")
        call("go", "back:", marker="Accounts")
    call("route", "search", marker="Back")
    for words in ("test cafe", "150", "uber", "no such thing"):
        call("go", f"type:{words}", marker="Nothing found" if "no such" in words else "")
        call("settle")
        call("tree")
        found[f"search {words}"] = saved("tree.txt")
    return found


SCREENS = [
    ("transactions", "transactions", "Transactions|Coming up", (0, 40, 700, 10800)),
    ("review", "review", "Review", (0,)),
    ("budgets", "budgets", "Budgets", (0,)),
    ("spending", "spending", "Where it went", (0, 6)),
    ("category", "spending/1/2026-11", "Groceries", (0, 5)),
    ("account", "account/1", "Transactions", (0, 60)),
    ("edit", "edit/9000", "Amount", (0,)),
    ("export", "export", "Export", (0,)),
    ("bills", "bills", "Rent", (0,)),
    ("ask", "ask", "How much did I spend this month?", (0,)),
]


def startup(runs) -> dict:
    restore()
    start()
    times = [start() for _ in range(runs)]
    return {"first frame ms": summary([one for one, _ in times]), "home filled ms": summary([one for _, one in times])}


def screens(runs) -> dict:
    restore()
    start()
    call("settle")
    times = {}

    def note(name, result):
        times.setdefault(name, []).append(result["ms"])

    for turn in range(runs + 1):
        if turn == 1:
            times.clear()
        note("open transactions ms", call("go", "click:Transactions", marker="Coming up"))
        call("settle")
        call("go", "click:Home", marker=HOME)
        note("open spending ms", call("route", "spending", marker="Where it went"))
        call("settle")
        call("go", "back:", marker=HOME)
        note("open search and find ms", call("route", "search", marker="Back", then="test cafe", thenMarker="TEST CAFE"))
        call("settle")
        call("go", "type:qqq", marker="Nothing found")
        note("search as typed ms", call("go", "type:test cafe", marker="TEST CAFE"))
        call("go", "back:", marker=HOME)
        note("open ask ms", call("route", "ask", marker="How much did I spend this month?"))
        call("settle")
        note("ask ready question ms", call("go", "click:How much did I spend this month?", marker="How much did I spend this month?|Spent|Category"))
        call("route", "home", marker=HOME)
        call("settle")
    return {name: summary(all) for name, all in times.items()}


def pages(runs) -> dict:
    """As in screens, but from a Home that has been left alone for so long that nothing of another page is kept."""
    restore()
    start()
    times = {}
    opened = [("transactions", "Coming up"), ("spending", "Where it went"), ("search", "TEST CAFE"), ("ask", "How much did I spend this month?")]
    for turn in range(runs + 1):
        for page, marker in opened:
            time.sleep(6)
            if page == "transactions":
                result = call("go", "click:Transactions", marker=marker)
            elif page == "search":
                result = call("route", page, marker="Back", then="test cafe", thenMarker=marker)
            else:
                result = call("route", page, marker=marker)
            if turn > 0:
                times.setdefault(f"open {page} after a pause ms", []).append(result["ms"])
            call("settle")
            call("go", "click:Home" if page == "transactions" else "back:", marker=HOME)
    return {name: summary(all) for name, all in times.items()}


def scroll(runs) -> dict:
    restore()
    draw(True)
    start()
    call("go", "click:Transactions", marker="Coming up")
    call("settle")
    found = []
    for turn in range(runs + 1):
        call("frames")
        for _ in range(3):
            shell("input swipe 540 1800 540 500 120")
        call("settle")
        found.append(call("frames"))
    draw(False)
    found = found[1:]
    return {
        "scroll frames": summary([one["frames"] for one in found]),
        "scroll slow frames %": summary([100 * one["slow"] / max(one["frames"], 1) for one in found]),
        "scroll main thread p50 ms": summary([one["uiP50"] for one in found]),
        "scroll main thread p95 ms": summary([one["uiP95"] for one in found]),
    }


def memory(runs) -> dict:
    def used() -> float:
        call("settle")
        return int(re.search(r"TOTAL PSS:\s+(\d+)", shell(f"dumpsys meminfo {APP}"))[1]) / 1024

    restore()
    draw(True)
    found = {"home": [], "transactions": [], "ask open": [], "background": []}
    for _ in range(max(runs // 3, 3)):
        start()
        found["home"].append(used())
        call("go", "click:Transactions", marker="Coming up")
        found["transactions"].append(used())
        call("route", "ask", marker="How much did I spend this month?")
        found["ask open"].append(used())
        shell("input keyevent KEYCODE_HOME")
        time.sleep(3)
        found["background"].append(used())
    draw(False)
    return {f"memory {name} MB": summary(all) for name, all in found.items()}


def sms(runs) -> dict:
    found = {}
    restore()
    call("sms", "bank", n=900)
    for kind in ("bank", "unknown", "advert"):
        if kind != "bank":
            call("sms", kind, n=901)
        all = [call("sms", kind, n=turn + 10 * len(kind)) for turn in range(runs)]
        found[f"sms {kind} cpu ms"] = summary([one["cpuMs"] for one in all])
        found[f"sms {kind} done ms"] = summary([one["ms"] for one in all])
        found[f"sms {kind} written KB"] = summary([one["writtenKb"] for one in all])
    for kind in ("bank", "unknown"):
        all = []
        for turn in range(runs):
            restore()
            all.append(call("sms", f"cold-{kind}", n=300 + turn))
        found[f"sms {kind}, app not running, cpu ms"] = summary([one["cpuMs"] for one in all])
        found[f"sms {kind}, app not running, written KB"] = summary([one["writtenKb"] for one in all])
    return found


def offset_of(symbol: str) -> tuple[str, int]:
    """The installed APK, and where in it SQLCipher's function [symbol] is."""
    path = shell(f"pm path {APP}").split(":", 1)[1].strip()
    with tempfile.TemporaryDirectory() as folder:
        copy = Path(folder) / "app.apk"
        adb("pull", path, str(copy))
        with zipfile.ZipFile(copy) as apk:
            entry = apk.getinfo("lib/x86_64/libsqlcipher.so")
            library = apk.read(entry)
        whole = copy.read_bytes()
    begin = entry.header_offset + 30 + sum(struct.unpack_from("<HH", whole, entry.header_offset + 26))
    sections, count = struct.unpack_from("<Q", library, 40)[0], struct.unpack_from("<H", library, 60)[0]
    tables = [struct.unpack_from("<IIQQQQIIQQ", library, sections + 64 * index) for index in range(count)]
    symbols = next(table for table in tables if table[1] == 11)
    names = tables[symbols[6]][4]
    for at in range(symbols[4], symbols[4] + symbols[5], 24):
        name, _, _, _, value, _ = struct.unpack_from("<IBBHQQ", library, at)
        if library[names + name:library.index(b"\0", names + name)].decode() == symbol:
            return path, begin + value
    raise SystemExit(f"No {symbol}")


def statements(_) -> dict:
    """How many statements one message takes. In a run of its own, because counting them takes time."""
    found = {}
    path, offset = offset_of("sqlite3_reset")  # Called once after each statement.
    restore()
    for kind in ("bank", "unknown", "advert"):
        call("sms", kind, n=950)
        pid = shell(f"pidof {APP}").strip()
        counting = subprocess.Popen(
            ["adb", "shell", f"simpleperf stat -p {pid} --uprobe 'p:reset {path}:{offset:#x}' -e uprobes:reset --duration 6"],
            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, encoding="utf-8")
        time.sleep(1.5)
        one = call("sms", kind, n=951)
        said = counting.communicate()[0]
        count = re.search(r"([\d,]+)\s+uprobes:reset", said)
        if not count:
            raise SystemExit(said)
        found[f"sms {kind} statements"] = int(count[1].replace(",", ""))
        found[f"sms {kind} rows written"] = one["rowsWritten"]
    return found


def scan(runs) -> dict:
    first, again = [], []
    shell("content delete --uri content://sms")
    restore()
    call("inbox", "1000")
    for _ in range(max(runs // 3, 3)):
        restore()
        one = call("scan", "new")
        totals = one["totals"]
        first.append(one)
        again.append(call("scan", "again"))
    shell("content delete --uri content://sms")
    return {
        "scan of 1000 new ms": summary([one["ms"] for one in first]), "scan of 1000 new cpu ms": summary([one["cpuMs"] for one in first]),
        "scan of 1000 new written KB": summary([one["writtenKb"] for one in first]),
        "scan of 1000 known ms": summary([one["ms"] for one in again]), "scan of 1000 known cpu ms": summary([one["cpuMs"] for one in again]),
        "scan totals": totals,
    }


def widget(runs) -> dict:
    """The same as [sms], with the widget on the home screen."""
    restore()
    call("widget")
    call("sms", "bank", n=900)
    all = [call("sms", "bank", n=500 + turn) for turn in range(runs)]
    # It outlives the data and even an update, and would be there in every later part.
    call("widget", "off")
    return {"sms bank with widget cpu ms": summary([one["cpuMs"] for one in all])}


def wakeups(_) -> dict:
    """Counted from what is planned, not waited for."""
    restore()
    start()
    call("settle")
    jobs = shell(f"dumpsys jobscheduler {APP}")
    return {"planned jobs": sorted(set(re.findall(r"PERIODIC: interval=\S+|Minimum latency: \S+", jobs))), "jobs": len(re.findall(r"^  JOB ", jobs, re.M))}


def size(_) -> dict:
    code = shell(f"du -sk $(dirname $(pm path {APP} | head -1 | cut -d: -f2)) | cut -f1").strip()
    return {"installed code KB (emulator, all bench ABIs)": int(code), "data KB": int(shell(f"du -sk {SAVED} | cut -f1"))}


QUESTIONS = """How much did I spend on Uber last month?
صرفت كام على المطاعم الشهر اللي فات؟
دخلي كام السنة دي
saraft kam 3ala el gym embare7
Compare groceries this month with last month
أكبر transaction في كارفور آخر ٣ شهور
رصيدي كام؟
Where does my money go?
دفعت كام لكريم في مارس
Can I afford a new laptop?"""


def models(runs) -> dict:
    """Ask and voice, with the files of --models: ask.gguf, voice.bin (a .tzf), silero_vad.onnx and speech.wav (16 kHz, mono, 16 bits)."""
    restore()
    shell(f"mkdir -p {DATA}/files/models {DATA}/files/bench")
    for name in ("ask.gguf", "voice.bin", "silero_vad.onnx"):
        adb("push", str(MODELS / name), f"{DATA}/files/models/{name}")
    adb("push", str(MODELS / "speech.wav"), f"{DATA}/files/bench/speech.wav")
    with tempfile.TemporaryDirectory() as folder:
        questions = Path(folder) / "questions.txt"
        questions.write_text(QUESTIONS, "utf-8", newline="\n")
        adb("push", str(questions), f"{DATA}/files/bench/questions.txt")
    shell(f"chown -R $(stat -c %u:%g {SAVED}/databases) {DATA}/files; restorecon -RFD {DATA} 2>/dev/null")
    found = {"ask": [], "voice": []}
    for method, file, n in (("ask", "questions.txt", len(QUESTIONS.splitlines())), ("voice", "speech.wav", 0)):
        for _ in range(max(runs // 3, 3)):
            start()
            call("settle")
            process = shell(f"pidof {APP}").strip()
            shell(f"echo 5 > /proc/{process}/clear_refs")
            one = call(method, file, n=n)
            one["peakMb"] = int(re.search(r"VmHWM:\s+(\d+)", shell(f"cat /proc/{process}/status"))[1]) / 1024
            found[method].append(one)
    said = {"ask answers": saved("answers.txt"), "voice text": saved("voice.txt")}
    shell(f"rm -rf {DATA}/files/models")
    return {
        "ask load ms": summary([one["loadMs"] for one in found["ask"]]), "ask first answer ms": summary([one["firstMs"] for one in found["ask"]]),
        "ask answer ms": summary([one["medianMs"] for one in found["ask"]]), "ask peak memory MB": summary([one["peakMb"] for one in found["ask"]]),
        "voice speech end to text ms": summary([one["ms"] for one in found["voice"]]), "voice peak memory MB": summary([one["peakMb"] for one in found["voice"]]),
        **said,
    }


def apk(_) -> dict:
    """The release APK by part. The bench build says nothing about it, for it also holds what the emulator needs."""
    with zipfile.ZipFile(RELEASE) as file:
        parts = {one.filename: one.compress_size for one in file.infolist()}
    named = {name: size for name, size in parts.items() if size > 50_000}
    return {"release APK bytes": RELEASE.stat().st_size, "release APK parts": named | {"everything else": RELEASE.stat().st_size - sum(named.values())}}


PARTS = {part.__name__: part for part in (results, startup, screens, pages, scroll, memory, sms, statements, scan, widget, wakeups, size, models, apk)}


def compare(before: dict, after: dict):
    for name, then in before.items():
        now = after.get(name)
        if now is None or name == "results":
            continue
        if isinstance(then, dict) and "median" in then:
            times = then["median"] / now["median"] if now["median"] else float("inf")
            isClear = now["max"] < then["min"] or now["min"] > then["max"]
            print(f"{name:48} {then['median']:>10} {now['median']:>10} {times:>7.2f}x {'' if isClear else '(spreads overlap)'}")
        else:
            print(f"{name:48} {then} -> {now}")
    if "results" in before and "results" in after:
        wrong = [name for name, text in before["results"].items() if after["results"].get(name) != text]
        print("Results differ: " + ", ".join(wrong) if wrong else f"Results are the same in all {len(before['results'])} places")
        raise SystemExit(1 if wrong else 0)


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("file")
    parser.add_argument("parts", nargs="*")
    parser.add_argument("--apk")
    parser.add_argument("--models", type=Path, help="a folder, for the part models")
    parser.add_argument("--release", type=Path, help="the release APK, for the part apk")
    parser.add_argument("--compare", action="store_true")
    parser.add_argument("--runs", type=int, default=RUNS)
    options = parser.parse_args()
    if options.compare:
        return compare(*(json.loads(Path(name).read_text("utf-8")) for name in (options.file, options.parts[0])))
    global MODELS, RELEASE
    MODELS, RELEASE = options.models, options.release
    wanted = options.parts or [name for name in PARTS if (name != "models" or MODELS) and (name != "apk" or RELEASE)]
    file = Path(options.file)
    found = json.loads(file.read_text("utf-8")) if file.exists() else {}
    if wanted != ["apk"]:
        set_up(options.apk)
    for name in wanted:
        began = time.time()
        part = PARTS[name](options.runs)
        if name == "results":
            # Only the checksums are worth keeping. The texts are for looking up what differs.
            found["results"] = {name: hashlib.sha256(text.encode()).hexdigest() for name, text in part.items()}
            folder = file.with_suffix("")
            folder.mkdir(exist_ok=True)
            for name, text in part.items():
                (folder / f"{name}.txt").write_text(text, "utf-8")
        else:
            found |= part
            print(json.dumps(part, indent=1, ensure_ascii=False))
        file.write_text(json.dumps(found, indent=1, ensure_ascii=False), "utf-8")
        print(f"{name}: {time.time() - began:.0f} s")


if __name__ == "__main__":
    main()
