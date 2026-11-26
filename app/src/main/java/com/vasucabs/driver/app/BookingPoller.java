package com.vasucabs.driver.app;

import android.content.*;
import org.json.*;
import java.util.concurrent.*;
import java.util.ArrayList;
import java.util.List;

/** Two-minute checks while the existing availability foreground service is running. */
final class BookingPoller {
    private static final ExecutorService NETWORK=Executors.newSingleThreadExecutor();
    private static boolean inFlight;
    static synchronized void poll(Context context){
        if(inFlight || MainActivity.visible)return;
        Context app=context.getApplicationContext();SecureStore store=new SecureStore(app);
        JSONObject state=store.read(),session=state.optJSONObject("session");
        if(session==null || session.optBoolean("demo"))return;
        String phone=session.optString("phone"),token=session.optString("reminderToken");
        JSONObject trip=state.optJSONObject("activeTrip");Booking active=trip==null?null:new Booking(trip.optJSONObject("booking"));
        inFlight=true;
        NETWORK.execute(()->{
            try {
                var today=TripRules.today();var from=today.withDayOfMonth(1);
                var result=BookingSync.fetch(new ApiClient(BuildConfig.API_ROOT,false,store),phone,from,from.withDayOfMonth(from.lengthOfMonth()),active,null);
                List<Booking> received=new ArrayList<>();boolean[] applied={false},stop={false};
                store.update(data->{
                    JSONObject current=data.optJSONObject("session");
                    if(current==null || !phone.equals(current.optString("phone")) || !token.equals(current.optString("reminderToken")) || MainActivity.visible)return;
                    JSONArray cars=new JSONArray(),rows=new JSONArray();
                    for(JSONObject car:result.dashboard().cars())cars.put(car);
                    for(Booking booking:result.dashboard().bookings())rows.put(booking.json);
                    SecureStore.put(data,"cars",cars);SecureStore.put(data,"bookings",rows);
                    SecureStore.put(data,"lastBookingSync",System.currentTimeMillis());
                    stop[0]=BookingSync.reconcile(data,result.checked());
                    received.addAll(NewBookingRules.observe(data,phone,result.dashboard().bookings(),today));applied[0]=true;
                });
                if(applied[0]){
                    if(stop[0])app.stopService(new Intent(app,TripLocationService.class));
                    TripReminders.sync(app);
                    String name=result.dashboard().cars().isEmpty()?"":result.dashboard().cars().get(0).optString("driverName");
                    BookingAnnouncements.notify(app,phone,name,received);
                }
            } catch(ApiClient.DriverNotRegistered removed){
                boolean[] signedOut={false};
                store.update(data->{
                    JSONObject current=data.optJSONObject("session");
                    if(current==null || !phone.equals(current.optString("phone")) || !token.equals(current.optString("reminderToken")) || MainActivity.visible)return;
                    JSONObject saved=data.optJSONObject("activeTrip");
                    if(saved!=null){java.util.Map<String,Booking> unavailable=new java.util.HashMap<>();unavailable.put(new Booking(saved.optJSONObject("booking")).id(),null);BookingSync.reconcile(data,unavailable);}
                    DriverSessionState.signOut(data);signedOut[0]=true;
                });
                if(signedOut[0]){BookingAnnouncements.stop();DriverLocationService.stop(app);app.stopService(new Intent(app,TripLocationService.class));TripReminders.sync(app);}
            } catch(Exception ignored){/* A failed read preserves all data; the next two-minute tick retries. */}
            finally {synchronized(BookingPoller.class){inFlight=false;}}
        });
    }
}
