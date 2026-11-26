package com.vasucabs.driver.app;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import java.time.*;
import java.util.*;

public class ApiClientTest {
    @Test public void missingFareEndpointCanFallBackOnlyWhenBookingStillBelongsToDriver()throws Exception {
        Fake api=new Fake(){@Override public Object request(String method,String path,JSONObject body)throws Exception{
            if(path.endsWith("/recalculate"))throw new BookingNotAssigned("Missing endpoint");return super.request(method,path,body);
        }};
        Exception error=assertThrows(java.io.IOException.class,()->api.fareByBooking(new Booking(api.bookings.getJSONObject(0)),PHONE,1000,1100,"2026-11-08T10:00:00","2026-11-08T14:00:00"));
        assertFalse(error instanceof ApiClient.BookingNotAssigned);assertTrue(error.getMessage().contains("unavailable"));
    }
    @Test public void removedBookingNeverUsesTheUnavailableFareFallback()throws Exception {
        Fake api=new Fake(){@Override public Object request(String method,String path,JSONObject body)throws Exception{
            if(path.endsWith("/recalculate") || method.equals("GET"))throw new BookingNotAssigned("Removed");return super.request(method,path,body);
        }};
        assertThrows(ApiClient.BookingNotAssigned.class,()->api.fareByBooking(new Booking(api.bookings.getJSONObject(0)),PHONE,1000,1100,"2026-11-08T10:00:00","2026-11-08T14:00:00"));
    }
    @Test public void reviewedCompletionChecksTheLatestBookingPriceBeforeWriting()throws Exception {
        Fake api=new Fake();api.bookings.getJSONObject(0).put("status","InProgress");Booking original=new Booking(new JSONObject(api.bookings.getJSONObject(0).toString()));
        String expected=FareReview.bookingKey(original);api.bookings.getJSONObject(0).put("bookingAmount",2000);
        assertThrows(ApiClient.FareChanged.class,()->api.updateReviewed(original,PHONE,"Completed",1800,"Cash paid",null,expected));assertEquals(0,api.writes);
    }
    @Test public void rejectedExtraFareSendsOriginalAmountDenialAndExpectedBackendAmount()throws Exception {
        Fake api=new Fake();api.bookings.getJSONObject(0).put("status","InProgress");Booking original=new Booking(api.bookings.getJSONObject(0));
        api.updateReviewed(original,PHONE,"Completed",1800,FareReview.DENIED,null,FareReview.bookingKey(original));
        assertEquals(1800,api.sent.getInt("expectedBookingAmount"));assertEquals(1800,api.sent.getInt("bookingAmount"));
        assertTrue(api.sent.getString("comment").contains(FareReview.DENIED));assertFalse(api.sent.has("recalculation"));
    }
    @Test public void overlongHindiCommentIsTruncatedBeforeTheRequest() throws Exception {
        Fake api=new Fake();api.bookings.getJSONObject(0).put("status","InProgress");
        api.update(new Booking(api.bookings.getJSONObject(0)),PHONE,"Completed",1800,"क".repeat(600));
        assertEquals("क".repeat(512),api.sent.getString("comment"));
    }
    @Test public void bookingDiscoveryIncludesAllPickupDatesRegardlessOfHistoryFilter()throws Exception{
        Fake api=new Fake(){@Override public Object request(String method,String path,JSONObject body)throws Exception{if(path.contains("/bookings/search"))assertEquals("1970-01-01T00:00:00",body.getString("fromDate"));return super.request(method,path,body);}};
        api.dashboard(PHONE,TripRules.today().plusMonths(1),TripRules.today().plusMonths(2));
    }
    @Test public void missingCommentsNeverBecomeNullTextInCompletionNotes(){
        assertEquals("Paid in cash",ApiClient.combineComment("null","Paid in cash"));
        assertEquals("Paid in cash",ApiClient.combineComment(null,"Paid in cash"));
        assertEquals("Paid in cash",ApiClient.combineComment("Office note","Paid in cash"));
    }
    @Test public void manualCompletionWithOrWithoutDiscountNeverRequiresRecalculation()throws Exception {
        for(int discount:new int[]{0,200}){
            Fake api=new Fake();api.bookings.getJSONObject(0).put("status","InProgress").put("discountAmount",discount).put("comment",JSONObject.NULL)
                .put("tripDetails",new JSONObject().put("startOdometerKilometers",1000).put("endOdometerKilometers",1100).put("drivenKilometers",100));
            Booking saved=api.update(new Booking(api.bookings.getJSONObject(0)),PHONE,"Completed",1800,"100 km. Paid in cash.");
            assertEquals("Completed",saved.status());assertEquals(1800,saved.amount());assertEquals(discount,saved.json.getInt("discountAmount"));
            assertEquals(100,saved.json.getJSONObject("tripDetails").getDouble("drivenKilometers"),0);
            assertFalse(api.sent.has("recalculation"));assertFalse(api.sent.has("quotedFare"));assertFalse(api.sent.getString("comment").contains("null"));
            assertFalse(api.requests.stream().anyMatch(path->path.endsWith("/recalculate")));
        }
    }
    private static final String PHONE="9000000001";
    static class Fake extends ApiClient {
        JSONArray cars=new JSONArray(),bookings=new JSONArray();JSONObject sent,fareRequest;int writes=0;List<String> requests=new ArrayList<>();double price=2200;boolean wrongStatus;
        Fake()throws Exception{super("https://example.test",false,null);cars.put(car(1,PHONE));bookings.put(booking(1,car(1,PHONE)));}
        @Override public Object request(String method,String path,JSONObject body)throws Exception{
            requests.add(method+" "+path);
            if(path.equals("/api/driver/login"))return new JSONObject().put("mobileNo",body.getString("mobileNo")).put("vehicles",cars);
            if(path.startsWith("/api/driver/") && path.contains("/bookings/search"))return new JSONObject().put("content",bookings).put("totalPages",1).put("last",true);
            if(path.endsWith("/recalculate")){fareRequest=body;return new JSONObject().put("bookingId",1).put("totalFare",price).put("recommendedAmount",(int)Math.round(price)).put("type","Mini").put("discountAmount",200); }
            if(method.equals("GET") && path.startsWith("/api/driver/"))return bookings.getJSONObject(0);
            if(method.equals("PUT")){writes++;sent=body;JSONObject response=new JSONObject(bookings.getJSONObject(0).toString());for(Iterator<String> it=body.keys();it.hasNext();){String key=it.next();if(!key.equals("vehicleId"))response.put(key,body.get(key));}if(wrongStatus)response.put("status","New");return response;}
            throw new IllegalArgumentException(path);
        }
    }
    static JSONObject car(int id,String phone)throws Exception{return new JSONObject().put("id",id).put("driverContactNo",phone).put("type","SUV").put("registrationNo","BR06PG0533");}
    static JSONObject booking(int id,JSONObject car)throws Exception{return new JSONObject().put("id",id).put("vehicle",car).put("from","Darbhanga").put("to","Patna").put("type","Mini").put("tripType","ONE_WAY").put("startTime","2026-11-08T10:00:00").put("endTime","2026-11-08T16:00:00").put("mobileNo","9000000002").put("email","customer@example.test").put("fromLatitude",26.1).put("fromLongitude",85.3).put("toLatitude",25.6).put("toLongitude",85.1).put("bookingAmount",1800).put("comment","Office note").put("status","New");}
    @Test public void onlyCarsWithExactDriverPhoneCanLogIn()throws Exception{Fake api=new Fake();api.cars.put(car(2,"9000000099"));assertEquals(1,api.cars(PHONE).size());assertThrows(java.io.IOException.class,()->api.cars("9000000088"));}
    @Test public void unrelatedBookingsNeverReachDriverDashboard()throws Exception{Fake api=new Fake();api.bookings.put(booking(2,car(2,"9000000099")));api.bookings.put(booking(3,car(1,"9000000088")));assertEquals(1,api.dashboard(PHONE,TripRules.today(),TripRules.today()).bookings().size());}
    @Test public void startingPreservesAmountsNotesScheduleEmailAndCoordinates()throws Exception{Fake api=new Fake();Booking known=new Booking(api.bookings.getJSONObject(0));Booking saved=api.update(known,PHONE,"InProgress",1,"Overwrite attempt");assertEquals("InProgress",saved.status());assertEquals(1800,api.sent.getInt("bookingAmount"));assertEquals("Office note",api.sent.getString("comment"));assertEquals("2026-11-08T10:00:00",api.sent.getString("startTime"));assertEquals("customer@example.test",api.sent.getString("email"));assertEquals(26.1,api.sent.getDouble("fromLatitude"),0);}
    @Test public void completedBookingWritesFinalAmountAndReplacesComment()throws Exception{Fake api=new Fake();api.bookings.getJSONObject(0).put("status","InProgress");Booking known=new Booking(api.bookings.getJSONObject(0));Booking saved=api.update(known,PHONE,"Completed",2300,"₹1000 cash; ₹1300 PhonePe to office");assertEquals(2300,saved.amount());assertEquals("Completed",saved.status());assertEquals("₹1000 cash; ₹1300 PhonePe to office",api.sent.getString("comment"));assertTrue(api.sent.getString("comment").contains("PhonePe"));}
    @Test public void changedAssignmentOrTerminalStatusBlocksWrite()throws Exception{Fake api=new Fake();Booking original=new Booking(new JSONObject(api.bookings.getJSONObject(0).toString()));api.bookings.getJSONObject(0).put("vehicle",car(1,"9000000099"));assertThrows(java.io.IOException.class,()->api.update(original,PHONE,"InProgress",1800,""));assertEquals(0,api.writes);api.bookings.getJSONObject(0).put("vehicle",car(1,PHONE)).put("status","Cancelled");assertThrows(java.io.IOException.class,()->api.update(original,PHONE,"InProgress",1800,""));assertEquals(0,api.writes);}
    @Test public void completionRetryRecognizesAnAlreadySavedAmountAndNote()throws Exception{Fake api=new Fake();api.bookings.getJSONObject(0).put("status","Completed").put("bookingAmount",2300).put("comment","Office note\nDriver final summary");Booking saved=api.update(new Booking(api.bookings.getJSONObject(0)),PHONE,"Completed",2300,"Driver final summary");assertEquals("Completed",saved.status());assertEquals(0,api.writes);}
    @Test public void serverMustConfirmRequestedStatus()throws Exception{Fake api=new Fake();api.wrongStatus=true;assertThrows(java.io.IOException.class,()->api.update(new Booking(api.bookings.getJSONObject(0)),PHONE,"InProgress",1800,""));}
    @Test public void duplicatePaymentNotesAreNotAppendedAgain(){assertEquals("Paid to office",ApiClient.combineComment("Original\n\nPaid to office","Paid to office"));}
    @Test public void loginUsesBackendValidationRatherThanFetchingAllRegisteredCars()throws Exception{Fake api=new Fake();api.cars(PHONE);assertEquals(Arrays.asList("POST /api/driver/login"),api.requests);}
    @Test public void dashboardAndBookingReadsUseDriverScopedRoutes()throws Exception{Fake api=new Fake();api.dashboard(PHONE,TripRules.today(),TripRules.today());api.fresh(new Booking(api.bookings.getJSONObject(0)),PHONE);assertTrue(api.requests.stream().anyMatch(path->path.startsWith("POST /api/driver/"+PHONE+"/bookings/search")));assertTrue(api.requests.contains("GET /api/driver/"+PHONE+"/bookings/1"));assertFalse(api.requests.stream().anyMatch(path->path.contains("/vehicle/register-vehicle")||path.startsWith("POST /book/bookings")));}

