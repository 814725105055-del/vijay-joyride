package com.vijay.joyride;
import java.util.*;
/** Finite deterministic speech mode fallback. Default recognizer only with consent. */
final class SpeechFallback {
    record Mode(String language,boolean offline) {}
    private final List<Mode> modes;
    int index;
    SpeechFallback(String selected,boolean offlineAvailable,boolean networkAllowed,boolean systemAvailable){
        LinkedHashSet<Mode> set=new LinkedHashSet<>();
        if(offlineAvailable)set.add(new Mode(selected,true));
        if(networkAllowed&&systemAvailable)set.add(new Mode(selected,false));
        for(String lang:new String[]{"en-IN","en-US"}){
            if(offlineAvailable)set.add(new Mode(lang,true));
            if(networkAllowed&&systemAvailable)set.add(new Mode(lang,false));
        }
        modes=List.copyOf(set);
    }
    Mode current(){return index<modes.size()?modes.get(index):null;}
    boolean next(){index++;return current()!=null;}
}
