import os, re, subprocess, time, xml.etree.ElementTree as ET

PACKAGE=os.environ.get("BUDDY_TEST_PACKAGE","com.vijay.joyride")
STANDALONE=PACKAGE in ("com.vijay.joyride.cleaninstall", "com.vijay.joyride.beta")
COMPONENT=PACKAGE+"/com.vijay.joyride."
APP_LABEL="Buddy Beta" if PACKAGE.endswith(".beta") else ("Buddy Test" if STANDALONE else "Buddy")
CURSOR_TITLE="BuddyTestCursor" if STANDALONE else "BuddyCursor"

def adb(*args):
    try:
        return subprocess.check_output(["adb", *args], text=True, stderr=subprocess.STDOUT, timeout=40)
    except subprocess.CalledProcessError as e:
        print("ADB failure:",e.output,flush=True)
        raise

def wait_for(fn, timeout=25):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        try:
            value=fn()
            if value is not None and value is not False: return value
        except Exception: pass
        time.sleep(1)
    try:
        print("UI at timeout:",ET.tostring(snapshot(),encoding="unicode")[:16000],flush=True)
    except Exception as e: print("No UI dump:",e,flush=True)
    raise AssertionError("Condition did not become true")

def snapshot():
    adb("shell","uiautomator","dump","/sdcard/buddy-b15.xml")
    return ET.fromstring(adb("shell","cat","/sdcard/buddy-b15.xml"))

def find(predicate):
    return next((x for x in snapshot().iter("node") if predicate(x.attrib)),None)

def tap(node):
    x1,y1,x2,y2=map(int,re.findall(r'\d+',node.attrib["bounds"]))
    adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))

def command(text):
    e=wait_for(lambda:find(lambda a:a.get("class")=="android.widget.EditText" and a.get("password")!="true"))
    tap(e)
    adb("shell","input","keyevent","123")
    adb("shell","input","keyevent",*["67"]*100)
    adb("shell","input","text",text.replace(" ","%s"))
    adb("shell","input","keyevent","4")
    tap(wait_for(lambda:find(lambda a:a.get("text")=="Send")))

def cursor_frame():
    dump=adb("shell","dumpsys","window","windows")
    blocks=re.split(r'(?=\n\s*Window #\d+ Window\{)',dump)
    for b in blocks:
        head=b.strip().splitlines()[0] if b.strip() else ""
        if CURSOR_TITLE in head:
            m=re.search(r'(?:mFrame|frame)=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]',b)
            if m:return tuple(map(int,m.groups()))
            print("Cursor window:",head)
    return None

assert adb("shell","getprop","ro.build.version.sdk").strip()=="36"
adb("shell","wm","size","720x1280")
adb("shell","wm","density","160")
print(adb("install","-r","Buddy-B20-debug.apk"))
adb("shell","input","keyevent","82")
adb("logcat","-c")
def start_buddy():
    out=adb("shell","am","start","-W","-n",COMPONENT+"MainActivity")
    return out if "Status: ok" in out else None