    @Test public void tripStopSendsCapturedCoordinatesAndRequiresPersistedEndpoint()throws Exception {
        JSONObject response=booking(1,car(1,PHONE)).put("status","InProgress");
        JSONObject[] sent={null};String[] route={null};
        ApiClient client=new ApiClient("https://example.test",false,null){
            @Override public Object request(String method,String path,JSONObject body){sent[0]=body;route[0]=method+" "+path;return response;}
        };
        JSONObject fix=new JSONObject().put("latitude",26.1).put("longitude",85.3).put("accuracyMeters",5).put("observedAt","2026-11-08T12:00:00Z").put("elapsedRealtimeMillis",1234);
        Booking known=new Booking(response);
        assertThrows(java.io.IOException.class,()->client.tripEvent(known,PHONE,"stop",fix,12.5));
        response.put("tripDetails",new JSONObject().put("stoppedAt","2026-11-08T12:00:00Z"));
        assertThrows(java.io.IOException.class,()->client.tripEvent(known,PHONE,"stop",fix,12.5));
        response.getJSONObject("tripDetails").put("endLatitude",26.1).put("endLongitude",85.3);
        assertEquals("InProgress",client.tripEvent(known,PHONE,"stop",fix,12.5).status());
        assertEquals("POST /api/driver/"+PHONE+"/bookings/1/stop",route[0]);
        assertEquals(26.1,sent[0].getDouble("latitude"),0);assertEquals(12.5,sent[0].getDouble("gpsKilometers"),0);
        assertEquals("1",sent[0].getString("vehicleId"));assertFalse(sent[0].has("elapsedRealtimeMillis"));
    }
    @Test public void tripEventRejectsChangedAssignmentEvenIfEndpointWasReturned()throws Exception {
        JSONObject known=booking(1,car(1,PHONE));JSONObject changed=new JSONObject(known.toString()).put("vehicle",car(2,PHONE));
        changed.put("status","InProgress").put("tripDetails",new JSONObject().put("startedAt","2026-11-08T12:00:00Z"));
        ApiClient client=new ApiClient("https://example.test",false,null){@Override public Object request(String method,String path,JSONObject body){return changed;}};
        assertThrows(java.io.IOException.class,()->client.tripEvent(new Booking(known),PHONE,"start",new JSONObject(),0));
    }

