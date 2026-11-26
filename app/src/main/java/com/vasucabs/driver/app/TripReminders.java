package com.vasucabs.driver.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.*;
import android.net.Uri;
import android.os.Build;
import org.json.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Persistent local alarms. Their private registry contains no customer contact data. */
final class TripReminders {
    static final String CHANNEL="pickup-reminders-v1", SHOW="com.vasucabs.driver.app.REMIND", CLOSE="com.vasucabs.driver.app.CLOSE_REMINDER";
    static final String OPEN_BOOKING="reminderBookingId";
    static final int NOTIFICATION_ID=7301;
    private TripReminders() {}
    static void createChannel(Context context) {
        var manager=context.getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel(CHANNEL,AppLanguage.text(context,R.string.reminder_channel),NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(AppLanguage.text(context,R.string.reminder_channel_description));
        channel.enableVibration(true);channel.setVibrationPattern(new long[]{0,700,400,700});
        channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);manager.createNotificationChannel(channel);
    }
    static boolean notificationsAllowed(Context c) {
        var channel=c.getSystemService(NotificationManager.class).getNotificationChannel(CHANNEL);
        return (channel==null || channel.getImportance()!=NotificationManager.IMPORTANCE_NONE) && (Build.VERSION.SDK_INT<33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
            && c.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }
    static boolean exactAllowed(Context c) {return Build.VERSION.SDK_INT<31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();}
    static String settingsSummary(Context c) {
        if(!notificationsAllowed(c))return AppLanguage.text(c,R.string.reminder_notifications_needed);
        if(!exactAllowed(c))return AppLanguage.text(c,R.string.reminder_alarm_needed);
        var channel=c.getSystemService(NotificationManager.class).getNotificationChannel(CHANNEL);
        if(channel!=null && (channel.getSound()==null || channel.getImportance()<NotificationManager.IMPORTANCE_DEFAULT))return AppLanguage.text(c,R.string.reminder_silent);
        return AppLanguage.text(c,R.string.reminder_ready);
    }
    static void sync(Context c) {sync(c,false);}
    static synchronized void sync(Context context,boolean force) {
        createChannel(context);SecureStore store=new SecureStore(context);JSONObject state=store.read(),session=state.optJSONObject("session");
        JSONObject old=state.optJSONObject("tripReminders");if(old==null)old=new JSONObject();
        JSONObject next=new JSONObject();
        if(session==null || session.optBoolean("demo")) {
            for(Iterator<String> it=old.keys();it.hasNext();)cancel(context,it.next(),old);
            store.update(data->SecureStore.put(data,"tripReminders",next));TripReminderRefreshService.cancel(context);return;
        }
        String token=session.optString("reminderToken","");
        if(token.isEmpty()){token=UUID.randomUUID().toString();String saved=token;store.update(data->SecureStore.put(data.optJSONObject("session"),"reminderToken",saved));}
        long now=System.currentTimeMillis();boolean allowed=notificationsAllowed(context),exact=exactAllowed(context);
        JSONArray bookings=state.optJSONArray("bookings");List<JSONObject> ordered=new ArrayList<>();
        if(bookings!=null)for(int i=0;i<bookings.length();i++){JSONObject row=bookings.optJSONObject(i);if(row!=null)ordered.add(row);}
        ordered.sort(Comparator.comparing(row->row.optString("startTime")));
        int pendingCount=0;
        for(JSONObject row:ordered) {
            try {
                Booking booking=new Booking(row);
                if(!TripRules.phone(session.optString("phone")).equals(TripRules.phone(booking.car().optString("driverContactNo"))))continue;
                long pickup=TripReminderRules.pickupMillis(row.getString("startTime"));
                for(var plan:TripReminderRules.plan(booking.status(),pickup,now)) {
                    String key=booking.id()+"_"+plan.minutesBefore();JSONObject before=old.optJSONObject(key);
                    boolean same=before!=null && before.optLong("pickupAt")==pickup && token.equals(before.optString("token"));
                    if(same && TripReminderRules.alreadyDelivered(before.optString("state"),before.optLong("pickupAt"),pickup)) {SecureStore.put(next,key,before);continue;}
                    // Keep below Android's per-UID alarm quota; each delivery replenishes the queue.
                    if(pendingCount>=200)continue;pendingCount++;
                    if(same && !force && allowed && "scheduled".equals(before.optString("state")) && before.optBoolean("exact")==exact){SecureStore.put(next,key,before);continue;}
                    if(before!=null)cancelEntry(context,key,before);
                    JSONObject entry=new JSONObject().put("bookingId",booking.id()).put("minutesBefore",plan.minutesBefore()).put("pickupAt",pickup)
                        .put("scheduledAt",plan.scheduledAt()).put("token",token).put("exact",exact).put("state",allowed?"scheduled":"blocked");
                    if(allowed)schedule(context,key,entry);
                    SecureStore.put(next,key,entry);
                }
            } catch(JSONException|java.time.DateTimeException ignored) { /* Invalid rows never create a wake-up reminder. */ }
        }
        for(Iterator<String> it=old.keys();it.hasNext();) {String key=it.next();if(!next.has(key))cancel(context,key,old);}
        store.update(data->SecureStore.put(data,"tripReminders",next));TripReminderRefreshService.schedule(context);
    }
    private static Intent intent(Context c,String action,String key,JSONObject entry) {
        return new Intent(c,TripReminderReceiver.class).setAction(action)
            .setData(new Uri.Builder().scheme("vasucabs").authority("trip-reminder").appendPath(key).appendPath(entry.optString("pickupAt")).appendPath(entry.optString("token")).build())
            .putExtra("key",key).putExtra("pickupAt",entry.optLong("pickupAt")).putExtra("token",entry.optString("token"));
    }
    private static PendingIntent alarmIntent(Context c,String key,JSONObject entry,int flags) {
        return PendingIntent.getBroadcast(c,0,intent(c,SHOW,key,entry),flags|PendingIntent.FLAG_IMMUTABLE);
    }
    private static void schedule(Context c,String key,JSONObject entry) {
        var alarms=c.getSystemService(AlarmManager.class);var pending=alarmIntent(c,key,entry,PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            if(exactAllowed(c))alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,entry.optLong("scheduledAt"),pending);
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,entry.optLong("scheduledAt"),pending);
        } catch(SecurityException ex) {SecureStore.put(entry,"exact",false);alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,entry.optLong("scheduledAt"),pending);}
    }
    private static void cancel(Context c,String key,JSONObject registry){JSONObject entry=registry.optJSONObject(key);if(entry!=null)cancelEntry(c,key,entry);}
    private static void cancelEntry(Context c,String key,JSONObject entry) {
        PendingIntent pending=alarmIntent(c,key,entry,PendingIntent.FLAG_NO_CREATE);
        if(pending!=null){c.getSystemService(AlarmManager.class).cancel(pending);pending.cancel();}
        c.getSystemService(NotificationManager.class).cancel(key,NOTIFICATION_ID);
    }
    static synchronized void close(Context c,Intent intent) {
        String key=intent.getStringExtra("key");if(key==null)return;
        SecureStore store=new SecureStore(c);JSONObject state=store.read(),registry=state.optJSONObject("tripReminders");
        JSONObject entry=registry==null?null:registry.optJSONObject(key);
        if(entry!=null && !matches(entry,intent))return;
        c.getSystemService(NotificationManager.class).cancel(key,NOTIFICATION_ID);
        if(entry!=null)store.update(data->{JSONObject row=data.optJSONObject("tripReminders").optJSONObject(key);if(row!=null)SecureStore.put(row,"state","closed");});
    }
    static boolean matches(JSONObject entry,Intent intent){return entry.optLong("pickupAt")==intent.getLongExtra("pickupAt",0) && entry.optString("token").equals(intent.getStringExtra("token"));}
    static void fire(Context c,Intent intent) throws Exception {
        SecureStore store=new SecureStore(c);JSONObject state=store.read(),session=state.optJSONObject("session"),registry=state.optJSONObject("tripReminders");
        String key=intent.getStringExtra("key");JSONObject entry=registry==null||key==null?null:registry.optJSONObject(key);
        if(entry==null||session==null||session.optBoolean("demo")||!matches(entry,intent)||!entry.optString("token").equals(session.optString("reminderToken")))return;
        Booking booking=find(state,entry.optString("bookingId"));if(booking==null)return;
        try {
            Booking fresh=new ApiClient(BuildConfig.API_ROOT,false,store,2000,2000).fresh(booking,session.optString("phone"));
            TripReminderRefreshService.cacheFresh(c,fresh,entry.optString("token"));booking=fresh;
        } catch(ApiClient.BookingNotAssigned|ApiClient.DriverNotRegistered ex) {TripReminderRefreshService.removeBooking(c,booking.id(),entry.optString("token"));return;}
          catch(java.io.IOException ignored) { /* Cached alarms can still wake the driver offline. */ }
        deliver(c,intent,booking);
    }
    private static Booking find(JSONObject state,String id) {
        JSONArray rows=state.optJSONArray("bookings");if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null && id.equals(row.optString("id")))return new Booking(row);}return null;
    }
    private static synchronized void deliver(Context c,Intent intent,Booking booking) throws Exception {
        SecureStore store=new SecureStore(c);JSONObject state=store.read(),session=state.optJSONObject("session"),rows=state.optJSONObject("tripReminders");
        String key=intent.getStringExtra("key");JSONObject entry=rows==null?null:rows.optJSONObject(key);
        if(entry==null||session==null||!entry.optString("token").equals(session.optString("reminderToken"))||!matches(entry,intent)
            ||TripReminderRules.alreadyDelivered(entry.optString("state"),entry.optLong("pickupAt"),entry.optLong("pickupAt")))return;
        long pickup=TripReminderRules.pickupMillis(booking.json.getString("startTime"));
        if(!"New".equalsIgnoreCase(booking.status())||pickup!=entry.optLong("pickupAt")||pickup<=System.currentTimeMillis()){sync(c);return;}
        if(!notificationsAllowed(c)){store.update(data->SecureStore.put(data.optJSONObject("tripReminders").optJSONObject(key),"state","blocked"));return;}
        store.update(data->SecureStore.put(data.optJSONObject("tripReminders").optJSONObject(key),"state","delivered"));
        c.getSystemService(NotificationManager.class).notify(key,NOTIFICATION_ID,notification(c,key,entry,booking));
    }
    static Notification notification(Context c,String key,JSONObject entry,Booking booking) {
        createChannel(c);long pickup=entry.optLong("pickupAt");long minutes=Math.max(1,(pickup-System.currentTimeMillis()+59999)/60000);
        String time=Instant.ofEpochMilli(pickup).atZone(TripRules.ZONE).format(DateTimeFormatter.ofPattern("dd MMM yyyy, h:mm a",AppLanguage.locale(c)));
        Intent open=new Intent(c,MainActivity.class).setAction("com.vasucabs.driver.app.OPEN_REMINDER")
            .setData(Uri.parse("vasucabs://trip/"+booking.id())).putExtra(OPEN_BOOKING,booking.id()).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content=PendingIntent.getActivity(c,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent close=PendingIntent.getBroadcast(c,0,intent(c,CLOSE,key,entry),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification publicVersion=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_trip_notification).setContentTitle(AppLanguage.text(c,R.string.reminder_public_title)).setContentText(AppLanguage.text(c,R.string.reminder_public_body)).setContentIntent(content)
            .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c,R.drawable.ic_trip_notification),AppLanguage.text(c,R.string.reminder_close),close).build()).build();
        Notification notification=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_trip_notification).setContentTitle(AppLanguage.text(c,R.string.reminder_pickup_in,minutes))
            .setContentText(AppLanguage.text(c,R.string.reminder_pickup_summary,time,booking.json.optString("from")))
            .setStyle(new Notification.BigTextStyle().bigText(AppLanguage.text(c,R.string.reminder_pickup_detail,time,booking.route(),booking.car().optString("registrationNo"))))
            .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publicVersion)
            .setContentIntent(content).setDeleteIntent(close).setAutoCancel(true).setTimeoutAfter(120000)
            .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c,R.drawable.ic_trip_notification),AppLanguage.text(c,R.string.reminder_close),close).build()).build();
        notification.flags|=Notification.FLAG_INSISTENT;return notification;
    }
}
