package com.vijay.joyride;

/** Deterministic brief preparation, not a model or execution engine. */
final class BuddyPromptStudio {
    static final String[] MODES={"Coding / debugging","Content ideas","Reel / video script","Project / task plan"};
    static String build(int mode,String task,int language){
        if(mode<0||mode>=MODES.length||task==null||task.codePoints().allMatch(Character::isWhitespace)||task.length()>2200
            ||!PrivacyPolicy.cloudTextAllowed(task)||PaymentDraft.looksLikePayment(task)||AppSafety.financial("",task))
            throw new IllegalArgumentException("Enter a non-private, non-financial task of up to 2200 characters.");
        String format=switch(mode){
            case 0 -> "Identify the requested programming language or ask if unclear. Provide complete source, filenames, dependencies, setup steps, and small test cases with expected results. Do not execute or claim execution.";
            case 1 -> "Offer distinct ideas, intended audience, hooks, value, and actionable next steps. Separate facts from assumptions.";
            case 2 -> "Provide a timeline, shot list, dialogue or captions, transitions, and original audio direction. Do not claim to have edited or exported footage.";
            default -> "Break the goal into ordered tasks, requirements, deliverables, blockers, and acceptance checks. Report only evidence-backed completion.";
        };
        String answer="TASK BRIEF\nObjective:\n"+task.trim()+"\n\nResponse language: "+BuddyLanguage.ai(language)
            +"\n\nDeliverables:\n"+format+"\n\nConstraints:\nPreserve the user’s constraints; flag uncertainty and request missing details. Return a draft for user review, not an external action.";
        if(!PrivacyPolicy.cloudTextAllowed(answer))throw new IllegalArgumentException("This task cannot be used in Prompt Studio.");
        return answer;
    }
}