    @Test public void recalculationSendsBookingIdOdometersAndTimesToTheOwnedBookingEndpoint()throws Exception{
        Fake api=new Fake();Booking booking=new Booking(api.bookings.getJSONObject(0));
        var fare=api.fareByBooking(booking,PHONE,10234,10520,"2026-11-08T10:00:00","2026-11-08T14:00:00");
        assertEquals(1,api.fareRequest.getLong("bookingId"));assertEquals(10234,api.fareRequest.getDouble("startKilometer"),0);assertEquals(10520,api.fareRequest.getDouble("endKilometer"),0);
        assertEquals("2026-11-08T14:00:00",api.fareRequest.getString("endTime"));assertEquals("Mini",fare.type());assertFalse(api.fareRequest.has("discountAmount"));
        assertTrue(api.requests.contains("POST /api/driver/"+PHONE+"/bookings/1/recalculate"));
    }
    @Test public void savedDiscountCanReduceTheRecommendationBelowTheOldBookedAmount()throws Exception{
        Fake api=new Fake();api.price=1500;
        assertEquals(1500,api.fareByBooking(new Booking(api.bookings.getJSONObject(0)),PHONE,1000,1100,"2026-11-08T10:00:00","2026-11-08T14:00:00").recommended());
    }
    @Test public void finalUpdateIncludesTheInputsAndNetQuoteForServerVerification()throws Exception{
        Fake api=new Fake();api.bookings.getJSONObject(0).put("status","InProgress");Booking booking=new Booking(api.bookings.getJSONObject(0));
        var quote=api.fareByBooking(booking,PHONE,1000,1100,"2026-11-08T10:00:00","2026-11-08T14:00:00");
        api.update(booking,PHONE,"Completed",2300,"Payment notes",quote);
        assertEquals(2200,api.sent.getDouble("quotedFare"),0);assertEquals(1,api.sent.getJSONObject("recalculation").getLong("bookingId"));assertEquals(2300,api.sent.getInt("bookingAmount"));
    }

