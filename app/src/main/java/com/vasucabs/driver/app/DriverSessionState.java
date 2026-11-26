package com.vasucabs.driver.app;

import org.json.JSONObject;

/** Logout clears authentication while keeping unfinished trip data private to its driver. */
final class DriverSessionState {
    private DriverSessionState() {}
    static void signOut(JSONObject state) {
        JSONObject trip=state.optJSONObject("activeTrip");
        if(trip!=null){
            String phone=TripRules.phone(trip.optString("phone"));
            if(!phone.isEmpty()){
                JSONObject drafts=state.optJSONObject("driverTripDrafts");if(drafts==null)drafts=new JSONObject();
                SecureStore.put(trip,"gpsGap",true);SecureStore.put(trip,"hasFix",false);
                SecureStore.put(trip,"gpsMessage","Tracking paused after sign-out. Verify the odometer when completing the trip.");
                SecureStore.put(drafts,phone,trip);SecureStore.put(state,"driverTripDrafts",drafts);state.remove("activeTrip");
            }
        }
        state.remove("session");state.remove("cars");state.remove("bookings");state.remove("lastLocationReport");
    }
    static void restoreTrip(JSONObject state,String phone) {
        JSONObject drafts=state.optJSONObject("driverTripDrafts");
        if(state.optJSONObject("activeTrip")!=null || drafts==null)return;
        JSONObject trip=drafts.optJSONObject(TripRules.phone(phone));
        if(trip!=null){SecureStore.put(state,"activeTrip",trip);drafts.remove(TripRules.phone(phone));}
    }
}
