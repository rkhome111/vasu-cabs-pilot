package com.vasucabs.driver.app;

import org.json.JSONObject;
import java.time.LocalDateTime;

public final class Booking {
    public final JSONObject json;
    public Booking(JSONObject json) { this.json = json; }
    public String id() { return json.optString("id"); }
    public String status() { return json.optString("status", "New"); }
    public JSONObject car() { JSONObject car = json.optJSONObject("vehicle"); return car == null ? new JSONObject() : car; }
    public LocalDateTime start() { return LocalDateTime.parse(json.optString("startTime")); }
    public LocalDateTime end() { return LocalDateTime.parse(json.optString("endTime")); }
    public Double bookedKilometers() {
        double km=json.optDouble("bookedKilometers",json.optDouble("totalKilometer",Double.NaN));
        return Double.isFinite(km) && km>0 && km<=1000000?km:null;
    }
    public int amount() { return (int) Math.round(json.optDouble("bookingAmount",0)); }
    public String requestedType() { return json.optString("type",car().optString("type")); }
    public String route() { return json.optString("from") + " → " + json.optString("to"); }
    public String vehicleId() { return car().optString("id"); }
}
