"""Disposable emulator only: actual old 20.1 and actual standalone candidate."""
import hashlib
import json
import re
import shlex
import subprocess
import sys
from pathlib import Path

OLD = "com.vijay.joyride"
NEW = "com.vijay.joyride.standalone"
OLD_SHA = "46963f2d4d6945d5f2dfd9866b854bfd5a059ae2cabc8f205f9bf9238b3271c6"
STATE = Path("coexistence-before.json")
PERMISSIONS = ("RECORD_AUDIO", "POST_NOTIFICATIONS", "READ_CONTACTS")

def adb(*args):
    return subprocess.check_output(["adb", *args], stderr=subprocess.STDOUT, timeout=45)

def shell(command):
    return adb("shell", command).decode().strip()

def run_as(package, command):
    return shell("run-as "+package+" sh -c "+shlex.quote(command))

def installed_sha(package):
    paths = shell("pm path "+package).splitlines()
    assert len(paths)==1 and paths[0].startswith("package:"), (package, paths)
    actual = shell("sha256sum "+shlex.quote(paths[0][8:])).split()[0]
    assert re.fullmatch(r"[0-9a-f]{64}",actual), (package,actual)
    return actual

def sha_file(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()

def package_state(package):
    dump=shell("dumpsys package "+package)
    version=re.search(r"\bversionCode=(\d+)",dump)
    uid=re.search(r"\b(?:appId|userId)=(\d+)",dump)
    assert version and uid, "Package state missing"
    grants={}
    for permission in PERMISSIONS:
        m=re.search(r"android\.permission\."+permission+r": granted=(true|false)",dump)
        grants[permission]=m.group(1) if m else "not_granted"
    return {"version":int(version.group(1)), "uid":int(uid.group(1)), "grants":grants}

def old_data():
    return {p:run_as(OLD,"sha256sum "+p).split()[0] for p in
            ("files/coexistence-marker.txt","shared_prefs/buddy_setup.xml")}

def old_inactive():
    services=shell("dumpsys activity services "+OLD)
    enabled=shell("settings get secure enabled_accessibility_services")
    assert OLD+"/" not in enabled, "Old accessibility service enabled"
    assert not re.search(r"ServiceRecord\{[^\n]*\b"+re.escape(OLD)+r"/",services), "Old service started"
    # pidof often returns nonzero when the old app has never been invoked.
    pid=shell("pidof "+OLD+" || true")
    assert not pid, "Old Buddy process started"

def prepare():
    assert sha_file("old-candidate/Buddy.apk")==OLD_SHA,"Old APK provenance mismatch"
    print(adb("install","old-candidate/Buddy.apk").decode().strip())
    assert installed_sha(OLD)==OLD_SHA,"Wrong old installed APK"
    assert package_state(OLD)["version"]==21
    prefs='<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="complete" value="true" /><boolean name="offline" value="true" /><int name="language" value="1" /></map>'
    run_as(OLD,"mkdir -p files shared_prefs; printf %s "+shlex.quote("synthetic coexistence sentinel")+" > files/coexistence-marker.txt; printf %s "+shlex.quote(prefs)+" > shared_prefs/buddy_setup.xml")
    old_inactive()
    STATE.write_text(json.dumps({"state":package_state(OLD),"data":old_data(),"apk":installed_sha(OLD)}))
    print("COEXISTENCE PREPARED: exact 20.1 artifact installed; disposable synthetic old data seeded; old listener inactive")

def verify():
    before=json.loads(STATE.read_text())
    old=package_state(OLD)
    new=package_state(NEW)
    assert old==before["state"] and old["version"]==21, "Old settings/permissions/version changed"
    assert old_data()==before["data"],"Old synthetic data/settings changed"
    assert installed_sha(OLD)==before["apk"]==OLD_SHA
    assert new["version"]==23 and new["uid"]!=old["uid"],"Standalone not independent"
    assert installed_sha(NEW)==sha_file("Buddy-B20-debug.apk"),"Installed stand-alone differs from tested APK"
    assert new["grants"]["READ_CONTACTS"]!="true","No contacts grant permitted in this test"
    assert new["grants"]["RECORD_AUDIO"]=="true" and new["grants"]["POST_NOTIFICATIONS"]=="true"
    old_inactive()
    print("COEXISTENCE PASSED: both exact APKs installed, distinct UIDs, old data/settings and grants unchanged, no old process or service, new contact grant absent")

if sys.argv[1:]==["prepare"]:
    prepare()
elif sys.argv[1:]==["verify"]:
    verify()
else:
    raise SystemExit("use prepare or verify only")
