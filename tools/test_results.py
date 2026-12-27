"""Says on the run's page how many tests ran, and which failed. Usage: test_results.py NAME FOLDER..."""
import sys
from pathlib import Path
from xml.etree import ElementTree

name, *folders = sys.argv[1:]
cases = [case for folder in folders for file in Path(folder).rglob("*.xml") for case in ElementTree.parse(file).iter("testcase")]
failed = [case for case in cases if case.find("failure") is not None or case.find("error") is not None]
skipped = [case for case in cases if case.find("skipped") is not None]
print(f"::notice title={name}::{len(cases)} run, {len(failed)} failed, {len(skipped)} skipped")
for case in failed[:9]:
    problem = case.find("failure") if case.find("failure") is not None else case.find("error")
    text = (problem.get("message") or problem.text or "").strip()[:500].replace("%", "%25").replace("\n", "%0A")
    print(f"::error title={case.get('classname', '').split('.')[-1]}.{case.get('name')}::{text}")
