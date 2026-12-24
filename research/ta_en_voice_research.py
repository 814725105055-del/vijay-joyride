"""Buddy Tamil voice research: train a review-only text mode classifier.
No microphone, personal data, model download, device control or network access.
Dependencies: scikit-learn, numpy; input examples authored for this experiment.
"""
import json
import pathlib
import time
import unicodedata
import numpy as np
from sklearn.feature_extraction.text import HashingVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import classification_report
from sklearn.pipeline import FeatureUnion

# Separate actual semantic translation from Tamil script and Romanized Tamil.
# Templates are unique across splits; slot contents also disjoint.
TRAIN = {
    "english_translation": [
        "ஆங்கிலத்தில் மொழிபெயர்த்து {s}", "english translation {s}",
        "translate to english {s}", "English la translate pannu {s}",
        "இங்கிலீஷ்ல அர்த்தம் சொல்லு {s}", "தமிழை ஆங்கிலமாக மாற்று {s}",
        "translate tamil speech into english {s}", "English meaning venum {s}",
        "type the english meaning of {s}", "ஆங்கிலத்தில் அர்த்தத்தை எழுது {s}",
        "english sentence ah maathu {s}", "English மொழியில் எழுது {s}"],
    "tamil_script": [
        "தமிழில் டைப் பண்ணு {s}", "type in tamil script {s}",
        "tamil letters {s}", "தமிழ் எழுத்தில் எழுது {s}",
        "Tamil la type pannu {s}", "write in தமிழ் {s}",
        "தமிழ் உரையாக மாற்று {s}", "keep original tamil {s}",
        "Tamil words in Tamil script {s}", "தமிழிலேயே தட்டச்சு செய் {s}"],
    "romanized_tamil": [
        "tanglish type {s}", "transliterate tamil {s}",
        "தமிழை ஆங்கில எழுத்துகளில் எழுது {s}", "romanize tamil {s}",
        "Tamil sound english letters {s}", "tanglish la podu {s}",
        "தமிழ் உச்சரிப்பு english letters {s}", "latin script tamil {s}",
        "write pronunciation not meaning {s}", "ஆங்கில எழுத்து தமிழ் உச்சரிப்பு {s}"],
    "other": [
        "open {s}", "search {s}", "send message {s}", "call {s}",
        "don't send {s}", "do not translate {s}", "தமிழில் பேசாதே {s}",
        "do not type {s}", "cancel {s}", "stop buddy {s}",
        "what is {s}", "கூகுள் தேடு {s}", "translate to french {s}",
        "don't translate to english {s}", "open bank {s}"]
}
SLOTS = ["வணக்கம்", "நாளை வருகிறேன்", "இப்போது வகுப்பு", "good morning",
         "நான் படிக்கிறேன்", "please wait", "நன்றி", "மழை வருகிறது"]
TEST = {
    "english_translation": [
        "ஆங்கிலத்திற்கு மொழிபெயர் இன்று கூட்டம்", "translate it into English: மாலை சந்திப்போம்",
        "english meaning of நான் வீட்டில் இருக்கிறேன்", "Tamil to English translation: சாப்பிட்டாயா",
        "English la artham enna என் புத்தகம்", "make this an English sentence: நாளை விடுமுறை",
        "ஆங்கில மொழிபெயர்ப்பு வேண்டும் நான் வரவில்லை", "convert this tamil into english இன்று வா",
        "இங்கிலீஷ்ல டைப் பண்ணு அர்த்தத்தை: கடை மூடியுள்ளது", "English translation please: அவன் வந்தான்"],
    "tamil_script": [
        "தமிழ் லிபியில் பதிவு செய் இன்று கூட்டம்", "write it using Tamil letters: மாலை சந்திப்போம்",
        "tamil script output நான் வீட்டில் இருக்கிறேன்", "Tamil font la podu சாப்பிட்டாயா",
        "தமிழிலேயே எழுதி கொடு என் புத்தகம்", "keep the Tamil words நாளை விடுமுறை",
        "தமிழ் எழுத்து வேண்டும் நான் வரவில்லை", "dictate in native Tamil script இன்று வா",
        "தமிழில் மட்டும் டைப் செய் கடை மூடியுள்ளது", "original Tamil writing please அவன் வந்தான்"],
    "romanized_tamil": [
        "Tanglish output இன்று கூட்டம்", "write with roman Tamil spelling மாலை சந்திப்போம்",
        "Tamil pronunciation in Latin letters நான் வீட்டில் இருக்கிறேன்", "Tanglish spelling சாப்பிட்டாயா",
        "meaning change செய்யாமல் English எழுத்தில் என் புத்தகம்", "transliteration only நாளை விடுமுறை",
        "தமிழ் சத்தத்தை ஆங்கில எழுத்தால் நான் வரவில்லை", "type Tamil sounds using English characters இன்று வா",
        "ரோமன் எழுத்துகளில் தமிழ் கடை மூடியுள்ளது", "roman Tamil text please அவன் வந்தான்"],
    "other": [
        "don't translate this into English", "do not transliterate Tamil", "எதையும் டைப் செய்யாதே",
        "English songs search", "open Tamil keyboard settings", "call the college",
        "send no message", "translate from French to German", "நிறுத்து",
        "open secure banking app", "English typing is disabled", "cancel english translation",
        "do not write in Tamil script", "Tamil class is today"]
}

