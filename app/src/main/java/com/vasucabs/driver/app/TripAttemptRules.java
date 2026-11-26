package com.vasucabs.driver.app;
import org.json.*;

/** A reset/restart of the same booking must not reuse an earlier meter or stop outbox. */
final class TripAttemptRules {
    private TripAttemptRules() {}
    static boolean replaced(Booking previous,Booking current,String phase){
        if(BookingUiRules.startVisible(current.status())){
            if(!"STARTING".equals(phase) || !BookingUiRules.startVisible(previous.status()))return true;
            JSONObject prior=previous.json.optJSONObject("tripDetails");
            if(prior!=null && (!prior.isNull("startedAt") || !prior.isNull("stoppedAt")))return true;
            String oldVersion=previous.json.optString("updatedAt",""),newVersion=current.json.optString("updatedAt","");
            return !oldVersion.isEmpty() && !newVersion.isEmpty() && !oldVersion.equals(newVersion);
        }
        JSONObject old=previous.json.optJSONObject("tripDetails"),fresh=current.json.optJSONObject("tripDetails");
        String oldStart=old==null?"":old.optString("startedAt",""),newStart=fresh==null?"":fresh.optString("startedAt","");
        if(oldStart.isEmpty() || newStart.isEmpty())return false;
        try{return !java.time.Instant.parse(oldStart).equals(java.time.Instant.parse(newStart));}
        catch(java.time.format.DateTimeParseException invalid){return !oldStart.equals(newStart);}
    }
    static void archive(JSONObject state,JSONObject trip,String reason){
        SecureStore.put(trip,"retiredReason",reason);SecureStore.put(trip,"retiredAt",TripRules.now());SecureStore.put(trip,"hasFix",false);
        JSONArray old=state.optJSONArray("retiredTrips"),saved=new JSONArray();saved.put(trip);
        if(old!=null)for(int i=0;i<Math.min(99,old.length());i++)saved.put(old.opt(i));SecureStore.put(state,"retiredTrips",saved);
    }
}
