package com.vasucabs.driver.app;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class FareReviewTest {
    private Booking booking()throws Exception{return new Booking(ApiClientTest.booking(1,ApiClientTest.car(1,"9000000001")).put("status","InProgress").put("discountAmount",200));}
    private JSONObject trip()throws Exception{return new JSONObject().put("startOdometer","1000").put("endOdometer","1100").put("startedAt","2026-11-10T10:00:00").put("endedAt","2026-11-10T14:00:00");}
    private ApiClient.Fare quote(int amount)throws Exception{return new ApiClient.Fare(1800,amount,amount,"MINI",new JSONObject().put("discountAmount",200).put("grossFare",amount+200),new JSONObject().put("bookingId",1));}
    @Test public void higherNetFareRequiresAcceptOrRejectBeforeCompletion()throws Exception {
        var trip=trip();FareReview.stage(trip,booking(),quote(2300),null);
        assertTrue(FareReview.pending(trip));assertThrows(IllegalStateException.class,()->FareReview.finalAmount(trip));
        FareReview.choose(trip,true);assertEquals(2300,FareReview.finalAmount(trip));assertNotNull(FareReview.completionQuote(trip));
    }
    @Test public void rejectionKeepsExistingAmountAndMandatoryDenialCommentAcrossRestart()throws Exception {
        var booking=booking();var trip=trip();FareReview.stage(trip,booking,quote(2300),null);FareReview.choose(trip,false);
        trip=new JSONObject(trip.toString());assertEquals(1800,FareReview.finalAmount(trip));assertNull(FareReview.completionQuote(trip));
        assertEquals("User has denied extra payment.",FareReview.decisionComment(trip));assertTrue(FareReview.current(trip,booking));
        assertEquals(FareReview.DENIED,trip.getString("paymentDraft"));
        FareReview.choose(trip,true);assertEquals(1800,FareReview.finalAmount(trip)); // An old queued tap cannot reverse a completed choice.
    }
    @Test public void equalOrLowerQuoteRetainsExistingFareWithoutConsentPrompt()throws Exception {
        for(int amount:new int[]{1600,1800}){var trip=trip();FareReview.stage(trip,booking(),quote(amount),null);
            assertFalse(FareReview.pending(trip));assertEquals(1800,FareReview.finalAmount(trip));assertEquals("",FareReview.decisionComment(trip));}
    }
    @Test public void unavailableCalculationDoesNotPreventStoppingAndRetainsExistingFare()throws Exception {
        var trip=trip();FareReview.stage(trip,booking(),null,"Fare service unavailable");
        assertFalse(FareReview.pending(trip));assertEquals(1800,FareReview.finalAmount(trip));assertNull(FareReview.completionQuote(trip));
        assertTrue(FareReview.decisionComment(trip).contains("existing fare retained"));
    }
    @Test public void changedOdometerOrBackendPriceInvalidatesSavedConsent()throws Exception {
        var booking=booking();var trip=trip();FareReview.stage(trip,booking,quote(2300),null);FareReview.choose(trip,true);
        assertTrue(FareReview.current(trip,booking));trip.put("endOdometer","1200");assertFalse(FareReview.current(trip,booking));
        trip.put("endOdometer","1100");booking.json.put("bookingAmount",2000);assertFalse(FareReview.current(trip,booking));
    }
    @Test public void officeCommentChangesDoNotEraseAnUnchangedFareDecision()throws Exception {
        var booking=booking();var trip=trip();FareReview.stage(trip,booking,quote(2300),null);FareReview.choose(trip,false);
        booking.json.put("comment","New office note");assertTrue(FareReview.current(trip,booking));assertEquals(FareReview.DENIED,FareReview.decisionComment(trip));
    }
    @Test public void acceptedQuoteSurvivesProcessRestartWithoutReapplyingDiscount()throws Exception {
        var trip=trip();FareReview.stage(trip,booking(),quote(2300),null);FareReview.choose(trip,true);
        trip=new JSONObject(trip.toString());assertEquals(2300,FareReview.finalAmount(trip));assertEquals(2300,FareReview.completionQuote(trip).server(),0);
        assertEquals(200,FareReview.completionQuote(trip).breakdown().getDouble("discountAmount"),0);
    }
}
