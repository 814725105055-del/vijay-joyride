"""Research-only unit checks. No downloads, device or real voice samples."""
import hashlib
import json
import pathlib
import tempfile
import unittest
import wave
from unittest.mock import patch
import whisper_host_benchmark as b

class HostTests(unittest.TestCase):
    def test_mode_unit_separation(self):
        self.assertEqual(b.units("I will come!", "translate"), ["i","will","come"])
        self.assertEqual("".join(b.units("நான் வருகிறேன்!", "transcribe")), "நான்வருகிறேன்")
    def test_edit_distance(self):
        self.assertEqual(b.dist(["i","come"],["i","will","come"]),1)
        self.assertEqual(b.dist([],[]),0)
        self.assertEqual(b.dist(["x"],[]),1)
    def test_percentile(self):
        self.assertEqual(b.percentile95(list(range(1,21))),19)
    def test_model_hash_rejection(self):
        with tempfile.TemporaryDirectory() as t:
            f=pathlib.Path(t)/"fake.pt"; f.write_bytes(b"not a model")
            with self.assertRaises(ValueError): b.verified_model(f,"tiny.pt")
            with patch.dict(b.PINNED,{"tiny.pt":hashlib.sha256(f.read_bytes()).hexdigest()}):
                b.verified_model(f,"tiny.pt")
    def test_manifest_rejections(self):
        with tempfile.TemporaryDirectory() as t:
            root=pathlib.Path(t)
            p=root/"sample.wav"
            # Silent PCM validation fixture, not a speech sample.
            with wave.open(str(p),"wb") as w:
                w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
                w.writeframes(bytes(32000))
            row={"audio":p.name,"audio_sha256":b.digest(p),"english":"Thank you","tamil":"நன்றி"}
            m=root/"manifest.json"
            def write(rows): m.write_text(json.dumps(rows),encoding="utf-8")
            write([row])
            self.assertEqual(b.validated_rows(m,"translate")[0][1],["thank","you"])
            self.assertEqual("".join(b.validated_rows(m,"transcribe")[0][1]),"நன்றி")
            for bad in [[],[row,row],[{**row,"audio":"../sample.wav"}],
                        [{**row,"audio_sha256":"0"*64}],[{**row,"english":""}]]:
                write(bad)
                with self.assertRaises(ValueError): b.validated_rows(m,"translate")
    def test_research_json_is_valid(self):
        root=pathlib.Path(__file__).parent
        metrics=json.loads((root/"ta_en_voice_metrics.json").read_text())
        weights=json.loads((root/"ta_en_voice_weights.json").read_text())
        self.assertEqual(metrics["held_out_rows"],44)
        self.assertEqual(len(weights["int8"]),4)
        self.assertTrue(all(len(row)==8192 for row in weights["int8"]))
        self.assertGreater(metrics["high_confidence_other_as_mode"],0)
if __name__=="__main__": unittest.main(verbosity=2)
