package com.vasucabs.driver.app;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import org.json.JSONObject;
import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.*;

/** Shared GPS capture and ten-minute upload throttle for location sharing and trip tracking. */
final class DriverGps {
    private static final ExecutorService NETWORK=Executors.newSingleThreadExecutor();
    private static long lastAttempt;
    private static boolean reportInFlight;
    private static String lastPhone="";
    private DriverGps() {}
    static JSONObject point(Location location) throws Exception {
        boolean simulated=(Build.VERSION.SDK_INT>=31?location.isMock():location.isFromMockProvider())
            || Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk_gphone") || Build.HARDWARE.contains("goldfish") || Build.HARDWARE.contains("ranchu");
        return new JSONObject().put("latitude",location.getLatitude()).put("longitude",location.getLongitude())
            .put("accuracyMeters",location.getAccuracy()).put("observedAt",Instant.ofEpochMilli(location.getTime()).toString()).put("simulated",simulated)
            .put("elapsedRealtimeMillis",location.getElapsedRealtimeNanos()/1000000L);
    }
    static boolean usable(Location location) {
        long age=location==null?Long.MAX_VALUE:SystemClock.elapsedRealtimeNanos()-location.getElapsedRealtimeNanos();
        return location!=null && location.hasAccuracy() && location.getAccuracy()<=100 && age>=0 && age<=30_000_000_000L;
    }
    static JSONObject capture(Context context) throws Exception {
        if(context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)
            throw new IOException("Allow precise location in Android app permissions to record the trip coordinates.");
        LocationManager manager=(LocationManager)context.getSystemService(Context.LOCATION_SERVICE);
        if(!manager.isProviderEnabled(LocationManager.GPS_PROVIDER))throw new IOException("Turn on GPS to record the trip coordinates.");
        long requestedAt=SystemClock.elapsedRealtimeNanos();
        CountDownLatch ready=new CountDownLatch(1);Location[] fix={null};
        LocationListener listener=new LocationListener(){
            @Override public void onLocationChanged(Location location){if(usable(location) && location.getElapsedRealtimeNanos()>=requestedAt){fix[0]=location;ready.countDown();}}
            @Override public void onProviderEnabled(String p){} @Override public void onProviderDisabled(String p){}
            @Override public void onStatusChanged(String p,int status,Bundle extras){}
        };
        try {manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000,0,listener,Looper.getMainLooper());
            if(manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER))manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER,1000,0,listener,Looper.getMainLooper());
            if(!ready.await(25,TimeUnit.SECONDS) || fix[0]==null)throw new IOException("Waiting for an accurate GPS fix. Move outdoors and try again.");
            return point(fix[0]);
        } finally {manager.removeUpdates(listener);}
    }
    static void report(Context context,Location location) {
        if(!usable(location))return;
        SecureStore store=new SecureStore(context);
        JSONObject state=store.read();
        if(!state.optBoolean("locationDisclosureAccepted"))return;
        JSONObject session=state.optJSONObject("session");
        if(session==null || session.optBoolean("demo"))return;
        String phone=TripRules.phone(session.optString("phone"));if(phone.isEmpty())return;
        JSONObject previous=state.optJSONObject("lastLocationReport");
        long sentAt=previous!=null && phone.equals(previous.optString("phone"))?previous.optLong("sentAt",0):0;
        if(!LocationReportPolicy.due(sentAt,System.currentTimeMillis()))return;
        synchronized(DriverGps.class) {
            long now=SystemClock.elapsedRealtime();
            if(reportInFlight || (phone.equals(lastPhone) && now-lastAttempt<60000))return;
            lastPhone=phone;lastAttempt=now;reportInFlight=true;
        }
        try {
            JSONObject point=point(location);
            point.remove("elapsedRealtimeMillis");
            NETWORK.execute(()->{try {
                JSONObject currentSession=store.read().optJSONObject("session");
                if(currentSession==null || !phone.equals(currentSession.optString("phone")))return;
                JSONObject trip=store.read().optJSONObject("activeTrip");
                if(trip!=null && phone.equals(trip.optString("phone")) && "RUNNING".equals(trip.optString("phase"))) {
                    Booking booking=new Booking(trip.getJSONObject("booking"));
                    point.put("bookingId",booking.id()).put("vehicleId",booking.vehicleId()).put("gpsKilometers",trip.optDouble("rawKm",0));
                }
                new ApiClient(BuildConfig.API_ROOT,false,store).request("PUT","/api/driver/"+phone+"/location",point);
                JSONObject sent=new JSONObject().put("phone",phone).put("sentAt",System.currentTimeMillis());
                store.update(data->SecureStore.put(data,"lastLocationReport",sent));
            } catch(Exception ignored) { /* Retry a fresh fix later; local meter is unaffected. */ }
              finally {synchronized(DriverGps.class){reportInFlight=false;}} });
        } catch(Exception ignored) {synchronized(DriverGps.class){reportInFlight=false;}}
    }
}
