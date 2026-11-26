package com.vasucabs.driver.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class CommentRulesTest {
 @Test public void sendsOnlyTheDriverComment(){assertEquals("नकद भुगतान मिला",CommentRules.completion(" नकद भुगतान मिला ",false));}
 @Test public void truncatesHindiAt512BeforeSending(){assertEquals("क".repeat(512),CommentRules.completion("क".repeat(600),false));assertEquals("क".repeat(512),CommentRules.truncate("क".repeat(600),512));}
 @Test public void unicodeTruncationDoesNotSplitEmoji(){String text="🚗".repeat(600);String limited=CommentRules.truncate(text,512);assertEquals(512,CommentRules.length(limited));assertEquals("🚗".repeat(512),limited);}
 @Test public void reservesRoomForTheRequiredRefusalNote(){String limited=CommentRules.completion("क".repeat(600),true);assertEquals(512,CommentRules.length(limited));assertTrue(limited.endsWith("\n"+FareReview.DENIED));assertEquals(FareReview.DENIED,CommentRules.completion(FareReview.DENIED,true));}
}
