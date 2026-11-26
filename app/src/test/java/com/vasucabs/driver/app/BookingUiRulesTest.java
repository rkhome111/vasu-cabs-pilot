package com.vasucabs.driver.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class BookingUiRulesTest {
    @Test public void absentCommentsHaveNoVisibleNotes(){
        for(String note:new String[]{null,"","   ","null"," NULL ","\nnull\n"})assertEquals("",BookingUiRules.visibleNotes(note));
        assertEquals("No toll collected",BookingUiRules.visibleNotes("No toll collected"));
    }
    @Test public void startIsShownOnlyForNewBookings(){
        assertTrue(BookingUiRules.startVisible("New"));
        for(String status:new String[]{"InProgress","Completed","Payment-due","Cancelled","Unknown","",null})assertFalse(BookingUiRules.startVisible(status));
    }
    @Test public void endIsShownOnlyForInProgressBookings(){
        assertTrue(BookingUiRules.endVisible("InProgress"));assertTrue(BookingUiRules.endVisible("inprogress"));
        for(String status:new String[]{"New","Completed","Payment-due","Cancelled","Unknown","",null})assertFalse(BookingUiRules.endVisible(status));
    }
    @Test public void oldTripSummariesHidePercentageTextWhileKeepingPaymentNotes(){
        String original="Driver trip: 100 km; billable 105 km (+5% once). Payment: Cash 1000; PhonePe 800.";
        assertEquals("Driver trip: 100 km; billable 105 km. Payment: Cash 1000; PhonePe 800.",BookingUiRules.visibleNotes(original));
        assertTrue(original.contains("5%"));
        assertEquals("Office discount 5%",BookingUiRules.visibleNotes("Office discount 5%"));
        assertFalse(BookingUiRules.visibleNotes("5% uplift").contains("5%"));
    }
    @Test public void uiTimeShowsOnlyLocalDateHourAndMinute(){
        assertEquals("08 Nov 2026, 5:30 PM",BookingUiRules.time("2026-11-08T12:00:59.123456789Z"));
        assertEquals("08 Nov 2026, 10:34 AM",BookingUiRules.time("2026-11-08T10:34:56.123456"));
        assertEquals("08 Nov 2026, 5:30 PM",BookingUiRules.time("2026-11-08T17:30:59+05:30"));
        assertEquals("Not available",BookingUiRules.time(null));
    }
    @Test public void legacyNotesFormatIsoTimesWithoutChangingPaymentNotes(){
        String notes="Started 2026-11-08T10:34:59.123456; ended 2026-11-08T12:00:23Z. Cash 1000.";
        String shown=BookingUiRules.visibleNotes(notes);
        assertTrue(shown.contains("08 Nov 2026, 10:34 AM"));assertTrue(shown.contains("08 Nov 2026, 5:30 PM"));
        assertTrue(shown.endsWith("Cash 1000."));assertFalse(shown.contains("T10:"));
    }
    @Test public void odometerDifferenceUsesTheCarsTotalReading(){
        assertEquals(286,BookingUiRules.driven("10234","10520"),0.0001);
        assertEquals(0,BookingUiRules.driven("10234","10234"),0.0001);
        assertThrows(IllegalArgumentException.class,()->BookingUiRules.driven("10234","10233"));
        for(String value:new String[]{"","-1","NaN","Infinity","10000001"})assertThrows(IllegalArgumentException.class,()->BookingUiRules.odometer(value));
    }

}
