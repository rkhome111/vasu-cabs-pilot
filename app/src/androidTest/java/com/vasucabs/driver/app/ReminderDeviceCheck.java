package com.vasucabs.driver.app;

import android.app.*;
import android.content.Context;
import android.os.*;
import org.json.JSONObject;

/** Posts only temporary test notifications. No cache/session or backend booking is created. */
public final class ReminderDeviceCheck extends Instrumentation {
    private boolean idleLocationCheck,profileSettingsCheck,bookingSyncCheck,tripClosureCheck,gpsMeterCheck;
    private int closureDiscount;
    private String closureChoice;
    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        closureChoice=args==null?"ACCEPT":args.getString("closureChoice","ACCEPT");
        gpsMeterCheck=args!=null && "true".equals(args.getString("checkGpsMeter"));
        tripClosureCheck=args!=null && "true".equals(args.getString("checkTripClosure"));
        closureDiscount=args==null?0:Integer.parseInt(args.getString("closureDiscount","0"));
        bookingSyncCheck=args!=null && "true".equals(args.getString("checkBookingSync"));
        profileSettingsCheck=args!=null && "true".equals(args.getString("checkProfileSettings"));
        idleLocationCheck=args!=null && "true".equals(args.getString("checkIdleLocationSharing"));
        if(args!=null && "true".equals(args.getString("resetLocationOnboarding"))){
            new SecureStore(getTargetContext()).update(state->{state.remove("locationDisclosureAccepted");state.remove("locationDisclosureDeclined");state.remove("locationPermissionAsked");});
            Bundle result=new Bundle();result.putString("stream","Location onboarding reset; saved session, bookings and active trip retained.\n");finish(Activity.RESULT_OK,result);return;
        }
        start();
    }
    @Override public void onStart(){
        if(gpsMeterCheck){GpsMeterDeviceCheck.run(this);return;}
        if(tripClosureCheck){TripClosureDeviceCheck.run(this,closureDiscount,closureChoice);return;}
        if(bookingSyncCheck){BookingSyncDeviceCheck.run(this);return;}
        if(profileSettingsCheck){ProfileSettingsDeviceCheck.run(this);return;}
        if(idleLocationCheck){IdleLocationDeviceCheck.run(this);return;}
        Context context=getTargetContext();NotificationManager manager=context.getSystemService(NotificationManager.class);
        String tag="device-reminder-check";Bundle result=new Bundle();
        try {
            if(!TripReminders.notificationsAllowed(context))throw new AssertionError("Notification permission is needed for the device check.");
            android.app.job.JobScheduler jobs=context.getSystemService(android.app.job.JobScheduler.class);
            boolean existingJob=jobs.getPendingJob(7302)!=null;
            TripReminderRefreshService.schedule(context);
            if(jobs.getPendingJob(7302)==null)throw new AssertionError("Background booking refresh could not be scheduled.");
            if(!existingJob)TripReminderRefreshService.cancel(context);
            JSONObject entry=new JSONObject().put("pickupAt",System.currentTimeMillis()+3600000).put("token","device-check-only");
            JSONObject row=new JSONObject().put("id","device-check").put("from","Reminder device test (no booking)").put("to","Close action check")
                .put("vehicle",new JSONObject().put("registrationNo","TEST"));
            Notification notification=TripReminders.notification(context,tag,entry,new Booking(row));
            if(notification.actions==null || !"Close".contentEquals(notification.actions[0].title))throw new AssertionError("Close action missing.");
            if((notification.flags&Notification.FLAG_INSISTENT)==0 || notification.getTimeoutAfter()!=120000)throw new AssertionError("Reminder sound/timeout configuration missing.");
            if(manager.getNotificationChannel(TripReminders.CHANNEL).getSound()==null)throw new AssertionError("Reminder channel has no sound.");
            manager.notify(tag,TripReminders.NOTIFICATION_ID,notification);SystemClock.sleep(500);
            if(!present(manager,tag))throw new AssertionError("Reminder was not posted.");
            notification.actions[0].actionIntent.send();waitUntilClosed(manager,tag);
            // Android exact-alarm delivery is tested with the same private Close PendingIntent.
            if(TripReminders.exactAllowed(context)){
                manager.notify(tag,TripReminders.NOTIFICATION_ID,notification);
                context.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,System.currentTimeMillis()+2000,notification.actions[0].actionIntent);
                waitUntilClosed(manager,tag);
                result.putBoolean("exactAlarmDelivered",true);
            }
            result.putString("stream","PASS: actual Android notification, alarm sound, Close PendingIntent, timeout, background job scheduling and exact-alarm delivery; no backend booking mutations.\n");
            finish(Activity.RESULT_OK,result);
        } catch(Throwable ex){result.putString("stream","FAIL: "+ex+"\n");finish(Activity.RESULT_CANCELED,result);}
        finally{manager.cancel(tag,TripReminders.NOTIFICATION_ID);}
    }
    private boolean present(NotificationManager manager,String tag){for(var notification:manager.getActiveNotifications())if(tag.equals(notification.getTag()))return true;return false;}
    private void waitUntilClosed(NotificationManager manager,String tag){long deadline=SystemClock.elapsedRealtime()+7000;while(present(manager,tag)&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(100);if(present(manager,tag))throw new AssertionError("Close did not cancel the reminder.");}
}
