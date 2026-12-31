package com.vijay.joyride;
public final class SpeechFallbackTest {
    static int count;
    static void ok(boolean b){count++;if(!b)throw new AssertionError("speech fallback test "+count);}
    public static void main(String[] args){
        SpeechFallback f=new SpeechFallback("ta-IN",true,false,true);
        ok(f.current().offline()&&f.current().language().equals("ta-IN"));
        ok(f.next()&&f.current().language().equals("en-IN")&&f.current().offline());
        ok(f.next()&&f.current().language().equals("en-US")&&f.current().offline());
        ok(!f.next()&&f.current()==null);
        f=new SpeechFallback("ta-IN",true,true,true);
        ok(f.current().offline());ok(f.next()&&f.current().offline()&&f.current().language().equals("en-IN"));
        ok(f.next()&&f.current().offline()&&f.current().language().equals("en-US"));
        ok(f.next()&&!f.current().offline()&&f.current().language().equals("ta-IN"));
        f=new SpeechFallback("ta-IN",false,true,true);
        ok(f.current()!=null&&!f.current().offline());
        f=new SpeechFallback("ta-IN",false,false,true);ok(f.current()==null);
        f=new SpeechFallback("en-IN",true,false,true);ok(f.current().language().equals("en-IN"));ok(f.next()&&f.current().language().equals("en-US"));ok(!f.next());
        f=new SpeechFallback("ta-IN",false,true,false);ok(f.current()==null);
        f=new SpeechFallback(null,true,false,false);ok(f.current()!=null&&f.current().language()==null);
        ok(f.next()&&"en-IN".equals(f.current().language()));
        System.out.println(count+" speech recovery policy checks passed");
    }
}
