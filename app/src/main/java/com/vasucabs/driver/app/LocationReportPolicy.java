package com.vasucabs.driver.app;

import org.json.JSONObject;

/** Shared by foreground GPS callbacks; meter sampling is independent of upload frequency. */
final class LocationReportPolicy {
    static final long INTERVAL_MILLIS=10 * 60 * 1000L;
    private LocationReportPolicy() {}
    static boolean sharingAllowed(JSONObject state) {
        JSONObject session=state.optJSONObject("session");
        return state.optBoolean("locationDisclosureAccepted") && state.optBoolean("idleLocationDisclosureAccepted")
            && session!=null && !session.optBoolean("demo") && !TripRules.phone(session.optString("phone")).isEmpty();
    }
    static boolean due(long lastSuccessMillis,long nowMillis) {
        return lastSuccessMillis<=0 || nowMillis<lastSuccessMillis || nowMillis-lastSuccessMillis>=INTERVAL_MILLIS;
    }
}
