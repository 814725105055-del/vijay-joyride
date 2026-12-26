package com.vijay.joyride;
import java.util.Map;
/** Offline approximate Romanization; never changes Latin text or recipient names. */
final class Tanglish {
    private static final Map<Character,String> C=Map.ofEntries(Map.entry('க',"k"),Map.entry('ங',"ng"),Map.entry('ச',"ch"),Map.entry('ஞ',"nj"),Map.entry('ட',"d"),Map.entry('ண',"n"),Map.entry('த',"th"),Map.entry('ந',"n"),Map.entry('ப',"p"),Map.entry('ம',"m"),Map.entry('ய',"y"),Map.entry('ர',"r"),Map.entry('ல',"l"),Map.entry('வ',"v"),Map.entry('ழ',"zh"),Map.entry('ள',"l"),Map.entry('ற',"r"),Map.entry('ன',"n"),Map.entry('ஜ',"j"),Map.entry('ஷ',"sh"),Map.entry('ஸ',"s"),Map.entry('ஹ',"h"),Map.entry('ஶ',"sh"));
    private static final Map<Character,String> V=Map.ofEntries(Map.entry('அ',"a"),Map.entry('ஆ',"aa"),Map.entry('இ',"i"),Map.entry('ஈ',"ee"),Map.entry('உ',"u"),Map.entry('ஊ',"oo"),Map.entry('எ',"e"),Map.entry('ஏ',"ae"),Map.entry('ஐ',"ai"),Map.entry('ஒ',"o"),Map.entry('ஓ',"oo"),Map.entry('ஔ',"au"));
    private static final Map<Character,String> S=Map.ofEntries(Map.entry('ா',"aa"),Map.entry('ி',"i"),Map.entry('ீ',"ee"),Map.entry('ு',"u"),Map.entry('ூ',"oo"),Map.entry('ெ',"e"),Map.entry('ே',"ae"),Map.entry('ை',"ai"),Map.entry('ொ',"o"),Map.entry('ோ',"oo"),Map.entry('ௌ',"au"),Map.entry('்',""));
    private static final Map<String,String> WORDS=Map.of("ஹாய்","Hi","வணக்கம்","Vanakkam","மாப்ள","Mapla","மாப்பிள்ளை","Mapla","என்ன","enna","பண்ணு","pannu","சொல்லு","sollu","வா","vaa","நன்றி","nandri","சரி","seri");
    static String convert(String input){
        if(input==null||input.isEmpty())return input;
        StringBuilder out=new StringBuilder();
        for(int i=0;i<input.length();){
            char ch=input.charAt(i);
            if(ch<0x0B80||ch>0x0BFF){out.append(ch);i++;continue;}
            int end=i+1;while(end<input.length()&&input.charAt(end)>=0x0B80&&input.charAt(end)<=0x0BFF)end++;
            String word=input.substring(i,end), common=WORDS.get(word);
            if(common!=null){out.append(common);i=end;continue;}
            for(int j=i;j<end;j++){
                ch=input.charAt(j);
                String c=C.get(ch),v=V.get(ch);
                if(c!=null){out.append(c);if(j+1<end&&S.containsKey(input.charAt(j+1)))out.append(S.get(input.charAt(++j)));else out.append("a");}
                else if(v!=null)out.append(v);
                else if(ch>='௦'&&ch<='௯')out.append((char)('0'+ch-'௦'));
                else out.append(ch);
            }
            i=end;
        }
        return out.toString();
    }
}
