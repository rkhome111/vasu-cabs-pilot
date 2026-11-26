package com.vasucabs.driver.app;

final class CommentRules {
    static final int MAX_LENGTH=512;
    private CommentRules() {}
    static int length(String text){return text.codePointCount(0,text.length());}
    static String truncate(String text,int maximum){return length(text)<=maximum?text:text.substring(0,text.offsetByCodePoints(0,maximum));}
    static String completion(String text,boolean denied){
        String comment=text==null?"":text.trim();
        if(comment.isEmpty())throw new IllegalArgumentException("Enter a comment before completing the booking.");
        if(denied){
            comment=comment.replace(FareReview.DENIED,"").trim();
            comment=truncate(comment,MAX_LENGTH-length(FareReview.DENIED)-1).trim();
            return comment.isEmpty()?FareReview.DENIED:comment+"\n"+FareReview.DENIED;
        }
        return truncate(comment,MAX_LENGTH);
    }
}