def normalize(text):
    return unicodedata.normalize("NFC", text).strip().casefold()

def features():
    return FeatureUnion([
        ("chars", HashingVectorizer(analyzer="char", ngram_range=(2, 4),
                                    n_features=4096, alternate_sign=False)),
        ("words", HashingVectorizer(analyzer="word", ngram_range=(1, 2),
                                    token_pattern=r"(?u)\\S+", n_features=4096,
                                    alternate_sign=False)),
    ])

def main():
    train = [(normalize(t.format(s=s)), label) for label, ts in TRAIN.items()
             for t in ts for s in SLOTS]
    test = [(normalize(t), label) for label, ts in TEST.items() for t in ts]
    assert not set(x for x, _ in train) & set(x for x, _ in test)
    v = features()
    t0 = time.perf_counter()
    m = LogisticRegression(C=4, max_iter=300, random_state=72)
    m.fit(v.transform([x for x, _ in train]), [y for _, y in train])
    elapsed = time.perf_counter() - t0
    x = v.transform([x for x, _ in test])
    pp = m.predict_proba(x)
    pred = m.classes_[pp.argmax(axis=1)]
    truth = np.array([y for _, y in test])
    # Conservative review-only suggestions. Never authorize device actions.
    accept = pp.max(axis=1) >= .85
    neg = truth == "other"
    out = {
        "training_rows": len(train), "unique_training_rows": len(set(train)),
        "held_out_rows": len(test), "training_seconds_host": round(elapsed, 4),
        "accuracy": float((pred == truth).mean()),
        "threshold": .85, "suggestions": int(accept.sum()),
        "suggestion_accuracy": float((pred[accept] == truth[accept]).mean()) if accept.any() else None,
        "high_confidence_other_as_mode": int((accept & neg & (pred != "other")).sum()),
        "classification_report": classification_report(truth, pred, output_dict=True, zero_division=0),
        "errors": [{"text": t, "expected": y, "prediction": str(p), "confidence": round(float(c), 3)}
                   for (t, y), p, c in zip(test, pred, pp.max(axis=1)) if y != p],
        "note": "Synthetic text only. No voice or semantic translation model trained. Not phone speed or real-world accuracy. Never used for device actions."
    }
    path = pathlib.Path(__file__).parent
    (path / "ta_en_voice_metrics.json").write_text(json.dumps(out, ensure_ascii=False, indent=2)+"\\n", encoding="utf-8")
    # Portable research weights; not loaded in the app. Quantization tested offline.
    co = m.coef_
    scales = np.maximum(np.max(np.abs(co),axis=1), 1e-12)/127
    q = np.rint(co/scales[:,None]).astype(np.int8)
    qpred = m.classes_[(x @ (q.astype(float)*scales[:,None]).T + m.intercept_).argmax(axis=1)]
    out["quantized_accuracy"] = float((qpred == truth).mean())
    out["quantized_coefficient_bytes"] = int(q.nbytes)
    (path / "ta_en_voice_metrics.json").write_text(json.dumps(out, ensure_ascii=False, indent=2)+"\\n", encoding="utf-8")
    (path / "ta_en_voice_weights.json").write_text(json.dumps({"classes":m.classes_.tolist(),"features_per_block":4096,"scales":scales.tolist(),"intercepts":m.intercept_.tolist(),"int8":q.tolist()}, separators=(",",":"))+"\\n")
    print(json.dumps({k:v for k,v in out.items() if k not in ("errors","classification_report")},indent=2))
if __name__ == "__main__":
    main()
