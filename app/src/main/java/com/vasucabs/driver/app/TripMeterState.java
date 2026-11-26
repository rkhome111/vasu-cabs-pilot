package com.vasucabs.driver.app;

import org.json.JSONObject;
import java.time.Instant;

/** Accepted coordinates and their monotonic timestamps always advance together. */
final class TripMeterState {
    static void resume(JSONObject trip,long elapsed,long wallTime) {
        long anchor=trip.optLong("elapsed",-1),observed=trip.optLong("anchorObservedAt",0);
        if(trip.optBoolean("hasFix") && (anchor<0 || anchor>elapsed || observed<=0
                || Math.abs((wallTime-observed)-(elapsed-anchor))>60000)) {
            SecureStore.put(trip,"hasFix",false);SecureStore.put(trip,"gpsGap",true);
        }
    }
    static TripRules.Segment record(JSONObject trip,JSONObject point,long elapsedNow,long wallNow) {
        long observed;
        try {observed=Instant.parse(point.optString("observedAt")).toEpochMilli();}
        catch(Exception ex){SecureStore.put(trip,"gpsGap",true);return new TripRules.Segment(0,false,true);}
        long age=wallNow-observed;
        if(age< -1000 || age>30000)return new TripRules.Segment(0,false,false);
        long elapsed=point.optLong("elapsedRealtimeMillis",elapsedNow-Math.max(0,age));
        if(elapsed<0 || elapsed>elapsedNow+1000)return new TripRules.Segment(0,false,false);
        resume(trip,elapsedNow,wallNow);
        TripRules.Fix next=new TripRules.Fix(point.optDouble("latitude",Double.NaN),point.optDouble("longitude",Double.NaN),point.optDouble("accuracyMeters",Double.NaN),elapsed);
        TripRules.Fix last=trip.optBoolean("hasFix")?new TripRules.Fix(trip.optDouble("lat"),trip.optDouble("lon"),trip.optDouble("accuracy"),trip.optLong("elapsed")):null;
        if(last!=null && elapsed<=trip.optLong("lastSampleElapsed",last.elapsedMs()))return new TripRules.Segment(0,false,false);
        TripRules.Segment segment=TripRules.segment(last,next,trip.optLong("lastSampleElapsed",last==null?0:last.elapsedMs()));
        boolean valid=Double.isFinite(next.lat()) && Math.abs(next.lat())<=90 && Double.isFinite(next.lon()) && Math.abs(next.lon())<=180
            && Double.isFinite(next.accuracy()) && next.accuracy()>=0 && next.accuracy()<=40;
        if(!valid){SecureStore.put(trip,"gpsGap",true);return segment;}
        if(segment.gap())SecureStore.put(trip,"gpsGap",true);
        if(segment.accept()) {
            SecureStore.put(trip,"rawKm",trip.optDouble("rawKm",0)+segment.metres()/1000);
            SecureStore.put(trip,"lat",next.lat());SecureStore.put(trip,"lon",next.lon());SecureStore.put(trip,"accuracy",next.accuracy());
            SecureStore.put(trip,"elapsed",elapsed);SecureStore.put(trip,"anchorObservedAt",observed);SecureStore.put(trip,"hasFix",true);
        }
        if(segment.accept() || !segment.gap())SecureStore.put(trip,"lastSampleElapsed",elapsed);
        SecureStore.put(trip,"lastFixAt",point.optString("observedAt"));
        return segment;
    }
    static double confirmedKilometres(JSONObject trip) {
        String start=trip.optString("startOdometer",""),end=trip.optString("endOdometer","");
        if(!start.isBlank() && !end.isBlank())return BookingUiRules.driven(start,end);
        double km=trip.optDouble("verifiedKm",trip.optDouble("rawKm",0));
        if(!Double.isFinite(km) || km<0 || km>100000)throw new IllegalArgumentException("Check the saved trip distance.");
        return km;
    }
}
