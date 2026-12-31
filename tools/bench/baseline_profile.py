"""Writes down which code Daftar runs, for a phone to compile ahead of time: app/src/main/baselineProfiles.

    ./gradlew assembleBench -Pprofile
    python tools/bench/baseline_profile.py app/build/outputs/apk/bench/app-bench.apk

Needs an emulator, like bench.py. Run it again after larger changes. An old profile does no harm, it only helps less. A startup profile
beside it made the APK 3% larger and nothing faster.
"""

import re
import sys
import time
from pathlib import Path

from bench import APP, HOME, call, restore, set_clock, set_up, shell, start, stop

PROFILE = Path(__file__).parents[2] / "app/src/main/baselineProfiles/baseline-prof.txt"
RULE = re.compile(r"[HSP]*L[^\s]+;(->.+)?$")


def forget():
    """Compiled code is not written down again, so there may be none."""
    stop()
    shell(f"cmd package compile --reset {APP}; cmd package compile -m verify -f {APP}; rm -f /data/misc/profiles/*/0/{APP}/*.prof /data/misc/profiles/ref/{APP}/*.prof")


def seen() -> list[str]:
    shell(f"kill -SIGUSR1 $(pidof {APP})")
    time.sleep(3)
    stop()
    shell(f"cmd package dump-profiles --dump-classes-and-methods {APP}")
    rules = shell(f"cat /data/misc/profman/{APP}-primary.prof.txt").splitlines()
    return sorted({rule for rule in map(str.strip, rules) if RULE.match(rule) and "/daftar/bench/" not in rule})


def journeys():
    """What people do most, and what Daftar does by itself."""
    for turn in range(3):
        call("go", "click:Transactions", marker="Coming up")
        # The list stays where it was left, and its top is what the next turn waits for.
        for _ in range(4 if turn == 2 else 0):
            shell("input swipe 540 1800 540 500 120")
        call("settle")
        call("go", "click:Review", marker="Review")
        call("settle")
        call("go", "click:Budgets", marker="Budgets")
        call("settle")
        # "Home" is a category there too.
        call("route", "home", marker=HOME)
        call("route", "spending", marker="Where it went")
        call("settle")
        call("go", "back:", marker=HOME)
        call("route", "search", marker="Back", then="test cafe", thenMarker="TEST CAFE")
        call("settle")
        call("go", "back:", marker=HOME)
        call("route", "ask", marker="How much did I spend this month?")
        call("go", "click:How much did I spend this month?", marker="How much did I spend this month?|Spent|Category")
        call("settle")
        call("route", "home", marker=HOME)
        call("route", "edit/0", marker="Save")
        call("settle")
        call("route", "home", marker=HOME)
        for kind in ("bank", "unknown", "advert"):
            for n in range(5):
                call("sms", kind, n=700 + 10 * turn + n)


if __name__ == "__main__":
    set_up(sys.argv[1] if len(sys.argv) > 1 else None)
    set_clock()
    restore()
    forget()
    start()
    call("settle")
    journeys()
    rules = seen()
    PROFILE.parent.mkdir(exist_ok=True)
    PROFILE.write_text("\n".join(rules) + "\n", encoding="utf-8", newline="\n")
    print(len(rules), "rules")
