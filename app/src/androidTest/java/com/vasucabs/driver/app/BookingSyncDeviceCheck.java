package com.vasucabs.driver.app;

import android.app.*;
import android.content.*;
import android.os.*;
import org.json.*;

/** Localhost fixtures only: actual two-minute background timer and Android notification. */
final class BookingSyncDeviceCheck {
    static void run(Instrumentation test){
        Context context=test.getTargetContext();Bundle result=new Bundle();
        if(!context.getPackageName().endsWith(".locationcheck") || !BuildConfig.API_ROOT.equals("http://10.0.2.2:18090")){
            result.putString("stream","FAIL: isolated package and localhost API required.\n");test.finish(Activity.RESULT_CANCELED,result);return;
        }
        SecureStore store=new SecureStore(context);
        try {
            context.getSharedPreferences("driver-settings",Context.MODE_PRIVATE).edit().clear().commit();AppLanguage.set(context,"hi");
            JSONObject car=new JSONObject().put("id",1).put("registrationNo","TEST-ONLY").put("driverName","Kanhaiya").put("driverContactNo","9000000001");
            JSONObject old=new JSONObject().put("id",784).put("vehicle",car).put("from","Removed pickup").put("to","Removed drop")
                .put("startTime",TripRules.today()+"T10:00:00").put("endTime",TripRules.today()+"T23:59:59").put("status","InProgress").put("bookingAmount",1000);
            store.write(new JSONObject().put("session",new JSONObject().put("phone","9000000001").put("demo",false))
                .put("cars",new JSONArray().put(car)).put("bookings",new JSONArray().put(old))
                .put("activeTrip",new JSONObject().put("phone","9000000001").put("booking",old).put("phase","RUNNING").put("rawKm",12.5).put("paymentDraft","Retain this draft"))
                .put("locationDisclosureAccepted",true).put("idleLocationDisclosureAccepted",true).put("reminderSetupShown",true));
            test.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor(()->!store.read().has("activeTrip") && store.read().has("bookingReceipts"),15000,"Deleted trip did not retire on app open");
            if(store.read().getJSONArray("retiredTrips").getJSONObject(0).getDouble("rawKm")!=12.5)throw new AssertionError("Saved meter lost");
            waitFor(()->DriverLocationService.sharing,10000,"Availability service missing");
            if(announcement(context)!=null)throw new AssertionError("Existing bookings must not announce");
            long started=SystemClock.elapsedRealtime();
            try(var descriptor=test.getUiAutomation().executeShellCommand("input keyevent KEYCODE_HOME")){}
            waitFor(()->!MainActivity.visible,5000,"App did not minimize");
            waitFor(()->announcement(context)!=null,155000,"No new booking announcement from two-minute background sync");
            long elapsed=SystemClock.elapsedRealtime()-started;
            if(elapsed<105000)throw new AssertionError("Background timer ran before its two-minute interval: "+elapsed);
            var notification=announcement(context);
            String text=notification.getNotification().extras.getString(Notification.EXTRA_TEXT);
            Booking received=null;for(int i=0;i<store.read().getJSONArray("bookings").length();i++){JSONObject row=store.read().getJSONArray("bookings").getJSONObject(i);if(row.optInt("id")==2)received=new Booking(row);}
            if(received==null || !NewBookingRules.message("Kanhaiya",received,true).equals(text) || !text.contains("बुकिंग नंबर 2") || !text.contains("नमस्ते"))throw new AssertionError("Wrong Hindi booking/date/route announcement: "+text);
            if(!received.start().toLocalDate().isAfter(TripRules.today().plusDays(20)))throw new AssertionError("Test requires a future booking outside today's scope");
            JSONObject state=store.read();JSONArray rows=state.getJSONArray("bookings");boolean foundNew=false,foundEdit=false;
            for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);if(row.getInt("id")==2)foundNew=true;if(row.getInt("id")==1 && row.getInt("bookingAmount")==2500)foundEdit=true;if(row.getInt("id")==784)throw new AssertionError("Deleted trip resurrected");}
            if(!foundNew || !foundEdit)throw new AssertionError("New booking or server edit missing");
            long post=notification.getPostTime(),synced=state.getLong("lastBookingSync");
            BookingPoller.poll(context);waitFor(()->store.read().optLong("lastBookingSync")>synced,10000,"Repeated sync did not finish");
            if(announcement(context).getPostTime()!=post)throw new AssertionError("Duplicate announcement");
            result.putString("stream","PASS: deleted active trip retired with readings preserved; actual two-minute background HTTP sync ("+elapsed+" ms); backend fare edit and new booking cached; Hindi greeting, driver name, booking number, date and route notification/voice dispatch for next-month pickup; repeated sync produces no duplicate. Localhost only.\n");
            test.finish(Activity.RESULT_OK,result);
        }catch(Throwable error){result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(error)+"\n");test.finish(Activity.RESULT_CANCELED,result);}
        finally {BookingAnnouncements.stop();DriverLocationService.stop(context);context.stopService(new Intent(context,TripLocationService.class));TripReminderRefreshService.cancel(context);}
    }
    private static android.service.notification.StatusBarNotification announcement(Context context){for(var n:context.getSystemService(NotificationManager.class).getActiveNotifications())if(n.getId()==7303)return n;return null;}
    private static void waitFor(java.util.function.BooleanSupplier condition,long timeout,String message){long end=SystemClock.elapsedRealtime()+timeout;while(SystemClock.elapsedRealtime()<end){if(condition.getAsBoolean())return;SystemClock.sleep(100);}throw new AssertionError(message);}
}
