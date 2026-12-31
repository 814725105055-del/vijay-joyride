"""Disposable emulator only. Same package + signer, increasing version and preserved data."""
import sys, pathlib, hashlib
import coexistence as c
pkg=c.NEW
def install(path, replace=False):
    args=['install']+(['-r'] if replace else [])+[path]
    assert 'Success' in c.adb(*args).decode()
    assert c.installed_sha(pkg)==hashlib.sha256(pathlib.Path(path).read_bytes()).hexdigest()
a,b=sys.argv[1:3]
assert not c.shell("pm list packages "+pkg)
install(a)
before=c.package_state(pkg)
assert before['version']==34
# Known harmless preferences from user-selectable setup, plus marker.
c.run_as(pkg,'mkdir -p files shared_prefs; printf upgrade-marker > files/beta-upgrade-marker; printf %s \'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="complete" value="true" /><boolean name="sound" value="false" /></map>\' > shared_prefs/buddy_setup.xml')
marker=c.run_as(pkg,'sha256sum files/beta-upgrade-marker')
prefs=c.run_as(pkg,'sha256sum shared_prefs/buddy_setup.xml')
install(b,True)
after=c.package_state(pkg)
assert after['version']==35 and before['uid']==after['uid']
assert c.run_as(pkg,'sha256sum files/beta-upgrade-marker')==marker
assert c.run_as(pkg,'sha256sum shared_prefs/buddy_setup.xml')==prefs
assert "Status: ok" in c.adb('shell','am','start','-W','-n',pkg+'/com.vijay.joyride.MainActivity').decode()
assert 'name="sound" value="false"' in c.run_as(pkg,'cat shared_prefs/buddy_setup.xml')
print('BETA UPGRADE PASS: 34 -> 35; same UID; data and preference retained; launched without uninstall')