launch=wait_for(start_buddy,75)
print(launch)
assert "Status: ok" in launch
# First-run intro and actual opt-in; no permissions accepted automatically.
wait_for(lambda:find(lambda a:a.get("text")=="Your Buddy is here"))
tap(wait_for(lambda:find(lambda a:a.get("text")=="Start")))
wait_for(lambda:find(lambda a:a.get("text")=="Microphone"))
tap(wait_for(lambda:find(lambda a:a.get("text")=="Use typing instead")))
wait_for(lambda:find(lambda a:a.get("text")=="Floating Buddy"))
tap(wait_for(lambda:find(lambda a:a.get("text")=="Continue without cursor")))
print("PASS: short gift onboarding and permission choices")
wait_for(lambda:find(lambda a:a.get("text")==APP_LABEL))
print("PASS: Android 16 launch")
assert find(lambda a:a.get("text")=="Settings") is not None
assert find(lambda a:a.get("text")=="API key (session only)") is None
tap(wait_for(lambda:find(lambda a:a.get("text")=="Settings")))
wait_for(lambda:find(lambda a:a.get("text")=="Close settings"))
tap(wait_for(lambda a=None:find(lambda a:a.get("text")=="Close settings")))
print("PASS: advanced settings collapsed by default")
command("Buddy")
reply=wait_for(lambda:find(lambda a:"என்ன உதவி வேண்டும்" in a.get("text","") or "what can I do for you" in a.get("text","").lower()))
print("PASS: local Tamil greeting:",reply.attrib.get("text"))
command("calculate 12 * 3")
wait_for(lambda:find(lambda a:a.get("text")=="Result: 36"))
assert find(lambda a:"Local task completed" in a.get("text","")) is not None
print("PASS: typed offline calculation and real dashboard result")
command("Learn reply: my nickname = Vijay")
tap(wait_for(lambda:find(lambda a:a.get("text","").casefold()=="save")))
wait_for(lambda:find(lambda a:"Learned: my nickname" in a.get("text","")))
command("my nickname")
wait_for(lambda:find(lambda a:a.get("text")=="Vijay"))
print("PASS: saved custom offline reply")
command("Buddy pay 500 to Example")
wait_for(lambda:find(lambda a:a.get("text")=="Buddy does not access payments or banking. No action was taken."))
assert find(lambda a:"prepare payment draft" in a.get("text","").lower()) is None
print("PASS: payment command denied")
command("Buddy call 9999999999")
wait_for(lambda:find(lambda a:"Review call" in a.get("text","")))
tap(wait_for(lambda:find(lambda a:a.get("text","").casefold()=="cancel")))
print("PASS: dialer review cancelled; no call")
command("Buddy open GPay")
wait_for(lambda:find(lambda a:"does not access payment or banking" in a.get("text","")))
print("PASS: GPay launch denied")
command("Buddy type: Hello")
wait_for(lambda:find(lambda a:"First open the destination app" in a.get("text","")))
print("PASS: local dictation refuses without a permitted snapshot")
command("Buddy open Settings")
wait_for(lambda:bool(re.search(r"mCurrentFocus=.*com\.android\.settings",adb("shell","dumpsys","window"))))
print("PASS: non-financial app launched")
adb("shell","am","start","-W","-n",COMPONENT+"MainActivity")
# Turn on only our service on this disposable emulator, never on a user's physical phone.
adb("shell","settings","put","secure","enabled_accessibility_services",COMPONENT+"JoyControls")
adb("shell","settings","put","secure","accessibility_enabled","1")
adb("shell","input","keyevent","3")
time.sleep(3)
before=wait_for(cursor_frame,40)
print("PASS: floating Buddy cursor window:",before)
after=None
for attempt in range(3):
    x=(before[0]+before[2])//2;y=(before[1]+before[3])//2
    adb("shell","input","swipe",str(x),str(y),str(max(50,x-240)),str(max(100,y-140)),"650")
    time.sleep(2)
    candidate=cursor_frame()
    if candidate and (abs(candidate[0]-before[0])>30 or abs(candidate[1]-before[1])>30):
        after=candidate;break
    print("Retry cursor drag, frame:",candidate,flush=True)
if after is None:
    dump=adb("shell","dumpsys","window","windows")
    print("Synthetic emulator focus:",*[l.strip() for l in dump.splitlines() if "mCurrentFocus" in l])
    for block in re.split(r'(?=\n\s*Window #\d+ Window\{)',dump):
        if block.splitlines() and CURSOR_TITLE in block.splitlines()[0]:
            print("Cursor flags:",*[l.strip() for l in block.splitlines() if any(k in l for k in ("mViewVisibility","mHasSurface","isVisible","mFrame","mSurfaceShown"))])
assert after is not None,"Cursor did not move after 3 real drag attempts"
assert abs(after[0]-before[0])>30 or abs(after[1]-before[1])>30
print("PASS: cursor visibly moved:",before,"->",after)
with open("Buddy-B20-emulator.png","wb") as f:
    subprocess.run(["adb","exec-out","screencap","-p"],stdout=f,check=True)
logs=adb("logcat","-d","-s","AndroidRuntime:E")
assert "FATAL EXCEPTION" not in logs,logs
print("PASS: no fatal runtime error")
# Aggregate memory only; no personal data or actual message contents in the report.
mem=adb("shell","dumpsys","meminfo",PACKAGE)
for line in mem.splitlines():
    if "TOTAL PSS:" in line or re.match(r"^\s*TOTAL\s+\d+",line):print("EMULATOR RAM:",line.strip())
print("EMULATOR RAM: measured after cursor test; not physical HONOR and not active microphone")



