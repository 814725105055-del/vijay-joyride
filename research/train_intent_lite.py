"""Synthetic, multilingual intent experiment. No real contacts/chat logs/audio.
Train a tiny hashed char n-gram classifier with held-out templates, not device automation.
Unknown predictions must not authorize actions. No external model/data download.
"""
import json, random, time, pathlib
import numpy as np
from sklearn.feature_extraction.text import HashingVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import accuracy_score, classification_report, confusion_matrix

TEMPLATES = {
"open_app": (["open {app}", "launch {app}", "{app} open pannu", "{app} திற"], ["start {app} please", "{app} ஓபன் பண்ணுங்க"]),
"send_message": (["message {name} saying {body}", "send whatsapp message to {name} saying {body}", "{name} ku {body} nu message podu", "{name}க்கு {body} மெசேஜ் போடு"], ["send {name} a text saying {body}", "{name} கிட்ட {body} என்று செய்தி அனுப்பு"]),
"check_notification": (["check notifications", "any notifications", "notification வந்திருக்கா", "notifications irukka"], ["new notifications irukka", "என்ன நோட்டிபிகேஷன்"]),
"read_chat": (["read message from {name}", "read messages in {group} on whatsapp", "{name} என்ன மெசேஜ் போட்டிருக்கான்", "{group} la message check"], ["check latest messages in {group}", "{name} அனுப்பிய செய்தி படி"]),
"search": (["search google for {topic}", "youtube search {topic}", "google la {topic} search pannu", "கூகுள் தேடு {topic}"], ["find {topic} on youtube", "யூடியூப் தேடு {topic}"]),
"share_link": (["share link {url} to {name} on whatsapp", "send link {url} to {name} via instagram", "link {url} {name} ku share pannu", "{url} லிங்க் பகிர் {name}"], ["forward link {url} to {name}", "{name}க்கு {url} link அனுப்பு"]),
"schedule": (["schedule message to {name} saying {body} at 18:30", "schedule whatsapp message to {name} saying {body} at 09:00 tomorrow", "schedule msg {name} 8 pm", "நாளை {name}க்கு மெசேஜ் திட்டமிடு"], ["schedule text for {name} tomorrow morning", "{name}க்கு நாளைக்கு message schedule"]),
"navigation": (["go home", "scroll down", "go back", "கீழே போ", "ஹோம் போ", "மேலே போ"], ["scroll up please", "பின்னாடி போ"]),
"type": (["type {body}", "write {body}", "type pannu {body}", "{body} டைப் பண்ணு"], ["dictate {body}", "{body} எழுது"]),
"login_handoff": (["sign in to {app}", "log in to {app}", "login to {app}", "{app} லாகின் பண்ணு"], ["open {app} sign in", "{app} கணக்கில் உள்நுழை"]),
"unknown": (["tell me about {topic}", "what does {topic} mean", "explain {topic}", "do something", "don't send anything", "do not open {app}"], ["is {topic} good", "never message {name}", "இது என்ன"]),
}
rng=random.Random(72)
def make(split,n):
    rows=[]
    # All names and subjects are generated or generic. Distinct sets by split.
    names=[f"Contact {i:03d}" for i in (range(0,60) if split==0 else range(70,100))]
    apps=["WhatsApp","YouTube","Instagram","Google","Gallery","Calendar"] if split==0 else ["Maps","Mail","Camera","Browser"]
    bodies=["hello","please call me","meeting at ten","வணக்கம்","சரி"] if split==0 else ["see you soon","class starts now","நன்றி"]
    topics=["engineering","camera","flowers","math","Tamil songs"] if split==0 else ["rain forecast","robotics","study notes"]
    for label,forms in TEMPLATES.items():
        for i in range(n):
            row=rng.choice(forms[split]).format(app=rng.choice(apps),name=rng.choice(names),body=rng.choice(bodies),group=f"Class Group {rng.randrange(10,20) if split else rng.randrange(1,10)}",topic=rng.choice(topics),url=f"https://example.org/project/{rng.randrange(100,200) if split else rng.randrange(1,100)}")
            if i%3==0:row="hey buddy "+row
            rows.append((row,label))
    rng.shuffle(rows)
    return rows
