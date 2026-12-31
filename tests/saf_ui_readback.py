"""Independent host readback of actual DocumentsUI-created synthetic provider outputs."""
from pathlib import Path
import sys,json,hashlib,subprocess
from media_pixel_fixture_verify import verify_encoded,sha

root=Path(sys.argv[1])
fixture=Path("tests/fixtures/src/safdocs/assets/b25_source.mp4")
assert sha(fixture)==sha(root/"b25_source.mp4"),"original provider file modified"
listing=set((root/"directory.txt").read_text().splitlines())
assert listing=={"b25_source.mp4","b25_corrupt.mp4","b25_saved_crop.mp4","b25_sample.py"},listing
events=(root/"saf-events.txt").read_text().splitlines()
for event in (
 "DENIED b25_denied.mp4","READ b25_corrupt.mp4","READ b25_source.mp4",
 "CREATE b25_saved_crop.mp4 video/mp4","WRITE b25_saved_crop.mp4","READ b25_saved_crop.mp4",
 "CREATE b25_bad_output.mp4 video/mp4","WRITE b25_bad_output.mp4","CORRUPT READBACK b25_bad_output.mp4","DELETE b25_bad_output.mp4",
 "CREATE b25_sample.py text/x-python","WRITE b25_sample.py","READ b25_sample.py",
):
 assert event in events,event
assert not any(event.startswith(("CREATE b25_cancelled.mp4","WRITE b25_source.mp4","WRITE b25_corrupt.mp4","WRITE b25_denied.mp4")) for event in events)
raw=root/"saf-decode.yuv"
try: video=verify_encoded(root/"b25_saved_crop.mp4",raw,True)
finally: raw.unlink(missing_ok=True)
expected="""# Built-in Buddy example (Ohm's law) - ஓம் விதி
def voltage(current_amp, resistance_ohm):
    if resistance_ohm < 0:
        raise ValueError('Resistance cannot be negative')
    return current_amp * resistance_ohm

if __name__ == '__main__':
    print('2 A x 12 ohm =', voltage(2, 12), 'V')
    print('0 A x 12 ohm =', voltage(0, 12), 'V')
""".encode("utf-8")
code=root/"b25_sample.py"
assert code.read_bytes()==expected,"saved built-in code bytes differ"
# Execute only the exact independently checked, fixed harmless example on CI host.
result=subprocess.check_output([sys.executable,str(code)],text=True)
assert result.splitlines()==["2 A x 12 ohm = 24 V","0 A x 12 ohm = 0 V"],result
print("SAF UI INDEPENDENT READBACK PASSED: "+json.dumps({"input_sha256":sha(fixture),"video":video,"video_sha256":sha(root/"b25_saved_crop.mp4"),"code_sha256":sha(code),"code_bytes":len(expected),"code_known_results":[24,0],"provider_partial_cleanup":True,"cancel_no_output":True},sort_keys=True))
