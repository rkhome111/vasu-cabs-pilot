package com.vasucabs.driver.app;
import org.junit.Test;
import static org.junit.Assert.*;

public class LocationReportPolicyTest {
    @Test public void initialFixReportsImmediatelyAndTheNextWaitsTenMinutes(){
        long now=1_800_000_000_000L;
        assertTrue(LocationReportPolicy.due(0,now));
        assertFalse(LocationReportPolicy.due(now,now+599999));
        assertTrue(LocationReportPolicy.due(now,now+600000));
    }
    @Test public void restoringTheSavedTimestampDoesNotUploadAgainOnAppRestart(){
        long saved=1_800_000_000_000L;
        assertFalse(LocationReportPolicy.due(saved,saved+300000));
        assertTrue(LocationReportPolicy.due(saved,saved+1200000));
    }
    @Test public void clockCorrectionDoesNotBlockReportingIndefinitely(){
        assertTrue(LocationReportPolicy.due(10000000,9999999));
    }
    @Test public void idleSharingRequiresExplicitNewConsentAndALiveRegisteredSession()throws Exception {
        var state=new org.json.JSONObject().put("locationDisclosureAccepted",true)
            .put("session",new org.json.JSONObject().put("phone","9000000001").put("demo",false));
        assertFalse(LocationReportPolicy.sharingAllowed(state)); // Old trip-only consent is insufficient.
        state.put("idleLocationDisclosureAccepted",true);assertTrue(LocationReportPolicy.sharingAllowed(state));
        assertFalse(state.has("activeTrip")); // An active trip is not required.
        state.getJSONObject("session").put("demo",true);assertFalse(LocationReportPolicy.sharingAllowed(state));
        state.getJSONObject("session").put("demo",false).put("phone","invalid");assertFalse(LocationReportPolicy.sharingAllowed(state));
        state.remove("session");assertFalse(LocationReportPolicy.sharingAllowed(state));
    }

}