train=make(0,125);test=make(1,35)
v=HashingVectorizer(analyzer="char",ngram_range=(2,4),n_features=4096,alternate_sign=False,lowercase=True,norm="l2")
X=v.transform([x for x,y in train]);Y=[y for x,y in train]
start=time.perf_counter()
model=LogisticRegression(max_iter=300,C=6).fit(X,Y)
train_ms=(time.perf_counter()-start)*1000
T=v.transform([x for x,y in test]);truth=[y for x,y in test]
start=time.perf_counter();pred=model.predict(T);predict_ms=(time.perf_counter()-start)*1000/len(test)
prob=model.predict_proba(T);confidence=prob.max(axis=1)
# Quantized coefficients for future mobile experiment. Not embedded in the APK.
coef=model.coef_;scale=np.max(np.abs(coef),axis=1)/127
quant=np.rint(coef/scale[:,None]).astype(np.int8)
report={"train_examples":len(train),"held_out_examples":len(test),"labels":list(model.classes_),"synthetic_accuracy":float(accuracy_score(truth,pred)),"train_ms":round(train_ms,2),"host_prediction_ms_per_sample_precomputed_vectors":round(predict_ms,5),"high_confidence_threshold":0.85,"high_confidence_count":int((confidence>=.85).sum()),"quantized_coefficient_bytes":int(quant.nbytes),"classification_report":classification_report(truth,pred,output_dict=True,zero_division=0),"note":"Synthetic unseen templates; not real speech, phone speed, or actual task success. Quantized weights are an experimental artifact and were not evaluated or integrated."}
# First held-out set informs development, not final validation. Train with it and
# evaluate on a third independent template set with untouched slot values.
third={
"open_app":["could you open {app}", "go into {app}", "{app} app open pannunga"],
"send_message":["send a message to {name}: {body}", "whatsapp {name} saying {body}", "{name}க்கு {body} அனுப்பு"],
"check_notification":["check my notifications please", "notification வந்ததா", "any new notifications"],
"read_chat":["read latest chat from {name}", "check messages from {group}", "{group} மெசேஜ் படி"],
"search":["google search {topic}", "search {topic} on youtube", "கூகுள்ல {topic} தேடு"],
"share_link":["share this link {url} with {name}", "send {url} link to {name} via whatsapp"],
"schedule":["schedule a whatsapp message to {name} saying {body} at 20:00", "schedule tomorrow message for {name}"],
"navigation":["please go back","scroll downward","home screen please"],
"type":["please type {body}", "டைப் செய் {body}"],
"login_handoff":["login into {app}", "sign in {app} account", "{app} sign in பண்ணு"],
"unknown":["why is {topic} important","don't follow {name}","do not send to {name}"],
}
final=[]
for label, forms in third.items():
    for i in range(35):
        row=rng.choice(forms).format(name=f"Evaluation Contact {i+200}",app=rng.choice(["Files","Photos","Clock"]),body=rng.choice(["good evening","வாருங்கள்"]),group=f"Study Club {i+40}",topic=rng.choice(["physics","clouds","college timetable"]),url=f"https://example.net/new/{i+400}")
        final.append((row,label))
combined=train+test
model=LogisticRegression(max_iter=300,C=6).fit(v.transform([x for x,y in combined]),[y for x,y in combined])
Z=v.transform([x for x,y in final]);target=[y for x,y in final]
probs=model.predict_proba(Z);conf=probs.max(axis=1);pp=model.predict(Z)
coef=model.coef_;scale=np.max(np.abs(coef),axis=1)/127
quant=np.rint(coef/scale[:,None]).astype(np.int8)
q_logits=Z@(quant.astype(float)*scale[:,None]).T+model.intercept_
qpred=model.classes_[np.argmax(q_logits,axis=1)]
report["final_train_examples"]=len(combined)
report["final_independent_examples"]=len(final)
report["final_test_accuracy"]=float(accuracy_score(target,pp))
report["final_quantized_accuracy"]=float(accuracy_score(target,qpred))
report["final_high_confidence_count"]=int((conf>=.85).sum())
report["final_high_confidence_accuracy"]=float(accuracy_score(np.array(target)[conf>=.85],pp[conf>=.85])) if (conf>=.85).any() else None
report["note"]="Synthetic distinct templates and slot values; not real speech or mobile speed. Quantized coefficients evaluated in Python only. No APK integration; classifier not authorized to execute actions."
out=pathlib.Path(__file__).parent
(out/"intent_lite_metrics.json").write_text(json.dumps(report,indent=2))
(out/"intent_lite_weights.json").write_text(json.dumps({"labels":list(model.classes_),"features":4096,"ngram_range":[2,4],"scales":scale.tolist(),"intercepts":model.intercept_.tolist(),"coef_int8":quant.tolist()},separators=(",",":")))
print(json.dumps({k:v for k,v in report.items() if k!="classification_report"},indent=2))
