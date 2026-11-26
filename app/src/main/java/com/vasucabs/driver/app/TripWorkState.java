package com.vasucabs.driver.app;

import org.json.JSONObject;
import java.util.List;

/** Payment drafts do not occupy the running trip's meter slot. */
final class TripWorkState {
    private TripWorkState() {}
    static boolean otherInProgress(Booking selected,List<Booking> bookings,JSONObject active){
        for(Booking row:bookings)if(!selected.id().equals(row.id()) && BookingUiRules.endVisible(row.status()))return true;
        if(active==null || active.optJSONObject("booking")==null)return false;
        Booking old=new Booking(active.optJSONObject("booking"));
        if(old.id().equals(selected.id()))return false;
        for(Booking latest:bookings)if(old.id().equals(latest.id()))return BookingUiRules.endVisible(latest.status());
        return BookingUiRules.endVisible(old.status());
    }
    static boolean activate(JSONObject state,String phone,Booking selected,List<Booking> bookings){
        JSONObject active=state.optJSONObject("activeTrip");
        if(otherInProgress(selected,bookings,active))return false;
        if(active!=null && selected.id().equals(active.optJSONObject("booking").optString("id"))){
            if(!TripAttemptRules.replaced(new Booking(active.optJSONObject("booking")),selected,active.optString("phase")))return true;
            TripAttemptRules.archive(state,active,"Booking reset by office");state.remove("activeTrip");active=null;
        }
        JSONObject drafts=state.optJSONObject("bookingTripDrafts");if(drafts==null)drafts=new JSONObject();
        if(active!=null){
            SecureStore.put(active,"hasFix",false);SecureStore.put(active,"gpsGap",true);
            SecureStore.put(drafts,active.optString("phone")+":"+active.optJSONObject("booking").optString("id"),active);
            state.remove("activeTrip");
        }
        String key=phone+":"+selected.id();JSONObject saved=drafts.optJSONObject(key);
        if(saved!=null && saved.optJSONObject("booking")!=null && TripAttemptRules.replaced(new Booking(saved.optJSONObject("booking")),selected,saved.optString("phase"))){
            TripAttemptRules.archive(state,saved,"Booking reset by office");drafts.remove(key);saved=null;
        }
        if(saved!=null && saved.optJSONObject("booking")!=null && new Booking(saved.optJSONObject("booking")).vehicleId().equals(selected.vehicleId())){
            SecureStore.put(saved,"booking",selected.json);SecureStore.put(saved,"hasFix",false);SecureStore.put(saved,"gpsGap",true);
            if(!BookingUiRules.endVisible(selected.status()))SecureStore.put(saved,"phase","REVIEW");
            SecureStore.put(state,"activeTrip",saved);drafts.remove(key);
        }
        SecureStore.put(state,"bookingTripDrafts",drafts);return true;
    }
}
