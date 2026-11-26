package com.vasucabs.driver.app;

import android.app.*;
import android.content.*;
import android.media.*;
import android.os.*;
import android.speech.tts.*;
import java.util.*;

/** Notifications retain full booking details even when speech is unavailable or silenced. */
final class BookingAnnouncements {
    static final String CHANNEL="new-bookings-v1";
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final ArrayDeque<Spoken> pending=new ArrayDeque<>();
    private static Speech current;
    private record Spoken(Context context,String phone,String text,boolean hindi) {}
    static void notify(Context context,String phone,String name,List<Booking> bookings) {
        if(bookings.isEmpty())return;
        Context app=context.getApplicationContext();
        MAIN.post(()->{
            if(!signedIn(app,phone))return;
            NotificationManager manager=app.getSystemService(NotificationManager.class);
            NotificationChannel channel=new NotificationChannel(CHANNEL,AppLanguage.text(app,R.string.new_booking_channel),NotificationManager.IMPORTANCE_HIGH);
            channel.enableVibration(true);manager.createNotificationChannel(channel);
            channel=manager.getNotificationChannel(CHANNEL);
            if(!manager.areNotificationsEnabled() || channel.getImportance()==NotificationManager.IMPORTANCE_NONE)return;
            boolean hindi="hi".equals(AppLanguage.code(app));List<String> messages=new ArrayList<>();
            for(Booking booking:bookings)messages.add(NewBookingRules.message(name,booking,hindi));
            String text=String.join("\n",messages);
            Intent open=new Intent(app,MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent intent=PendingIntent.getActivity(app,7303,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            try{manager.notify(7303,new Notification.Builder(app,CHANNEL).setSmallIcon(R.drawable.ic_trip_notification)
                .setContentTitle(AppLanguage.text(app,R.string.new_booking_title)).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(intent).setAutoCancel(true).setCategory(Notification.CATEGORY_EVENT).setVisibility(Notification.VISIBILITY_PRIVATE).build());}
            catch(SecurityException denied){return;}
            if(!audible(app))return;
            for(String message:messages)pending.add(new Spoken(app,phone,message,hindi));
            next();
        });
    }
    private static boolean signedIn(Context context,String phone){var session=new SecureStore(context).read().optJSONObject("session");return session!=null && phone.equals(session.optString("phone"));}
    private static boolean audible(Context app){
        NotificationManager manager=app.getSystemService(NotificationManager.class);NotificationChannel channel=manager.getNotificationChannel(CHANNEL);AudioManager audio=app.getSystemService(AudioManager.class);
        return manager.areNotificationsEnabled() && channel!=null && channel.getImportance()>=NotificationManager.IMPORTANCE_DEFAULT && channel.getSound()!=null
            && manager.getCurrentInterruptionFilter()==NotificationManager.INTERRUPTION_FILTER_ALL
            && audio.getRingerMode()==AudioManager.RINGER_MODE_NORMAL && audio.getMode()==AudioManager.MODE_NORMAL;
    }
    private static void next(){
        if(current!=null || pending.isEmpty())return;
        Spoken item=pending.remove();
        if(!signedIn(item.context(),item.phone()) || !audible(item.context())){pending.clear();return;}
        current=new Speech(item);current.start();
    }
    static void stop(){MAIN.post(()->{pending.clear();if(current!=null)current.close(false);});}
    private static final class Speech {
        final Spoken item;final AudioManager audio;
        TextToSpeech engine;AudioFocusRequest focus;boolean closed;
        final Runnable timeout=()->close(false);
        Speech(Spoken item){this.item=item;audio=item.context().getSystemService(AudioManager.class);}
        void start(){try{engine=new TextToSpeech(item.context(),status->MAIN.post(()->ready(status)));MAIN.postDelayed(timeout,20000);}catch(Exception failure){close(false);}}
        void ready(int status){
            if(closed)return;
            try{
                if(status!=TextToSpeech.SUCCESS){close(false);return;}
                int language=engine.setLanguage(Locale.forLanguageTag(item.hindi()?"hi-IN":"en-IN"));
                if(language==TextToSpeech.LANG_MISSING_DATA || language==TextToSpeech.LANG_NOT_SUPPORTED){close(false);return;}
                AudioAttributes attributes=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
                focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener(change->{if(change<0)MAIN.post(()->close(false));}).build();
                if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){close(false);return;}
                engine.setAudioAttributes(attributes);engine.setSpeechRate(.9f);
                engine.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                    @Override public void onStart(String id){}
                    @Override public void onDone(String id){MAIN.post(()->close(true));}
                    @Override public void onError(String id){MAIN.post(()->close(false));}
                });
                MAIN.removeCallbacks(timeout);MAIN.postDelayed(timeout,Math.min(180000,Math.max(45000,item.text().length()*150L)));
                if(engine.speak(item.text(),TextToSpeech.QUEUE_FLUSH,null,"new-booking")==TextToSpeech.ERROR)close(false);
            }catch(Exception failure){close(false);}
        }
        void close(boolean advance){
            if(closed)return;closed=true;MAIN.removeCallbacks(timeout);
            if(engine!=null){engine.stop();engine.shutdown();}if(focus!=null)audio.abandonAudioFocusRequest(focus);
            if(current==this)current=null;
            if(advance)next();else pending.clear();
        }
    }
}
