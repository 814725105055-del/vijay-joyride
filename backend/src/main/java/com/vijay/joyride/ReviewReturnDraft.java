package com.vijay.joyride;

/** Inert, nonpersistent command description. It never represents permission to act. */
final class ReviewReturnDraft {
    static final long RETURN_MS=8000L, REVIEW_MS=45000L;
    enum Decision { WAIT, SHOW, CANCEL }
    final String source,pkg,kind,target,value;
    final long deadline;
    boolean targetEvent;
    ReviewReturnDraft(String source,String pkg,String kind,String target,String value,long now){
        this.source=source;this.pkg=pkg;this.kind=kind;this.target=target;this.value=value;deadline=now+RETURN_MS;
    }
    Decision onState(String event,String active,boolean unsafe,long now){
        if(unsafe||now>=deadline||event==null||active==null)return Decision.CANCEL;
        if(!event.equals(source)&&!event.equals(pkg))return Decision.CANCEL;
        if(!active.isEmpty()&&!active.equals(source)&&!active.equals(pkg))return Decision.CANCEL;
        if(event.equals(pkg))targetEvent=true;
        if(targetEvent&&event.equals(source))return Decision.CANCEL;
        return targetEvent&&pkg.equals(active)?Decision.SHOW:Decision.WAIT;
    }
    boolean canShow(String active,boolean unsafe,long now){
        return !unsafe&&now<deadline&&targetEvent&&pkg.equals(active);
    }
}
