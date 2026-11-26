package com.vasucabs.driver.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.time.*;

public class TripRulesTest {
    @Test public void fivePercentAppliedOnceAndRoundTripDistanceNotDoubledTwice(){
        assertEquals(105,TripRules.billableKm(100),0.0001);
        assertEquals(105,TripRules.fareInputKm(100,"ONE_WAY"),0.0001);
        assertEquals(52.5,TripRules.fareInputKm(100,"ROUND_TRIP"),0.0001);
    }
    @Test public void quotedFareIsFloorButHigherServerFareIsShown(){assertEquals(1800,TripRules.recommendedFare(1800,1500));assertEquals(2101,TripRules.recommendedFare(1800,2100.6));}
    @Test public void amountAcceptsZeroAndWholeRupees(){assertEquals(0,TripRules.amount("0"));assertEquals(2400,TripRules.amount(" 2400 "));}
    @Test public void invalidAmountsAndDistancesRejected(){for(String value:new String[]{"-1","2.5","","2147483648","abc"})assertThrows(IllegalArgumentException.class,()->TripRules.amount(value));assertThrows(IllegalArgumentException.class,()->TripRules.billableKm(Double.NaN));assertThrows(IllegalArgumentException.class,()->TripRules.billableKm(-1));}
    @Test public void phoneMatchingDoesNotAcceptForeignNumbersOrArbitrarySuffixes(){assertEquals("9000000001",TripRules.phone("+91 90000 00001"));assertEquals("9000000001",TripRules.phone("9000000001"));assertEquals("",TripRules.phone("+1 9000000001"));assertEquals("",TripRules.phone("1234567890"));}
    private final LocalDate today=LocalDate.of(2026,11,8);
    @Test public void todayThenFutureThenEarlierThenCompletedWithinRange(){
        assertEquals(0,TripRules.group("New",today.atTime(10,0),today.atTime(14,0),today,today,today));
        assertEquals(1,TripRules.group("New",today.plusDays(1).atTime(10,0),today.plusDays(1).atTime(14,0),today,today,today));
        assertEquals(2,TripRules.group("InProgress",today.minusDays(2).atTime(10,0),today.minusDays(2).atTime(14,0),today,today,today));
        assertEquals(3,TripRules.group("Completed",today.atTime(10,0),today.atTime(14,0),today,today,today));
        assertEquals(-1,TripRules.group("Completed",today.minusDays(1).atTime(10,0),today.minusDays(1).atTime(14,0),today,today,today));
    }
    @Test public void overnightOngoingBookingIsTodaysAndDateRangeIncludesBothEnds(){
        assertEquals(0,TripRules.group("InProgress",today.minusDays(1).atTime(22,0),today.atTime(3,0),today,today,today));
        assertEquals(3,TripRules.group("Completed",today.minusDays(2).atTime(12,0),today.minusDays(2).atTime(15,0),today,today.minusDays(2),today));
    }
    @Test public void firstFixDoesNotInventDistance(){var segment=TripRules.segment(null,new TripRules.Fix(26.1,85.3,8,1000));assertTrue(segment.accept());assertEquals(0,segment.metres(),0);}
    @Test public void gpsRejectsJitterAndLowAccuracy(){var old=new TripRules.Fix(26.1,85.3,8,1000);assertFalse(TripRules.segment(old,new TripRules.Fix(26.100001,85.3,8,3000)).accept());assertFalse(TripRules.segment(old,new TripRules.Fix(26.101,85.3,100,10000)).accept());}
    @Test public void realisticDriveAddsDistance(){var result=TripRules.segment(new TripRules.Fix(26.1,85.3,5,1000),new TripRules.Fix(26.101,85.3,5,11000));assertTrue(result.accept());assertTrue(result.metres()>110&&result.metres()<112);}
    @Test public void gpsGapDoesNotBillStraightLineAcrossMissingTrip(){var result=TripRules.segment(new TripRules.Fix(26.1,85.3,5,1000),new TripRules.Fix(26.2,85.3,5,200000));assertTrue(result.gap());assertTrue(result.accept());assertEquals(0,result.metres(),0);}
    @Test public void impossibleJumpAndOutOfOrderFixAreIgnored(){var old=new TripRules.Fix(26.1,85.3,5,1000);assertFalse(TripRules.segment(old,new TripRules.Fix(27,85.3,5,3000)).accept());assertFalse(TripRules.segment(old,new TripRules.Fix(26.101,85.3,5,500)).accept());}
}
