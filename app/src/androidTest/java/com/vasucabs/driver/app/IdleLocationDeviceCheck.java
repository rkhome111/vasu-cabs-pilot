package com.vasucabs.driver.app;

import android.app.*;
import android.content.*;
import android.os.*;
import org.json.*;

/** Run only with the isolated .locationcheck debug ID and localhost mock API. */
final class IdleLocationDeviceCheck {
    static void run(Instrumentation test) {
        Context context=test.getTargetContext();Bundle result=new Bundle();Activity activity=null;
        if(!context.getPackageName().endsWith(".locationcheck") || !BuildConfig.API_ROOT.equals("http://10.0.2.2:18090")){
            result.putString("stream","FAIL: idle location check requires isolated test package and localhost mock API.\n");test.finish(Activity.RESULT_CANCELED,result);return;
        }
        SecureStore store=new SecureStore(context);
        try {
            JSONObject car=new JSONObject().put("id",1).put("registrationNo","LOCATION-CHECK").put("driverName","Location check").put("driverContactNo","9000000001");
            store.write(new JSONObject().put("session",new JSONObject().put("phone","9000000001").put("demo",false))
                .put("cars",new JSONArray().put(car)).put("bookings",new JSONArray()).put("locationDisclosureAccepted",true)
                .put("idleLocationDisclosureAccepted",true).put("reminderSetupShown",true));
            activity=test.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor(()->DriverLocationService.sharing,15000,"The idle location service did not start.");
            if(store.read().has("activeTrip") || TripLocationService.tracking)throw new AssertionError("The check must have no active trip.");
            waitFor(()->{
                for(var notification:context.getSystemService(NotificationManager.class).getActiveNotifications())
                    if(notification.getId()==12 && (notification.getNotification().flags&Notification.FLAG_FOREGROUND_SERVICE)!=0)return true;
                return false;
            },15000,"Ongoing location-sharing notification missing.");
            for(var entry:context.getSystemService(NotificationManager.class).getActiveNotifications())if(entry.getId()==12){
                Notification notification=entry.getNotification();
                if((notification.flags&Notification.FLAG_ONLY_ALERT_ONCE)==0 || notification.extras.getBoolean(Notification.EXTRA_SHOW_WHEN,true))throw new AssertionError("Location notification must not re-alert or show a timestamp.");
            }
            if(context.getSystemService(NotificationManager.class).getNotificationChannel(DriverLocationService.CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_LOW)throw new AssertionError("Location channel must default to silent LOW importance.");
            try(var descriptor=test.getUiAutomation().executeShellCommand("input keyevent KEYCODE_HOME")){}
            SystemClock.sleep(1000);
            if(!DriverLocationService.sharing)throw new AssertionError("Minimizing stopped idle location sharing.");
            // The host injects emulator GPS fixes; uploads go only to its local mock server.
            waitFor(()->store.read().optJSONObject("lastLocationReport")!=null,25000,"No idle GPS upload was acknowledged after minimizing.");
            long sentAt=store.read().getJSONObject("lastLocationReport").getLong("sentAt");SystemClock.sleep(3000);
            if(sentAt!=store.read().getJSONObject("lastLocationReport").getLong("sentAt"))throw new AssertionError("Repeated fix bypassed ten-minute upload throttle.");
            store.update(state->state.remove("session"));DriverLocationService.stop(context);
            waitFor(()->!DriverLocationService.sharing,5000,"Sign-out did not stop sharing.");
            result.putString("stream","PASS: no active trip; location foreground service and quiet/no-timestamp notification; GPS upload while minimized; repeated fixes throttled; sign-out stops sharing. Mock server only.\n");
            test.finish(Activity.RESULT_OK,result);
        } catch(Throwable ex){result.putString("stream","FAIL: "+ex+"\n");test.finish(Activity.RESULT_CANCELED,result);}
        finally {
            DriverLocationService.stop(context);context.stopService(new Intent(context,TripLocationService.class));TripReminderRefreshService.cancel(context);
            if(activity!=null){Activity finish=activity;test.runOnMainSync(finish::finish);}store.write(new JSONObject());
        }
    }
    private static void waitFor(java.util.function.BooleanSupplier condition,long timeout,String error){long end=SystemClock.elapsedRealtime()+timeout;while(!condition.getAsBoolean() && SystemClock.elapsedRealtime()<end)SystemClock.sleep(100);if(!condition.getAsBoolean())throw new AssertionError(error);}
}
