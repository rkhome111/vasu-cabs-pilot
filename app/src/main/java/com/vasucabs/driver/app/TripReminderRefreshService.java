package com.vasucabs.driver.app;

import android.app.job.*;
import android.content.*;
import org.json.*;
import java.util.*;

/** Network refresh complements local alarms; it never changes a backend booking. */
public final class TripReminderRefreshService extends JobService {
    private static final int JOB_ID=7302;
    private volatile int generation;
    static void schedule(Context c) {
        JobScheduler jobs=c.getSystemService(JobScheduler.class);
        if(jobs.getPendingJob(JOB_ID)==null)jobs.schedule(new JobInfo.Builder(JOB_ID,new ComponentName(c,TripReminderRefreshService.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60*1000L).setPersisted(true)
            .setBackoffCriteria(60000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
    }
    static void cancel(Context c) {c.getSystemService(JobScheduler.class).cancel(JOB_ID);}
    @Override public boolean onStartJob(JobParameters params) {
        int run=++generation;new Thread(()->{
            boolean retry=false;String expectedToken="";
            try {
                SecureStore store=new SecureStore(this);JSONObject session=store.read().optJSONObject("session");
                if(session==null||session.optBoolean("demo")){TripReminders.sync(this);return;}
                String phone=session.optString("phone"),token=session.optString("reminderToken");expectedToken=token;
                ApiClient.Dashboard result=new ApiClient(BuildConfig.API_ROOT,false,store).reminderBookings(phone);
                if(run!=generation)return;
                store.update(state->{
                    if(run!=generation)return;
                    JSONObject current=state.optJSONObject("session");
                    if(current==null||!phone.equals(current.optString("phone"))||!token.equals(current.optString("reminderToken")))return;
                    Map<String,JSONObject> merged=new LinkedHashMap<>();JSONArray old=state.optJSONArray("bookings");
                    if(old!=null)for(int i=0;i<old.length();i++){JSONObject row=old.optJSONObject(i);if(row==null)continue;
                        try{if(new Booking(row).start().toLocalDate().isBefore(TripRules.today()))merged.put(row.optString("id"),row);}catch(Exception ignored){}
                    }
                    for(Booking booking:result.bookings())merged.put(booking.id(),booking.json);
                    JSONArray rows=new JSONArray();for(JSONObject row:merged.values())rows.put(row);SecureStore.put(state,"bookings",rows);
                    JSONArray cars=new JSONArray();for(JSONObject car:result.cars())cars.put(car);SecureStore.put(state,"cars",cars);
                });
                if(run==generation)TripReminders.sync(this);
            } catch(ApiClient.DriverNotRegistered ex) {
                if(run==generation){String token=expectedToken;new SecureStore(this).update(state->{JSONObject current=state.optJSONObject("session");if(current!=null && token.equals(current.optString("reminderToken")))SecureStore.put(state,"bookings",new JSONArray());});TripReminders.sync(this);cancel(this);}
            }
              catch(Exception ex) {retry=true;}
            finally {if(run==generation)jobFinished(params,retry);}
        },"trip-reminder-refresh").start();return true;
    }
    @Override public boolean onStopJob(JobParameters params){generation++;return true;}
    static void cacheFresh(Context c,Booking fresh,String token) {
        new SecureStore(c).update(state->{JSONObject session=state.optJSONObject("session");if(session==null||!token.equals(session.optString("reminderToken")))return;JSONArray old=state.optJSONArray("bookings"),rows=new JSONArray();boolean found=false;
            if(old!=null)for(int i=0;i<old.length();i++){JSONObject row=old.optJSONObject(i);if(row==null)continue;if(fresh.id().equals(row.optString("id"))){rows.put(fresh.json);found=true;}else rows.put(row);}
            if(!found)rows.put(fresh.json);SecureStore.put(state,"bookings",rows);
        });TripReminders.sync(c);
    }
    static void removeBooking(Context c,String id,String token) {
        new SecureStore(c).update(state->{JSONObject session=state.optJSONObject("session");if(session==null||!token.equals(session.optString("reminderToken")))return;JSONArray old=state.optJSONArray("bookings"),rows=new JSONArray();if(old!=null)for(int i=0;i<old.length();i++){JSONObject row=old.optJSONObject(i);if(row!=null&&!id.equals(row.optString("id")))rows.put(row);}SecureStore.put(state,"bookings",rows);});TripReminders.sync(c);
    }
}
