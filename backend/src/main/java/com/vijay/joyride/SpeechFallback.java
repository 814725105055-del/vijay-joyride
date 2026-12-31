package com.vijay.joyride;
import java.util.*;
/** Finite deterministic speech mode fallback. Default recognizer only with consent. */
final class SpeechFallback {
    record Mode(String language,boolean offline) {}
    private final List<Mode> modes;
    int index;
    SpeechFallback(String selected,boolean offlineAvailable,boolean networkAllowed,boolean systemAvailable){
        LinkedHashSet<Mode> set=new LinkedHashSet<>();
        if(offlineAvailable)for(String language:new String[]{selected,"en-IN","en-US"})set.add(new Mode(language,true));
        if(networkAllowed&&systemAvailable)for(String language:new String[]{selected,"en-IN","en-US"})set.add(new Mode(language,false));
        ArrayList<Mode> copied=new ArrayList<>(set.size());
        for(Mode mode:set)copied.add(Objects.requireNonNull(mode));
        modes=Collections.unmodifiableList(copied);
    }
    Mode current(){return index<modes.size()?modes.get(index):null;}
    boolean next(){index++;return current()!=null;}
}
