package com.vasucabs.driver.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;

/** Driver availability sharing is independent of the trip kilometre counter. */
public final class DriverLocationService extends Service implements LocationListener {
    static final String CHANNEL="driver-location-sharing";
    private static final int NOTIFICATION_ID=12;
    public static volatile boolean sharing;
    private LocationManager manager;
    private SecureStore store;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable bookingCheck=new Runnable(){@Override public void run(){
        if(sharing)BookingPoller.poll(DriverLocationService.this);
        handler.postDelayed(this,NewBookingRules.INTERVAL_MILLIS);
    }};

    // Call from the visible activity after consent and Android location permission.
    static void start(Context context) {
        if(sharing || !LocationReportPolicy.sharingAllowed(new SecureStore(context).read())
                || context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return;
        try {context.startForegroundService(new Intent(context,DriverLocationService.class));}
        catch(SecurityException|IllegalStateException ignored) { /* Opening the app retries if Android restricted a background start. */ }
    }
    static void stop(Context context) {context.stopService(new Intent(context,DriverLocationService.class));}
    @Override public void onCreate() {
        super.onCreate();store=new SecureStore(this);manager=getSystemService(LocationManager.class);
        createChannel(this);
    }
    static void createChannel(Context context){
        NotificationChannel channel=new NotificationChannel(CHANNEL,AppLanguage.text(context,R.string.location_channel),NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(AppLanguage.text(context,R.string.location_channel_description));
        channel.setSound(null,null);channel.enableVibration(false);channel.enableLights(false);channel.setShowBadge(false);
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        Notification notification=notification(this);
        try {
            if(Build.VERSION.SDK_INT>=29)startForeground(NOTIFICATION_ID,notification,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(NOTIFICATION_ID,notification);
            if(!LocationReportPolicy.sharingAllowed(store.read())
                    || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){stopSharing();return START_NOT_STICKY;}
            manager.removeUpdates(this);
            // A foreground location service continues receiving fixes after the activity is minimized.
            // The shared upload throttle prevents duplicate reports from this service and the trip meter.
            boolean subscribed=false;
            for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER}) {
                if(!manager.getAllProviders().contains(provider))continue;
                manager.requestLocationUpdates(provider,LocationReportPolicy.INTERVAL_MILLIS,0,this,Looper.getMainLooper());subscribed=true;
                if(manager.isProviderEnabled(provider)) {
                    Location last=manager.getLastKnownLocation(provider);
                    if(DriverGps.usable(last))DriverGps.report(this,last);
                }
            }
            if(!subscribed){stopSharing();return START_NOT_STICKY;}
            sharing=true;handler.removeCallbacks(bookingCheck);handler.postDelayed(bookingCheck,NewBookingRules.INTERVAL_MILLIS);return START_STICKY;
        } catch(Exception ex) {stopSharing();return START_NOT_STICKY;}
    }
    static void refreshLanguage(Context context){if(sharing)context.getSystemService(NotificationManager.class).notify(NOTIFICATION_ID,notification(context));}
    private static Notification notification(Context context){
        Intent open=new Intent(context,MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending=PendingIntent.getActivity(context,12,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder=new Notification.Builder(context,CHANNEL).setSmallIcon(R.drawable.ic_trip_notification)
            .setContentTitle(AppLanguage.text(context,R.string.location_notification_title))
            .setContentText(AppLanguage.text(context,R.string.location_notification_body))
            .setContentIntent(pending).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE).setVisibility(Notification.VISIBILITY_PRIVATE);
        if(Build.VERSION.SDK_INT>=31)builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return builder.build();
    }
    @Override public void onLocationChanged(Location location) {
        try {
            if(!LocationReportPolicy.sharingAllowed(store.read())){stopSharing();return;}
            DriverGps.report(this,location);
        } catch(Exception ex) {stopSharing();}
    }
    private void stopSharing(){sharing=false;manager.removeUpdates(this);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    @Override public void onProviderEnabled(String provider) {}
    @Override public void onProviderDisabled(String provider) {}
    @Override public void onStatusChanged(String provider,int status,Bundle extras) {}
    @Override public void onDestroy(){sharing=false;handler.removeCallbacks(bookingCheck);if(manager!=null)manager.removeUpdates(this);super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
