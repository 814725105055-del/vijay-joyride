package com.vijay.joyride;
public final class ReviewReturnDraftTest{
    static int checks;
    static final String SOURCE="com.vijay.joyride.beta",TARGET="org.buddy.fixture.playback";
    static ReviewReturnDraft draft(){return new ReviewReturnDraft(SOURCE,TARGET,"click","Prepare clip","",100);}
    static void check(boolean value,String label){if(!value)throw new AssertionError(label);checks++;}
    public static void main(String[] args){
        var d=draft();
        check(d.onState(SOURCE,SOURCE,false,101)==ReviewReturnDraft.Decision.WAIT,"source not approval");
        check(d.onState(TARGET,"",false,102)==ReviewReturnDraft.Decision.WAIT,"expected empty root inert");
        check(!d.canShow("",false,103),"no review while root absent");
        check(d.canShow(TARGET,false,104),"exact target after exact target event");
        check(!draft().canShow(TARGET,false,104),"root alone insufficient without target event");
        check(draft().onState(TARGET,TARGET,true,105)==ReviewReturnDraft.Decision.CANCEL,"protected/lock");
        check(draft().onState(null,TARGET,false,105)==ReviewReturnDraft.Decision.CANCEL,"null event");
        check(draft().onState("other",TARGET,false,105)==ReviewReturnDraft.Decision.CANCEL,"unrelated event");
        check(draft().onState(TARGET,"other",false,105)==ReviewReturnDraft.Decision.CANCEL,"unrelated root");
        check(draft().onState(TARGET,TARGET,false,8100)==ReviewReturnDraft.Decision.CANCEL,"expired");
        check(!d.canShow(TARGET,true,104),"unsafe cannot show");
        check(d.onState(SOURCE,SOURCE,false,105)==ReviewReturnDraft.Decision.CANCEL,"back to source after target");
        System.out.println("ReviewReturnDraftTest: "+checks+" checks passed");
    }
}
