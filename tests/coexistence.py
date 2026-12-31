"""Disposable emulator only: actual old B21.1 and actual standalone candidate."""
import hashlib
import json
import os
import re
import shlex
import subprocess
import sys
from pathlib import Path

OLD = "com.vijay.joyride.cleaninstall"
NEW = "com.vijay.joyride.beta"
OLD_SHA = "6a5060a3716ddca97162f8d709f7b74ecd0fa159fb6f19f879b785458a43663c"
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

def parse_package_state(package,listing,dump):
    # Do not use the first versionCode or appId from a dumpsys query. The old
    # name is a prefix of the test name, so parse the exact package section
    # and exact package listing. Omitted runtime grant and explicit false
    # both mean no permission grant; flags can be initialized lazily by OS.
    listing=listing.splitlines()
    uid_pattern=r"^package:"+re.escape(package)+r"\s+uid:(\d+)$"
    matches=[re.fullmatch(uid_pattern,line.strip()) for line in listing]
    uids=[int(m.group(1)) for m in matches if m]
    assert len(uids)==1, ("Exact UID not found",package,uids)
    headings=list(re.finditer(r"(?m)^\s*Package \[([^\]]+)\] \([^\n]+\):[ \t]*$",dump))
    exact=[i for i,h in enumerate(headings) if h.group(1)==package]
    assert len(exact)==1, ("Exact package state not found",package,[h.group(1) for h in headings])
    i=exact[0]
    section=dump[headings[i].end():headings[i+1].start() if i+1<len(headings) else len(dump)]
    version=re.search(r"\bversionCode=(\d+)",section)
    assert version, ("Exact version missing",package)
    grants={}
    for permission in PERMISSIONS:
        m=re.search(r"(?m)^\s*android\.permission\."+permission+r": granted=(true|false)",section)
        grants[permission]=bool(m and m.group(1)=="true")
    return {"version":int(version.group(1)), "uid":uids[0], "grants":grants}

def package_state(package):
    return parse_package_state(package,shell("pm list packages -U --user 0"),shell("dumpsys package "+package))

def oracle_selftest():
    listing="package:com.vijay.joyride.beta uid:10002\npackage:com.vijay.joyride.cleaninstall uid:10001"
    after="""Packages:
  Package [com.vijay.joyride.beta] (ab12):
    appId=10002
    versionCode=23
    runtime permissions:
      android.permission.RECORD_AUDIO: granted=true, flags=[USER_SET]
      android.permission.POST_NOTIFICATIONS: granted=true
  Package [com.vijay.joyride.cleaninstall] (cd34):
    appId=10001
    versionCode=25
    runtime permissions:
      android.permission.RECORD_AUDIO: granted=false
"""
    before="""Packages:
  Package [com.vijay.joyride.cleaninstall] (cd34):
    appId=10001
    versionCode=25
"""
    a=parse_package_state(OLD,listing,after)
    b=parse_package_state(OLD,listing,before)
    n=parse_package_state(NEW,listing,after)
    assert a==b=={"version":25,"uid":10001,"grants":{p:False for p in PERMISSIONS}}
    assert n["version"]==23 and n["uid"]==10002 and n["grants"]["RECORD_AUDIO"] and not n["grants"]["READ_CONTACTS"]
    actual_grant=after.replace("android.permission.RECORD_AUDIO: granted=false","android.permission.RECORD_AUDIO: granted=true")
    assert parse_package_state(OLD,listing,actual_grant)!=a
    print("PASS: exact package oracle distinguishes prefix, missing/false denial, and real changed grant")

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
    assert package_state(OLD)["version"]==25
    prefs='<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="complete" value="true" /><boolean name="offline" value="true" /><int name="language" value="1" /></map>'
    run_as(OLD,"mkdir -p files shared_prefs; printf %s "+shlex.quote("synthetic coexistence sentinel")+" > files/coexistence-marker.txt; printf %s "+shlex.quote(prefs)+" > shared_prefs/buddy_setup.xml")
    old_inactive()
    STATE.write_text(json.dumps({"state":package_state(OLD),"data":old_data(),"apk":installed_sha(OLD)}))
    print("COEXISTENCE PREPARED: exact B21.1 artifact installed; disposable synthetic old data seeded; old listener inactive")

def verify():
    before=json.loads(STATE.read_text())
    old=package_state(OLD)
    new=package_state(NEW)
    print("OLD EXACT PACKAGE STATE before:",json.dumps(before["state"],sort_keys=True))
    print("OLD EXACT PACKAGE STATE after: ",json.dumps(old,sort_keys=True))
    print("NEW EXACT PACKAGE STATE:       ",json.dumps(new,sort_keys=True))
    assert old==before["state"] and old["version"]==25, "Old exact-package settings/permissions/version changed"
    assert old_data()==before["data"],"Old synthetic data/settings changed"
    assert installed_sha(OLD)==before["apk"]==OLD_SHA
    assert new["version"]==int(os.environ.get("BUDDY_EXPECTED_VERSION","31")) and new["uid"]!=old["uid"],"Standalone not independent"
    assert installed_sha(NEW)==sha_file("Buddy-B20-debug.apk"),"Installed stand-alone differs from tested APK"
    assert not new["grants"]["READ_CONTACTS"],"No contacts grant permitted in this test"
    assert new["grants"]["RECORD_AUDIO"] and new["grants"]["POST_NOTIFICATIONS"]
    old_inactive()
    print("COEXISTENCE PASSED: both exact APKs installed, distinct UIDs, old data/settings and grants unchanged, no old process or service, new contact grant absent")

if __name__ == "__main__":
    if sys.argv[1:]==["prepare"]:
        prepare()
    elif sys.argv[1:]==["verify"]:
        verify()
    elif sys.argv[1:]==["selftest"]:
        oracle_selftest()
    else:
        raise SystemExit("use prepare, verify, or selftest")
