package com.vasucabs.driver.app;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.TextView;
import org.json.*;
import java.time.Instant;

/** Host injects a short drive into Android GPS; no production API is used. */
final class GpsMeterDeviceCheck {
    static void run(Instrumentation test){
        Context context=test.getTargetContext();Bundle result=new Bundle();
        if(!context.getPackageName().endsWith(".locationcheck") || !BuildConfig.API_ROOT.equals("http://10.0.2.2:18090")){
            result.putString("stream","FAIL: isolated package and localhost API required.\n");test.finish(Activity.RESULT_CANCELED,result);return;
        }
        SecureStore store=new SecureStore(context);
        try {
            context.getSharedPreferences("driver-settings",Context.MODE_PRIVATE).edit().clear().commit();
            JSONObject car=new JSONObject().put("id",1).put("registrationNo","GPS-TEST").put("driverName","GPS test").put("driverContactNo","9000000001");
            JSONObject booking=new JSONObject().put("id",61).put("vehicle",car).put("from","Test start").put("to","Test end")
                .put("startTime",TripRules.today()+"T10:00:00").put("endTime",TripRules.today()+"T23:59:59").put("status","InProgress")
                .put("bookingAmount",3600).put("grossBookingAmount",4000).put("discountAmount",400).put("comment",JSONObject.NULL);
            long elapsed=SystemClock.elapsedRealtime();
            JSONObject start=new JSONObject().put("latitude",26.12).put("longitude",85.39).put("accuracyMeters",5)
                .put("observedAt",Instant.now().toString()).put("elapsedRealtimeMillis",elapsed);
            JSONObject trip=new JSONObject().put("phone","9000000001").put("booking",booking).put("phase","RUNNING").put("startOdometer","1000").put("rawKm",0);
            TripMeterState.record(trip,start,elapsed,System.currentTimeMillis());
            store.write(new JSONObject().put("session",new JSONObject().put("phone","9000000001").put("demo",false))
                .put("cars",new JSONArray().put(car)).put("bookings",new JSONArray().put(booking)).put("activeTrip",trip)
                .put("locationDisclosureAccepted",true).put("idleLocationDisclosureAccepted",true).put("reminderSetupShown",true));
            Activity activity=test.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor(()->TripLocationService.tracking && store.read().has("lastBookingSync"),15000,"GPS service did not start");
            showDetail(test,activity,booking);
            String fare=text(test,activity);
            for(String expected:new String[]{"TOTAL FARE","DISCOUNT","FINAL FARE",TripRules.rupees(4000),TripRules.rupees(400),TripRules.rupees(3600)})
                if(!fare.contains(expected))throw new AssertionError("Fare field missing: "+expected);
            status(test,"METER_READY");
            waitFor(()->store.read().optJSONObject("activeTrip").optDouble("rawKm")>.18,35000,"Android GPS movement did not increase counter");
            double sampled=store.read().getJSONObject("activeTrip").getDouble("rawKm");
            if(sampled>.30)throw new AssertionError("GPS counter added an implausible distance: "+sampled);
            context.stopService(new Intent(context,TripLocationService.class));waitFor(()->!TripLocationService.tracking,5000,"Meter did not stop");
            status(test,"CAPTURE_END");SystemClock.sleep(3000);
            JSONObject end=DriverGps.capture(context);
            store.update(state->{JSONObject active=state.optJSONObject("activeTrip");TripMeterState.record(active,end,SystemClock.elapsedRealtime(),System.currentTimeMillis());});
            double total=store.read().getJSONObject("activeTrip").getDouble("rawKm");
            if(total-sampled<.04 || total>.40)throw new AssertionError("Captured end coordinate missing or counted incorrectly: "+sampled+" -> "+total);
            store.update(state->{JSONObject active=state.optJSONObject("activeTrip");TripMeterState.record(active,end,SystemClock.elapsedRealtime(),System.currentTimeMillis());SecureStore.put(active,"phase","REVIEW");SecureStore.put(active,"endOdometer","1100");});
            if(store.read().getJSONObject("activeTrip").getDouble("rawKm")!=total)throw new AssertionError("End coordinate counted twice");
            showDetail(test,activity,booking);String stopped=text(test,activity);
            if(!stopped.contains(TripRules.km(100)) || !stopped.contains("distance saved from the odometer"))throw new AssertionError("Stopped counter does not show odometer total");
            result.putString("stream","PASS: total 4000 / discount 400 / final 3600; real Android GPS samples "+sampled+" km plus captured end -> "+total+" km, counted once; stopped counter shows odometer 100 km. Localhost fixtures only.\n");test.finish(Activity.RESULT_OK,result);
        }catch(Throwable error){result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(error)+"\n");test.finish(Activity.RESULT_CANCELED,result);}
        finally {DriverLocationService.stop(context);context.stopService(new Intent(context,TripLocationService.class));TripReminderRefreshService.cancel(context);}
    }
    private static void showDetail(Instrumentation test,Activity activity,JSONObject booking){test.runOnMainSync(()->{try{var method=MainActivity.class.getDeclaredMethod("detail",Booking.class);method.setAccessible(true);method.invoke(activity,new Booking(booking));}catch(Exception ex){throw new IllegalStateException(ex);}});}
    private static String text(Instrumentation test,Activity activity){String[] value={""};test.runOnMainSync(()->value[0]=text(activity.findViewById(android.R.id.content)));return value[0];}
    private static String text(View view){String value=view instanceof TextView label?label.getText().toString()+"\n":"";if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)value+=text(group.getChildAt(i));return value;}
    private static void status(Instrumentation test,String message){Bundle status=new Bundle();status.putString("stream",message+"\n");test.sendStatus(0,status);}
    private static void waitFor(java.util.function.BooleanSupplier condition,long timeout,String message){long end=SystemClock.elapsedRealtime()+timeout;while(SystemClock.elapsedRealtime()<end){if(condition.getAsBoolean())return;SystemClock.sleep(100);}throw new AssertionError(message);}
}
