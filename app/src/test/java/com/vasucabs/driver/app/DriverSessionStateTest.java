package com.vasucabs.driver.app;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class DriverSessionStateTest {
    @Test public void logoutClearsLoginAndCachesButPreservesAnUnfinishedTripForItsDriver()throws Exception {
        var trip=new JSONObject().put("phone","9000000001").put("phase","RUNNING").put("rawKm",12.5).put("startOdometer","10234").put("hasFix",true);
        var state=new JSONObject().put("session",new JSONObject().put("phone","9000000001")).put("cars",new JSONArray()).put("bookings",new JSONArray()).put("activeTrip",trip).put("lastLocationReport",new JSONObject());
        DriverSessionState.signOut(state);
        for(String key:new String[]{"session","cars","bookings","activeTrip","lastLocationReport"})assertFalse(state.has(key));
        JSONObject saved=state.getJSONObject("driverTripDrafts").getJSONObject("9000000001");
        assertEquals(12.5,saved.getDouble("rawKm"),0);assertEquals("10234",saved.getString("startOdometer"));assertFalse(saved.getBoolean("hasFix"));assertTrue(saved.getBoolean("gpsGap"));
        DriverSessionState.restoreTrip(state,"9000000002");assertFalse(state.has("activeTrip"));
        DriverSessionState.restoreTrip(state,"9000000001");assertEquals(12.5,state.getJSONObject("activeTrip").getDouble("rawKm"),0);
        assertFalse(state.getJSONObject("driverTripDrafts").has("9000000001"));
    }
    @Test public void logoutWithoutATripIsIdempotentAndDoesNotDeletePreferencesOrReceipts()throws Exception {
        var state=new JSONObject().put("locationDisclosureAccepted",true).put("tripReceipts",new JSONArray().put(new JSONObject().put("id",1)));
        DriverSessionState.signOut(state);DriverSessionState.signOut(state);
        assertTrue(state.getBoolean("locationDisclosureAccepted"));assertEquals(1,state.getJSONArray("tripReceipts").length());assertFalse(state.has("driverTripDrafts"));
    }
    @Test public void languageDefaultsToEnglishAndSupportsOnlyEnglishOrHindi(){
        assertEquals("en",AppLanguage.normalize(null));assertEquals("en",AppLanguage.normalize("fr"));assertEquals("en",AppLanguage.normalize("en"));assertEquals("hi",AppLanguage.normalize("hi"));
    }
}
