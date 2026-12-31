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
        // Exact own overlay identity is not the same as the source Activity.
        check(d.allowPanelEvent(SOURCE,12,TARGET,7,7,12,false),"attached own panel event");
        check(!d.allowPanelEvent(SOURCE,8,TARGET,7,7,12,false),"own activity event rejected");
        check(!d.allowPanelEvent(SOURCE,Integer.MAX_VALUE,TARGET,7,7,Integer.MAX_VALUE,false),"undefined equality rejected");
        check(!d.allowPanelEvent(SOURCE,-1,TARGET,7,7,-1,false),"negative equality rejected");
        check(!d.allowPanelEvent(SOURCE,7,TARGET,7,7,7,false),"panel cannot alias target");
        check(!d.allowPanelEvent(SOURCE,12,"",7,7,12,false),"unknown active root rejected");
        check(!d.allowPanelEvent(SOURCE,12,TARGET,9,7,12,false),"same package different root window rejected");
        check(!d.allowPanelEvent(SOURCE,12,TARGET,7,7,12,true),"protected snapshot rejected");
        check(!d.allowPanelEvent("other",12,TARGET,7,7,12,false),"other package cannot alias panel id");
        check(!d.allowPanelEvent(null,12,TARGET,7,7,12,false),"null event rejected");
        check(d.allowPanelEvent(TARGET,7,TARGET,7,7,12,false),"exact target event");
        check(!d.allowPanelEvent(TARGET,6,TARGET,7,7,12,false),"other same-package target window rejected");
        System.out.println("ReviewReturnDraftTest: "+checks+" checks passed");
    }
}
