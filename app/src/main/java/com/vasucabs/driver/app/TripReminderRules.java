package com.vasucabs.driver.app;

import java.time.LocalDateTime;
import java.util.*;

/** Wall-clock reminders use the booking's India pickup time, not the phone's time zone. */
final class TripReminderRules {
    record Reminder(int minutesBefore,long scheduledAt) {}
    static List<Reminder> plan(String status,long pickupAt,long now) {
        if(!"New".equalsIgnoreCase(status) || pickupAt<=now)return List.of();
        long hour=pickupAt-3600000,half=pickupAt-1800000;
        if(now>=half)return List.of(new Reminder(30,now+1000));
        if(now>=hour)return List.of(new Reminder(60,now+1000),new Reminder(30,half));
        return List.of(new Reminder(60,hour),new Reminder(30,half));
    }
    static long pickupMillis(String time) {return LocalDateTime.parse(time).atZone(TripRules.ZONE).toInstant().toEpochMilli();}
    static boolean alreadyDelivered(String previousState,long previousPickup,long pickup) {
        return previousPickup==pickup && ("delivered".equals(previousState)||"closed".equals(previousState));
    }
}
