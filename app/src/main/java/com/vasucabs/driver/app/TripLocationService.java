package com.vasucabs.driver.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import org.json.JSONObject;

public final class TripLocationService extends Service implements LocationListener {
    public static final String CHANGED="com.vasucabs.driver.app.TRIP_CHANGED";
    public static volatile boolean tracking;
    private LocationManager manager;
    private SecureStore store;
    @Override public void onCreate() {
        super.onCreate(); store=new SecureStore(this); manager=(LocationManager)getSystemService(LOCATION_SERVICE);
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("trip-meter",AppLanguage.text(this,R.string.meter_channel),NotificationManager.IMPORTANCE_LOW));
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        try {
            JSONObject trip=store.read().optJSONObject("activeTrip");
            if(trip==null || !"RUNNING".equals(trip.optString("phase"))) { stopSelf(); return START_NOT_STICKY; }
            if(!store.read().optBoolean("locationDisclosureAccepted"))throw new SecurityException("Open the app and accept the location disclosure to use the trip meter.");
            Notification notification=notification(this,trip);
            if(Build.VERSION.SDK_INT>=29) startForeground(11,notification,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION); else startForeground(11,notification);
            if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) throw new SecurityException("Precise location permission is missing.");
            manager.removeUpdates(this);
            if(!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) throw new IllegalStateException("GPS is turned off.");
            store.update(state->{ JSONObject active=state.optJSONObject("activeTrip"); if(active!=null) {TripMeterState.resume(active,SystemClock.elapsedRealtime(),System.currentTimeMillis());if(intent==null)SecureStore.put(active,"gpsGap",true);SecureStore.put(active,"gpsMessage","Waiting for a GPS fix");} });
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,2000,0,this,Looper.getMainLooper());
            tracking=true;
            return START_STICKY;
        } catch(Exception ex) {
            tracking=false;
            recordError(ex.getMessage()); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY;
        }
    }
    static void refreshLanguage(Context context){JSONObject trip=new SecureStore(context).read().optJSONObject("activeTrip");if(tracking && trip!=null)context.getSystemService(NotificationManager.class).notify(11,notification(context,trip));}
    private static Notification notification(Context context,JSONObject trip){
            Intent open=new Intent(context,MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pending=PendingIntent.getActivity(context,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            return new Notification.Builder(context,"trip-meter").setSmallIcon(com.vasucabs.driver.app.R.drawable.ic_trip_notification)
                    .setContentTitle(AppLanguage.text(context,R.string.meter_notification_title)).setContentText(AppLanguage.text(context,R.string.meter_notification_body,trip.optJSONObject("booking").optString("id")))
                    .setContentIntent(pending).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
    }
    @Override public void onLocationChanged(Location location) {
        if(!DriverGps.usable(location))return;
        try {
            store.update(state->{
                JSONObject trip=state.optJSONObject("activeTrip");
                if(trip==null || !"RUNNING".equals(trip.optString("phase"))) return;
                JSONObject point;
                try {point=DriverGps.point(location);}catch(Exception ex){throw new IllegalArgumentException(ex);}
                TripRules.Segment segment=TripMeterState.record(trip,point,SystemClock.elapsedRealtime(),System.currentTimeMillis());
                SecureStore.put(trip,"gpsMessage",location.getAccuracy()>40?"Weak GPS · check the odometer at trip close":segment.gap()?"GPS interrupted · confirm the odometer at trip close":"GPS connected · "+Math.round(location.getAccuracy())+" m accuracy");
            });
            DriverGps.report(this,location);
            sendBroadcast(new Intent(CHANGED).setPackage(getPackageName()));
        } catch(Exception ex) { recordError("GPS progress could not be saved. Please use the odometer."); manager.removeUpdates(this); tracking=false; }
    }
    private void recordError(String message) {
        try { store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");if(trip!=null) {SecureStore.put(trip,"gpsGap",true);SecureStore.put(trip,"gpsMessage",message==null?"GPS interrupted":message);} }); }
        catch(Exception ignored) { /* Never replace an unreadable trip with an empty state. */ }
        sendBroadcast(new Intent(CHANGED).setPackage(getPackageName()));
    }
    @Override public void onProviderDisabled(String provider) { recordError("GPS is off. Turn it on or confirm odometer distance at close."); }
    @Override public void onProviderEnabled(String provider) {}
    @Override public void onStatusChanged(String provider,int status,Bundle extras) {}
    @Override public void onDestroy() { tracking=false; if(manager!=null)manager.removeUpdates(this);super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
