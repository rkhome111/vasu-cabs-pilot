package com.vasucabs.driver.app;
import org.json.*;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;
public class TripWorkStateTest {
 private Booking booking(int id,String status)throws Exception{return new Booking(ApiClientTest.booking(id,ApiClientTest.car(1,"9000000001")).put("status",status));}
 private JSONObject trip(Booking booking)throws Exception{return new JSONObject().put("phone","9000000001").put("booking",booking.json).put("phase","REVIEW").put("paymentDraft","नकद भुगतान बाकी है").put("endOdometer","1100").put("rawKm",100);}
 @Test public void allOtherStatusesAllowCurrentStartedTripAndPreservePendingDraft()throws Exception{
  for(String status:new String[]{"Payment-due","New","Completed","Cancelled","Unknown",""}){
   Booking current=booking(2,"InProgress"),other=booking(1,status);JSONObject draft=trip(other),state=new JSONObject().put("activeTrip",draft);
   assertFalse(TripWorkState.otherInProgress(current,List.of(current,other),draft));
   assertTrue(TripWorkState.activate(state,"9000000001",current,List.of(current,other)));
   assertFalse(state.has("activeTrip"));assertEquals("नकद भुगतान बाकी है",state.getJSONObject("bookingTripDrafts").getJSONObject("9000000001:1").getString("paymentDraft"));
  }
 }
 @Test public void otherInProgressBlocksEvenWhenLocalDraftSaysReview()throws Exception{
  Booking current=booking(2,"InProgress"),other=booking(1,"InProgress");JSONObject state=new JSONObject().put("activeTrip",trip(other));
  assertTrue(TripWorkState.otherInProgress(current,List.of(current,other),state.getJSONObject("activeTrip")));
  assertFalse(TripWorkState.activate(state,"9000000001",current,List.of(current,other)));
  assertEquals("1",new Booking(state.getJSONObject("activeTrip").getJSONObject("booking")).id());assertFalse(state.has("bookingTripDrafts"));
 }
 @Test public void otherRunningTripInListBlocksEvenWithoutALocalDraft()throws Exception{
  Booking current=booking(2,"InProgress");assertTrue(TripWorkState.otherInProgress(current,List.of(current,booking(3,"InProgress")),null));
  assertFalse(TripWorkState.otherInProgress(current,List.of(current),null));
 }
 @Test public void returningToPaymentDueRestoresItsOwnReadingsAndComment()throws Exception{
  Booking due=booking(1,"Payment-due"),current=booking(2,"InProgress");JSONObject state=new JSONObject().put("activeTrip",trip(due));
  assertTrue(TripWorkState.activate(state,"9000000001",current,List.of(current,due)));
  state.put("activeTrip",trip(new Booking(new JSONObject(current.json.toString()).put("status","Completed"))));
  assertTrue(TripWorkState.activate(state,"9000000001",due,List.of(due)));
  assertEquals("1100",state.getJSONObject("activeTrip").getString("endOdometer"));assertEquals("नकद भुगतान बाकी है",state.getJSONObject("activeTrip").getString("paymentDraft"));
 }
 @Test public void latestStatusOverridesAnOutdatedLocalInProgressFlag()throws Exception{
  Booking old=booking(1,"InProgress"),fresh=booking(1,"Payment-due"),current=booking(2,"InProgress");
  assertFalse(TripWorkState.otherInProgress(current,List.of(current,fresh),trip(old)));
 }
}
