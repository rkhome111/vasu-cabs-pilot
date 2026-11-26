package com.vasucabs.driver.app;

import android.content.*;

public final class TripReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent) {
        PendingResult pending=goAsync();Context app=context.getApplicationContext();
        new Thread(()->{
            try {
                if(TripReminders.CLOSE.equals(intent.getAction()))TripReminders.close(app,intent);
                else if(TripReminders.SHOW.equals(intent.getAction())){try{TripReminders.fire(app,intent);}finally{TripReminders.sync(app);}}
                else TripReminders.sync(app,true);
            } catch(Exception ignored) { /* Keep saved trip data; the next sync retries scheduling. */ }
            finally {pending.finish();}
        },"trip-reminder").start();
    }
}
