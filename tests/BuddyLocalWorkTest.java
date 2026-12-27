package com.vijay.joyride;
import java.util.Date;

public final class BuddyLocalWorkTest {
    static int passed;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);passed++;}
    public static void main(String[] args){
        Date now=new Date(0);
        check(BuddyLocalWork.run("Buddy calculate 12 * 3",now).text().equals("Result: 36"),"multiply");
        check(BuddyLocalWork.run("calculate -2 + 5",now).text().equals("Result: 3"),"negative");
        check(BuddyLocalWork.run("calculate 2 / 0",now).ok()==false,"divide zero");
        check(BuddyLocalWork.run("calculate 1+2*3",now).ok()==false,"no eval");
        check(BuddyLocalWork.run("calculate 0.1 + 0.2",now).text().equals("Result: 0.3"),"exact decimal");
        check(BuddyLocalWork.run("date",now).text().startsWith("Date:"),"date");
        check(BuddyLocalWork.run("time",now).text().startsWith("Time:"),"time");
        check(BuddyLocalWork.run("python example loops",now).text().contains("range(5)"),"Python example");
        check(BuddyLocalWork.run("python example unknown",now).ok()==false,"topic refusal");
        check(BuddyLocalWork.run("python run rm -rf /",now)==null,"no execution");
        BuddyLocalWork.Result plan=BuddyLocalWork.run("plan: date; time; calculate 12 * 2; python example functions",now);
        check(plan.ok()&&plan.completed()==4&&plan.total()==4,"multi step plan");
        check(BuddyLocalWork.run("plan: time; open WhatsApp",now).completed()==0,"no partial execution");
        check(BuddyLocalWork.run("plan: calculate 1 / 0; date",now).completed()==0,"invalid plan");
        check(BuddyLocalWork.run("plan: time;date;",now).completed()==0,"empty step");
        check(!BuddyLocalWork.run("plan: time;time;time;time;time;time",now).ok(),"plan cap");
        check(BuddyLocalWork.run("pay 500",now)==null,"no payment");
        check(BuddyLocalWork.run("open YouTube",now)==null,"existing app router");
        BuddyTaskStatus.local(plan);
        check(BuddyTaskStatus.current().phase()==BuddyTaskStatus.Phase.LOCAL_DONE&&BuddyTaskStatus.current().completed()==4,"status");
        BuddyTaskStatus.local(BuddyLocalWork.run("calculate 1/0",now));
        check(BuddyTaskStatus.current().phase()==BuddyTaskStatus.Phase.FAILED,"failure status");
        BuddyTaskStatus.set(BuddyTaskStatus.Phase.PAUSED,0,0);
        check(BuddyTaskStatus.current().completed()==0,"clear counts when paused");
        System.out.println("B21 offline skills: "+passed+" tests passed");
    }
}
