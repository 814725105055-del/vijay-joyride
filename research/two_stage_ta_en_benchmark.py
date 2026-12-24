"""Research only: Tamil ASR followed by Tamil-to-English MT; never types/sends.
Pinned local files; no downloads or recording. Metrics only, no transcripts.
"""
import argparse
import json
import hashlib
from pathlib import Path
import resource
import statistics
import time
import wave
from whisper_host_benchmark import digest, dist, units, validated_rows

# Licensed public asset revisions recorded in TWO_STAGE_RESEARCH.md.
ASR = {
 "encoder.int8.onnx":"c5564b49e9c89d66da59f9a4d4e957be6658c141e766ba72113034123f660b05",
 "decoder.int8.onnx":"672e9a3e19b1f150b4e8ba854ed11454b7e6543423ff15e482c0a150c4c2f5e3",
}
MT = {
 "model.npz.best-chrf.npz":"ab1a48e45a6fb611bc98ae0e6e54447988aa483350a4f4ec64045fe917935bf6",
 "model.ta-en.spm":"b14f6ac6baf1f52f247336a6353720199bcd68707d6aff9b262ea64e91b4b35b",
}
def verify(root, names):
 for n,h in names.items():
  p=root/n
  if p.is_symlink() or not p.is_file() or digest(p)!=h: raise ValueError("asset mismatch: "+n)
def verify_git_blob(path, expected):
 if path.is_symlink() or not path.is_file(): raise ValueError("token file missing or symlinked")
 data=path.read_bytes()
 actual=hashlib.sha1(b"blob "+str(len(data)).encode()+b"\0"+data).hexdigest()
 if actual!=expected: raise ValueError("token git blob mismatch")
def score(ref,hyp,mode):
 a,b=units(ref,mode),units(hyp,mode)
 return dist(a,b),len(a),int(a==b)
def main():
 p=argparse.ArgumentParser(description=__doc__)
 p.add_argument("--asr",type=Path,required=True)
 p.add_argument("--mt",type=Path,required=True)
 p.add_argument("--manifest",type=Path,required=True)
 p.add_argument("--output",type=Path,required=True)
 p.add_argument("--threads",type=int,default=4)
 a=p.parse_args()
 if not 1<=a.threads<=8:p.error("threads must be 1–8")
 verify(a.asr,ASR);verify(a.mt,MT)
 verify_git_blob(a.asr/"tokens.txt","a4edf0b719c10d28cd83f8c294449f99ff5d5dc0")
 rows=validated_rows(a.manifest,"translate")
 validated_rows(a.manifest,"transcribe")
 refs=json.loads(a.manifest.read_text(encoding="utf-8"))
 import numpy as np
 import sherpa_onnx
 from pymarian import Translator
 start=time.perf_counter()
 asr=sherpa_onnx.OfflineRecognizer.from_whisper(
    encoder=str(a.asr/"encoder.int8.onnx"),decoder=str(a.asr/"decoder.int8.onnx"),
    tokens=str(a.asr/"tokens.txt"),language="ta",task="transcribe",num_threads=a.threads,provider="cpu")
 asr_load=time.perf_counter()-start
 start=time.perf_counter()
 vocab=str(a.mt/"model.ta-en.spm")
 mt=Translator(models=str(a.mt/"model.npz.best-chrf.npz"),vocabs=[vocab,vocab],
               cpu_threads=a.threads,beam_size=4,mini_batch=1,quiet=True)
 mt_load=time.perf_counter()-start
 def translate(s):
  if not s.strip():return ""
  # pymarian may return a string or an iterable of single results.
  result=mt.translate(s)
  if isinstance(result,str):return result.strip()
  result=list(result)
  if len(result)!=1 or not isinstance(result[0],str): raise ValueError("unexpected translator response")
  return result[0].strip()
 totals={k:{"edits":0,"reference_units":0,"exact":0} for k in ("asr","cascade","oracle_mt")}
 elapsed=[]; asr_elapsed=[]; mt_elapsed=[]; empty=0
 for (audio,_,duration),ref in zip(rows,refs):
  t=time.perf_counter()
  with wave.open(str(audio),"rb") as w:
   samples=np.frombuffer(w.readframes(w.getnframes()),dtype="<i2").astype(np.float32)/32768.
  stream=asr.create_stream();stream.accept_waveform(16000,samples);asr.decode_stream(stream)
  ta=stream.result.text.strip()
  asr_elapsed.append(time.perf_counter()-t)
  t=time.perf_counter();en=translate(ta);mt_elapsed.append(time.perf_counter()-t)
  elapsed.append(asr_elapsed[-1]+mt_elapsed[-1])
  oracle=translate(ref["tamil"])
  empty+=not en
  for k,source,hyp,mode in (("asr",ref["tamil"],ta,"transcribe"),("cascade",ref["english"],en,"translate"),("oracle_mt",ref["english"],oracle,"translate")):
   e,n,x=score(source,hyp,mode)
   totals[k]["edits"]+=e;totals[k]["reference_units"]+=n;totals[k]["exact"]+=x
 for v in totals.values():v["edit_rate"]=round(v["edits"]/v["reference_units"],4)
 report={"samples":len(rows),"audio_seconds":sum(r[2] for r in rows),"manifest_sha256":digest(a.manifest),"threads":a.threads,
 "asr_load_seconds":asr_load,"mt_load_seconds":mt_load,"asr_total_seconds":sum(asr_elapsed),"mt_total_seconds":sum(mt_elapsed),
 "cascade_median_seconds":statistics.median(elapsed),"cascade_max_seconds":max(elapsed),
 "peak_rss_kib":resource.getrusage(resource.RUSAGE_SELF).ru_maxrss,"empty_cascade_outputs":empty,"metrics":totals,
 "note":"CPU host, public read speech; oracle is clean Tamil reference text, not end-to-end. Word/codepoint edits, not semantic accuracy. No Android integration."}
 a.output.write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")
 print(json.dumps(report,indent=2))
if __name__=="__main__":main()