    @Test public void completionWithoutFareCalculationSendsNotesAndFinalAmount()throws Exception {
        Fake api=new Fake();api.bookings.getJSONObject(0).put("status","InProgress").put("discountAmount",200);
        api.update(new Booking(api.bookings.getJSONObject(0)),PHONE,"Completed",1800,"Received cash; balance paid to office");
        assertFalse(api.sent.has("recalculation"));assertFalse(api.sent.has("quotedFare"));
        assertEquals(1800,api.sent.getInt("bookingAmount"));assertTrue(api.sent.getString("comment").contains("Received cash"));
        assertFalse(api.requests.stream().anyMatch(path->path.endsWith("/recalculate")));
    }
    @Test public void completionRejectsEmptyNotesBeforeAnyRequest()throws Exception {
        Fake api=new Fake();Booking row=new Booking(api.bookings.getJSONObject(0));
        for(String note:new String[]{null,"","   "})assertThrows(java.io.IOException.class,()->api.update(row,PHONE,"Completed",1800,note));
        assertEquals(0,api.requests.size());
    }
    @Test public void startRequiresSavedCoordinatesInAdditionToTimestamp()throws Exception {
        JSONObject response=booking(1,car(1,PHONE)).put("status","InProgress");
        JSONObject details=new JSONObject().put("startedAt","2026-11-08T12:00:00Z");response.put("tripDetails",details);
        ApiClient client=new ApiClient("https://example.test",false,null){@Override public Object request(String method,String path,JSONObject body){return response;}};
        Booking row=new Booking(response);JSONObject point=new JSONObject().put("latitude",0).put("longitude",0);
        assertThrows(java.io.IOException.class,()->client.tripEvent(row,PHONE,"start",point,0));
        details.put("startLatitude",0).put("startLongitude",181);
        assertThrows(java.io.IOException.class,()->client.tripEvent(row,PHONE,"start",point,0));
        details.put("startLongitude",0);assertEquals("InProgress",client.tripEvent(row,PHONE,"start",point,0).status());
    }

}
