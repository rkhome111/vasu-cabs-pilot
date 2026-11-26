package com.vasucabs.driver.app;
import org.junit.Test;
import java.time.*;
import static org.junit.Assert.*;
public class TripReminderRulesTest {
    private final long now=1_800_000_000_000L;
    @Test public void schedulesOneHourAndThirtyMinutesBeforePickup(){
        long pickup=now+7200000;var plans=TripReminderRules.plan("New",pickup,now);
        assertEquals(2,plans.size());assertEquals(60,plans.get(0).minutesBefore());assertEquals(pickup-3600000,plans.get(0).scheduledAt());
        assertEquals(30,plans.get(1).minutesBefore());assertEquals(pickup-1800000,plans.get(1).scheduledAt());
    }
    @Test public void startingInsideOneHourGetsOneCatchUpAndTheLaterReminder(){
        var plans=TripReminderRules.plan("New",now+50*60000,now);assertEquals(2,plans.size());
        assertEquals(60,plans.get(0).minutesBefore());assertEquals(now+1000,plans.get(0).scheduledAt());
    }
    @Test public void lateSyncOnlyCatchesUpTheLatestReminderAndNeverRingsBothTogether(){
        var plans=TripReminderRules.plan("New",now+10*60000,now);assertEquals(1,plans.size());assertEquals(30,plans.get(0).minutesBefore());
        assertTrue(TripReminderRules.plan("New",now,now).isEmpty());assertTrue(TripReminderRules.plan("New",now-1,now).isEmpty());
    }
    @Test public void startedAndTerminalBookingsDoNotWakeTheDriver(){
        for(String status:new String[]{"InProgress","Completed","Payment-due","Cancelled","Unknown",""})assertTrue(TripReminderRules.plan(status,now+7200000,now).isEmpty());
    }
    @Test public void aClosedReminderDoesNotRepeatAfterRestartButReschedulingAllowsNewAlerts(){
        assertTrue(TripReminderRules.alreadyDelivered("closed",now,now));assertTrue(TripReminderRules.alreadyDelivered("delivered",now,now));
        assertFalse(TripReminderRules.alreadyDelivered("closed",now,now+10000));assertFalse(TripReminderRules.alreadyDelivered("scheduled",now,now));
    }
    @Test public void pickupUsesIndiaTimeEvenIfPhoneTimeZoneIsDifferent(){
        long expected=LocalDateTime.of(2026,11,9,6,30).toInstant(ZoneOffset.ofHoursMinutes(5,30)).toEpochMilli();
        assertEquals(expected,TripReminderRules.pickupMillis("2026-11-09T06:30:00"));
    }
}
