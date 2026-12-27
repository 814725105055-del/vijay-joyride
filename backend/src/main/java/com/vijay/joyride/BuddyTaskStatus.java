package com.vijay.joyride;

/** Process-local fixed phases and latest deterministic local result only. No prompt, app names, history or logs. */
final class BuddyTaskStatus {
    enum Phase {
        IDLE("Ready"), REVIEW("Waiting for review"), WORKING("Working"),
        LOCAL_DONE("Local task completed"), AI_REPLY("AI text reply received"), APP_VERIFIED("Target app verified"), UI_ACTION_ACCEPTED("Approved action accepted by Android"),
        FAILED("Not completed"), PAUSED("Stopped or protected");
        final String label;
        Phase(String label){this.label=label;}
    }
    record Snapshot(Phase phase,int completed,int total,String localResult) {}
    private static Snapshot snapshot=new Snapshot(Phase.IDLE,0,0,"");
    static synchronized Snapshot current(){return snapshot;}
    static synchronized void set(Phase phase,int completed,int total){
        if(total<0||completed<0||completed>total)throw new IllegalArgumentException("Invalid task counts");
        snapshot=new Snapshot(phase,completed,total,"");
    }
    static synchronized void local(BuddyLocalWork.Result result){
        snapshot=new Snapshot(result.ok()?Phase.LOCAL_DONE:Phase.FAILED,result.completed(),result.total(),result.text());
    }
}
