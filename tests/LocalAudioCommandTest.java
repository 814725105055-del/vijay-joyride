package com.vijay.joyride;
public final class LocalAudioCommandTest{
    private static void expect(String text,LocalAudioCommand.Kind kind){
        if(LocalAudioCommand.parse(text)!=kind)throw new AssertionError("Unexpected local control classification: "+text);
    }
    public static void main(String[] args){
        expect("Play local audio",LocalAudioCommand.Kind.PLAY);
        expect("Buddy, பாட்டு போடு",LocalAudioCommand.Kind.PLAY);
        expect("play pannu",LocalAudioCommand.Kind.PLAY);
        expect("pause pannu",LocalAudioCommand.Kind.PAUSE);
        expect("இடைநிறுத்து",LocalAudioCommand.Kind.PAUSE);
        expect("தொடரு",LocalAudioCommand.Kind.RESUME);
        expect("resume audio",LocalAudioCommand.Kind.RESUME);
        expect("பாட்டை நிறுத்து",LocalAudioCommand.Kind.STOP);
        expect("stop local audio",LocalAudioCommand.Kind.STOP);
        expect("play YouTube music",LocalAudioCommand.Kind.REJECTED);
        expect("pause and send",LocalAudioCommand.Kind.REJECTED);
        expect("don't play audio",LocalAudioCommand.Kind.REJECTED);
        expect("play local audio and open Chrome",LocalAudioCommand.Kind.REJECTED);
        expect("stop listening",LocalAudioCommand.Kind.NONE);
        expect("open YouTube",LocalAudioCommand.Kind.NONE);
        expect("open Play Store",LocalAudioCommand.Kind.NONE);
        expect("click: Play clip",LocalAudioCommand.Kind.NONE);
        expect("click: Stop clip",LocalAudioCommand.Kind.NONE);
        expect("click: Pause clip",LocalAudioCommand.Kind.NONE);
        expect("click: Resume clip",LocalAudioCommand.Kind.NONE);
        expect("click: Prepare clip",LocalAudioCommand.Kind.NONE);
        expect("note: play guitar tomorrow",LocalAudioCommand.Kind.NONE);
        expect("teach: music = play",LocalAudioCommand.Kind.NONE);
        expect("learn reply: song = play again",LocalAudioCommand.Kind.NONE);
        expect("write a song",LocalAudioCommand.Kind.NONE);
        expect("explain pause button in code",LocalAudioCommand.Kind.NONE);
        expect("please play music on Spotify",LocalAudioCommand.Kind.REJECTED);
        expect("don't pause audio",LocalAudioCommand.Kind.REJECTED);
        expect("பாட்டு போடாதே",LocalAudioCommand.Kind.REJECTED);
        expect("go to YouTube and play",LocalAudioCommand.Kind.REJECTED);
        expect("start playback",LocalAudioCommand.Kind.PLAY);

        expect("type: pause music",LocalAudioCommand.Kind.NONE);
        expect("open YouTube and play",LocalAudioCommand.Kind.REJECTED);
        expect("calculate 12 * 3",LocalAudioCommand.Kind.NONE);
        expect("பாட்டை ஆன் பண்ணு",LocalAudioCommand.Kind.PLAY);
        expect("பாட்டு ஆன் பண்ணு",LocalAudioCommand.Kind.PLAY);
        expect("paattu on pannu",LocalAudioCommand.Kind.PLAY);
        expect("song on pannu",LocalAudioCommand.Kind.PLAY);
        expect("பாட்டை ஆஃப் பண்ணு",LocalAudioCommand.Kind.STOP);
        expect("பாட்டு ஆஃப் பண்ணு",LocalAudioCommand.Kind.STOP);
        expect("paattu off pannu",LocalAudioCommand.Kind.STOP);
        expect("song off pannu",LocalAudioCommand.Kind.STOP);
        expect("பாட்டை ஆஃப் பண்ணாதே",LocalAudioCommand.Kind.REJECTED);
        System.out.println("Local audio grammar: 43 exact and refused cases passed");
    }
}
