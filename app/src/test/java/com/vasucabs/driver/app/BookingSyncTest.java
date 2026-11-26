package com.vasucabs.driver.app;

import org.json.*;
import org.junit.Test;
import java.io.IOException;
import java.util.*;
import static org.junit.Assert.*;

public class BookingSyncTest {
    private static final String PHONE="9000000001";
    private Booking row() throws Exception {return new Booking(ApiClientTest.booking(784,ApiClientTest.car(1,PHONE)).put("status","InProgress"));}
    private JSONObject state(Booking row) throws Exception {
        return new JSONObject().put("activeTrip",new JSONObject().put("booking",row.json).put("phone",PHONE)
            .put("phase","RUNNING").put("rawKm",25.4).put("startOdometer","1000").put("paymentDraft","Cash collected"));
    }
    @Test public void deletedTripIsRetiredWithDistanceAndPaymentDraftIntact() throws Exception {
        Booking row=row();JSONObject state=state(row);Map<String,Booking> checked=new HashMap<>();checked.put(row.id(),null);
        assertTrue(BookingSync.reconcile(state,checked));assertFalse(state.has("activeTrip"));
        JSONObject saved=state.getJSONArray("retiredTrips").getJSONObject(0);
        assertEquals(25.4,saved.getDouble("rawKm"),0);assertEquals("Cash collected",saved.getString("paymentDraft"));
        DriverSessionState.restoreTrip(state,PHONE);assertFalse(state.has("activeTrip"));
    }
    @Test public void routeFareScheduleAndNotesAreUpdatedWithoutResettingMeter() throws Exception {
        Booking old=row();JSONObject state=state(old);
        Booking edited=new Booking(new JSONObject(old.json.toString()).put("from","New pickup").put("bookingAmount",2400)
            .put("startTime","2026-11-11T10:00:00").put("comment","Updated office note"));
        assertFalse(BookingSync.reconcile(state,Map.of(old.id(),edited)));
        JSONObject trip=state.getJSONObject("activeTrip");assertEquals(25.4,trip.getDouble("rawKm"),0);
        assertEquals("1000",trip.getString("startOdometer"));assertEquals("New pickup",trip.getJSONObject("booking").getString("from"));
        assertEquals(2400,trip.getJSONObject("booking").getInt("bookingAmount"));
    }
    @Test public void completedCancelledAndResetBookingsReleaseActiveTrip() throws Exception {
        for(String status:List.of("Completed","Cancelled","New")){
            Booking old=row();JSONObject state=state(old);Booking changed=new Booking(new JSONObject(old.json.toString()).put("status",status));
            assertTrue(BookingSync.reconcile(state,Map.of(old.id(),changed)));assertFalse(state.has("activeTrip"));
        }
    }
    @Test public void changingCarEvenForSameDriverRetiresOldCarsMeter() throws Exception {
        Booking old=row();JSONObject state=state(old);
        Booking changed=new Booking(new JSONObject(old.json.toString()).put("vehicle",ApiClientTest.car(2,PHONE)));
        assertTrue(BookingSync.reconcile(state,Map.of(old.id(),changed)));assertFalse(state.has("activeTrip"));
    }
    @Test public void remoteStopMovesMeterToReview() throws Exception {
        Booking old=row();JSONObject state=state(old);
        Booking changed=new Booking(new JSONObject(old.json.toString()).put("tripDetails",new JSONObject().put("stoppedAt","2026-11-10T10:00:00Z")));
        assertTrue(BookingSync.reconcile(state,Map.of(old.id(),changed)));
        assertEquals("REVIEW",state.getJSONObject("activeTrip").getString("phase"));
    }
    @Test public void activeOutsideFilterIsFetchedDirectlyAndOnlyOnce() throws Exception {
        Booking old=row();ApiClientTest.Fake api=new ApiClientTest.Fake(){
            @Override public Object request(String method,String path,JSONObject body)throws Exception {
                if(method.equals("GET")){requests.add(method+" "+path);return old.json;}return super.request(method,path,body);
            }
        };
        api.bookings=new JSONArray();
        var snapshot=BookingSync.fetch(api,PHONE,TripRules.today(),TripRules.today(),old,old);
        assertEquals(1,snapshot.dashboard().bookings().size());assertEquals("784",snapshot.dashboard().bookings().get(0).id());
        assertEquals(1,api.requests.stream().filter(s->s.startsWith("GET ")).count());
    }
    @Test public void assignmentLossRemovesEvenAStaleSearchResult() throws Exception {
        Booking old=row();ApiClientTest.Fake api=new ApiClientTest.Fake(){
            @Override public Object request(String method,String path,JSONObject body)throws Exception {
                if(method.equals("GET"))throw new ApiClient.BookingNotAssigned("Removed");return super.request(method,path,body);
            }
        };
        api.bookings=new JSONArray().put(old.json);
        var snapshot=BookingSync.fetch(api,PHONE,TripRules.today(),TripRules.today(),old,null);
        assertTrue(snapshot.dashboard().bookings().isEmpty());assertTrue(snapshot.checked().containsKey("784"));assertNull(snapshot.checked().get("784"));
    }
    @Test public void connectionFailureDoesNotBecomeADeletion() throws Exception {
        Booking old=row();JSONObject state=state(old);String before=state.toString();
        ApiClientTest.Fake api=new ApiClientTest.Fake(){
            @Override public Object request(String method,String path,JSONObject body)throws Exception {
                if(method.equals("GET"))throw new IOException("Network unavailable");return super.request(method,path,body);
            }
        };
        assertThrows(IOException.class,()->BookingSync.fetch(api,PHONE,TripRules.today(),TripRules.today(),old,null));
        assertEquals(before,state.toString());
    }
    @Test public void changedDriverPhoneRemovesTripEvenIfItRemainsInSearch() throws Exception {
        Booking old=row();ApiClientTest.Fake api=new ApiClientTest.Fake(){
            @Override public Object request(String method,String path,JSONObject body)throws Exception {
                if(method.equals("GET"))return new JSONObject(old.json.toString()).put("vehicle",ApiClientTest.car(1,"9000000099"));
                return super.request(method,path,body);
            }
        };
        api.bookings=new JSONArray().put(old.json);
        var snapshot=BookingSync.fetch(api,PHONE,TripRules.today(),TripRules.today(),old,null);
        assertTrue(snapshot.dashboard().bookings().isEmpty());
        JSONObject state=state(old);assertTrue(BookingSync.reconcile(state,snapshot.checked()));assertFalse(state.has("activeTrip"));
    }
}
