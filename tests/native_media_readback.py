"""Independent host decode of the actual Android MediaCodec output pulled from the disposable emulator."""
from pathlib import Path
import sys,json
from media_pixel_fixture_verify import verify_encoded,sha
root=Path(sys.argv[1])
fixture=Path('app/src/androidTest/assets/b24_synthetic.mp4')
assert sha(fixture)==sha(root/'b24_synthetic.mp4'),'Source differs'
report={}
for mode in ('crop','fit'):
 p=root/f'b24_{mode}.mp4'
 raw=root/f'{mode}.yuv'
 try:
  report[mode]=verify_encoded(p,raw,mode=='crop')
  report[mode]['sha256']=sha(p)
 finally:
  raw.unlink(missing_ok=True)
print('NATIVE MEDIA INDEPENDENT READBACK PASSED: '+json.dumps(report,sort_keys=True))
