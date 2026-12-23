package com.vijay.joyride;

final class BuddyLanguage {
    static final String[] LABELS={"Tamil (தமிழ்)","English","Telugu (తెలుగు)","Tanglish"};
    static int safe(int index){return index>=0&&index<LABELS.length?index:0;}
    static String recognize(int index){return switch(safe(index)){case 1->"en-IN";case 2->"te-IN";default->"ta-IN";};}
    static String voice(int index){return safe(index)==3?"en-IN":recognize(index);}
    static String ai(int index){return switch(safe(index)){case 1->"English";case 2->"Telugu script";case 3->"Romanized Tamil (Tanglish), using Latin letters";default->"Tamil script";};}
    static String greeting(int i){return switch(safe(i)){case 1->"Yes Vijay, what can I do for you?";case 2->"చెప్పు విజయ్, ఏ సహాయం కావాలి?";case 3->"Sollu Vijay, enna help venum?";default->"சொல்லு விஜய், என்ன உதவி வேண்டும்?";};}
    static String opening(int i,String app){return switch(safe(i)){case 1->"Opening "+app+".";case 2->app+" తెరుస్తున్నాను.";case 3->app+" open panren mapla.";default->app+" திறக்கிறேன்.";};}
    static String completed(int i,boolean ok){return switch(safe(i)){case 1->ok?"Done.":"I couldn't complete that.";case 2->ok?"పని పూర్తయింది.":"పని పూర్తి కాలేదు.";case 3->ok?"Mudichitten mapla.":"Mudikka mudiyala mapla.";default->ok?"முடித்துவிட்டேன் மாப்ள.":"முடிக்க முடியவில்லை மாப்ள.";};}
    static String working(int i){return switch(safe(i)){case 1->"Working on it.";case 2->"పని చేస్తున్నాను.";case 3->"Pannittu irukken mapla.";default->"பண்ணிக்கிட்டு இருக்கேன் மாப்ள.";};}
    static String dial(int i){return switch(safe(i)){case 1->"Dialer is ready. Please confirm the call.";case 2->"డయలర్ సిద్ధంగా ఉంది. కాల్ నిర్ధారించండి.";case 3->"Dialer ready mapla. Neenga call confirm pannunga.";default->"டயலர் ரெடி மாப்ள. நீ அழைப்பை உறுதிப்படுத்து.";};}
}
