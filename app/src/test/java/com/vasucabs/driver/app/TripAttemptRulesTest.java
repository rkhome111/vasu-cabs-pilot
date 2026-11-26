package com.vasucabs.driver.app;
import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class TripAttemptRulesTest {
 private Booking row(String status,String start)throws Exception{JSONObject row=ApiClientTest.booking(784,ApiClientTest.car(1,"9000000001")).put("status",status);if(start!=null)row.put("tripDetails",new JSONObject().put("startedAt",start));return new Booking(row);}
 @Test public void resetToNewRetiresOldMeterAndPaymentData()throws Exception{
  Booking old=row("InProgress","2026-11-10T10:00:00Z"),reset=row("New",null);
  for(String phase:List.of("RUNNING","REVIEW","STOPPING","STARTING"))assertTrue(TripAttemptRules.replaced(old,reset,phase));
  JSONObject active=new JSONObject().put("phone","9000000001").put("booking",old.json).put("phase","STOPPING").put("endOdometer","1100");JSONObject state=new JSONObject().put("activeTrip",active);
  assertTrue(BookingSync.reconcile(state,Map.of(reset.id(),reset)));assertFalse(state.has("activeTrip"));assertEquals("1100",state.getJSONArray("retiredTrips").getJSONObject(0).getString("endOdometer"));
 }
 @Test public void freshStartRetryDoesNotResetButAdminChangeInvalidatesPendingStart()throws Exception{
  Booking old=row("New",null),same=row("New",null);old.json.put("updatedAt","2026-11-10T10:00:00");same.json.put("updatedAt","2026-11-10T10:00:00");assertFalse(TripAttemptRules.replaced(old,same,"STARTING"));same.json.put("updatedAt","2026-11-10T11:00:00");assertTrue(TripAttemptRules.replaced(old,same,"STARTING"));
 }
 @Test public void restartOnAnotherDeviceCannotReuseOldStopOrFareReview()throws Exception{assertTrue(TripAttemptRules.replaced(row("InProgress","2026-11-10T10:00:00Z"),row("InProgress","2026-11-10T11:00:00Z"),"REVIEW"));}
 @Test public void equivalentUtcTimestampFormatsKeepTheSameAttempt()throws Exception{assertFalse(TripAttemptRules.replaced(row("InProgress","2026-11-10T10:00:00Z"),row("InProgress","2026-11-10T10:00:00+00:00"),"RUNNING"));}
 @Test public void parkedOldDraftIsNotRestoredForANewAttempt()throws Exception{
  Booking old=row("Payment-due","2026-11-10T10:00:00Z"),reset=row("New",null);JSONObject draft=new JSONObject().put("booking",old.json).put("phase","REVIEW").put("paymentDraft","Old notes");JSONObject state=new JSONObject().put("bookingTripDrafts",new JSONObject().put("9000000001:784",draft));
  assertTrue(TripWorkState.activate(state,"9000000001",reset,List.of(reset)));assertFalse(state.has("activeTrip"));assertFalse(state.getJSONObject("bookingTripDrafts").has("9000000001:784"));
 }
 @Test public void totalKilometresUseSavedBookingAllowanceWithoutInventingMissingDistance()throws Exception{
  Booking booking=row("New",null);assertNull(booking.bookedKilometers());booking.json.put("bookedKilometers",105);assertEquals(105,booking.bookedKilometers(),0);booking.json.put("bookedKilometers",0);assertNull(booking.bookedKilometers());booking.json.remove("bookedKilometers");booking.json.put("totalKilometer",150);assertEquals(150,booking.bookedKilometers(),0);
 }
}
