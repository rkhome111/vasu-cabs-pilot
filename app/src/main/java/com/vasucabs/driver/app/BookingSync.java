package com.vasucabs.driver.app;

import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A filtered list cannot establish whether a saved trip was deleted or reassigned. */
final class BookingSync {
    record Snapshot(ApiClient.Dashboard dashboard, Map<String,Booking> checked) {}

    static Snapshot fetch(ApiClient api,String phone,LocalDate from,LocalDate to,Booking active,Booking selected) throws Exception {
        ApiClient.Dashboard dashboard=api.dashboard(phone,from,to);
        Map<String,Booking> checked=new LinkedHashMap<>();
        for(Booking known:new Booking[]{active,selected}) {
            if(known==null || checked.containsKey(known.id()))continue;
            try { checked.put(known.id(),api.fresh(known,phone)); }
            catch(ApiClient.BookingNotAssigned ex) { checked.put(known.id(),null); }
        }
        Map<String,Booking> rows=new LinkedHashMap<>();
        for(Booking row:dashboard.bookings())rows.put(row.id(),row);
        checked.forEach((id,row)->{if(row==null)rows.remove(id);else rows.put(id,row);});
        return new Snapshot(new ApiClient.Dashboard(dashboard.cars(),List.copyOf(rows.values())),checked);
    }

    /** Retire local work without letting it resurrect a server-removed trip. */
    static boolean reconcile(JSONObject state,Map<String,Booking> checked) {
        JSONObject trip=state.optJSONObject("activeTrip");
        if(trip==null)return false;
        Booking previous=new Booking(trip.optJSONObject("booking"));
        if(!checked.containsKey(previous.id()))return false;
        Booking current=checked.get(previous.id());
        boolean retire=current==null || !previous.vehicleId().equals(current.vehicleId())
            || TripRules.terminal(current.status())
            || TripAttemptRules.replaced(previous,current,trip.optString("phase"));
        if(retire){
            TripAttemptRules.archive(state,trip,current==null?"Booking removed or reassigned by office":"Booking changed or reset by office");
            state.remove("activeTrip");
            return true;
        }
        SecureStore.put(trip,"booking",current.json);
        JSONObject details=current.json.optJSONObject("tripDetails");
        if(details!=null && !details.isNull("stoppedAt")){
            SecureStore.put(trip,"phase","REVIEW");
            SecureStore.put(trip,"endedAt",java.time.Instant.parse(details.optString("stoppedAt")).atZone(TripRules.ZONE).toLocalDateTime().format(TripRules.API_TIME));
            return true;
        }
        if("Payment-due".equalsIgnoreCase(current.status())){
            SecureStore.put(trip,"phase","REVIEW");return true;
        }
        return false;
    }
}
