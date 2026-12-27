package com.vijay.joyride;

import java.math.BigDecimal;
import java.math.MathContext;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * B21: deterministic offline skills. Plans are limited to five read-only local
 * tasks. Validate the whole plan before running anything. No shell, Python
 * runtime, model, network requests, screen access, contacts, or stored history.
 */
final class BuddyLocalWork {
    record Result(boolean ok, String text, int completed, int total) {}
    private static final Pattern CALC = Pattern.compile(
        "(?i)^(?:calculate|calc)\\s+(-?\\d{1,12}(?:\\.\\d{1,6})?)\\s*([+*/x×÷-])\\s*(-?\\d{1,12}(?:\\.\\d{1,6})?)$");
    private static final Pattern PREFIX = Pattern.compile("(?iu)^(?:hey\\s+)?(?:buddy|படி|பட்டி)[\\s,:!.-]+");
    static Result run(String raw, Date now) {
        if (raw == null) return null;
        String text = PREFIX.matcher(raw.trim()).replaceFirst("").trim();
        if (text.length() > 800) return text.toLowerCase(Locale.ROOT).startsWith("plan:") ? fail("Plan is too long.",1) : null;
        if (text.toLowerCase(Locale.ROOT).startsWith("plan:")) {
            String[] commands = text.substring(5).split(";",-1);
            if (commands.length < 2 || commands.length > 5) return fail("Use 2–5 local tasks separated by semicolons.",commands.length);
            Result[] results = new Result[commands.length];
            for (int i=0;i<commands.length;i++) {
                results[i]=single(commands[i].trim(),now);
                if (results[i]==null || !results[i].ok)
                    return fail("Plan stopped: step "+(i+1)+" is invalid or requires review. Nothing was executed.",commands.length);
            }
            StringBuilder out = new StringBuilder();
            for (int i=0;i<results.length;i++) out.append(i+1).append(". ").append(results[i].text).append("\n");
            return new Result(true,out.toString().trim(),results.length,results.length);
        }
        return single(text,now);
    }
    private static Result success(String text) { return new Result(true,text,1,1); }
    private static Result fail(String text,int total) { return new Result(false,text,0,total); }
    private static Result single(String text,Date now) {
        String low=text.toLowerCase(Locale.ROOT).trim();
        if (low.equals("time")||low.equals("what time is it")||low.equals("நேரம் என்ன")||low.equals("மணி என்ன"))
            return success("Time: "+DateFormat.getTimeInstance(DateFormat.SHORT).format(now));
        if (low.equals("date")||low.equals("what is today's date")||low.equals("தேதி என்ன"))
            return success("Date: "+DateFormat.getDateInstance(DateFormat.LONG).format(now));
        Matcher calc=CALC.matcher(text);
        if(calc.matches()){
            try {
                BigDecimal a=new BigDecimal(calc.group(1)), b=new BigDecimal(calc.group(3));
                BigDecimal answer=switch(calc.group(2)){
                    case "+" -> a.add(b); case "-" -> a.subtract(b);
                    case "*","x","X","×" -> a.multiply(b);
                    default -> a.divide(b,MathContext.DECIMAL128);
                };
                return success("Result: "+answer.stripTrailingZeros().toPlainString());
            } catch(ArithmeticException e){return fail("Cannot divide by zero.",1);}
        }
        if(low.startsWith("calculate ")||low.startsWith("calc "))return fail("Use: calculate 12 * 3 (one arithmetic operation).",1);
        if(low.equals("python help"))return success("Offline Python examples: hello, variables, loops, functions, lists, dictionaries, exceptions. Say or type 'python example loops'. For new coding questions, use optional reviewed AI. These are examples, not code execution.");
        if(low.startsWith("python example ")){
            String snippet=switch(low.substring(15).trim()){
                case "hello" -> "print('Hello, Buddy!')";
                case "variables" -> "voltage = 12\ncurrent = 2\nprint(voltage * current)  # watts";
                case "loops" -> "for i in range(5):\n    print(i)";
                case "functions" -> "def power(voltage, current):\n    return voltage * current\nprint(power(12, 2))";
                case "lists" -> "values = [10, 20, 30]\nprint(sum(values) / len(values))";
                case "dictionaries" -> "motor = {'voltage': 12, 'current': 2}\nprint(motor['voltage'])";
                case "exceptions" -> "try:\n    value = int('abc')\nexcept ValueError:\n    print('Enter a number')";
                default -> null;
            };
            return snippet==null?fail("Unknown offline Python topic. Use python help.",1):success("Python example (not executed):\n"+snippet);
        }
        return null;
    }
}
