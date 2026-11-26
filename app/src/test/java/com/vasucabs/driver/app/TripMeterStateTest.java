package com.vasucabs.driver.app;

import org.json.*;
import org.junit.Test;
import java.time.Instant;
import static org.junit.Assert.*;

public class TripMeterStateTest {
    private static final long WALL=Instant.parse("2026-11-10T10:00:00Z").toEpochMilli();
    private JSONObject point(double lat,long elapsed)throws Exception{return new JSONObject().put("latitude",lat).put("longitude",85.3).put("accuracyMeters",5)
        .put("elapsedRealtimeMillis",elapsed).put("observedAt",Instant.ofEpochMilli(WALL+elapsed).toString());}
    private TripRules.Segment record(JSONObject trip,double lat,long elapsed)throws Exception{return TripMeterState.record(trip,point(lat,elapsed),elapsed,WALL+elapsed);}
    @Test public void startIntermediateAndEndCoordinatesAllContributeOnce()throws Exception {
        JSONObject trip=new JSONObject();record(trip,26.1,1000);record(trip,26.101,11000);record(trip,26.102,21000);
        assertEquals(.22239,trip.getDouble("rawKm"),.001);
        record(trip,26.102,21000);assertEquals(.22239,trip.getDouble("rawKm"),.001);
    }
    @Test public void rejectedJitterDoesNotAdvanceAcceptedCoordinatesTimestamp()throws Exception {
        JSONObject trip=new JSONObject();record(trip,26.1,1000);record(trip,26.10001,9000);
        assertEquals(1000,trip.getLong("elapsed"));assertEquals(9000,trip.getLong("lastSampleElapsed"));
        assertTrue(record(trip,26.1006,10000).accept());assertTrue(trip.getDouble("rawKm")>.066);
    }
    @Test public void roundTripCountsMovementEvenWhenEndEqualsStart()throws Exception {
        JSONObject trip=new JSONObject();record(trip,26.1,1000);record(trip,26.101,11000);record(trip,26.1,21000);
        assertEquals(.22239,trip.getDouble("rawKm"),.001);
    }
    @Test public void continuousStationaryFixesDoNotBecomeAFictitiousTrackingGap()throws Exception {
        JSONObject trip=new JSONObject();record(trip,26.1,1000);
        for(long time=31000;time<=181000;time+=30000)record(trip,26.100001,time);
        record(trip,26.1001,186000);assertFalse(trip.optBoolean("gpsGap"));assertTrue(trip.getDouble("rawKm")>.011);
    }
    @Test public void realGapAndUnreliableEndpointsDoNotInventRoadKilometres()throws Exception {
        JSONObject trip=new JSONObject();record(trip,26.1,1000);record(trip,26.2,200000);
        assertTrue(trip.getBoolean("gpsGap"));assertEquals(0,trip.getDouble("rawKm"),0);
        JSONObject bad=point(26.3,210000).put("accuracyMeters",100);
        TripMeterState.record(trip,bad,210000,WALL+210000);assertEquals(0,trip.getDouble("rawKm"),0);
    }
    @Test public void resumePreservesAnchorButRebootReanchorsWithoutInventedDistance()throws Exception {
        JSONObject trip=new JSONObject();record(trip,26.1,10000);
        TripMeterState.resume(trip,15000,WALL+15000);assertTrue(trip.getBoolean("hasFix"));
        TripMeterState.resume(trip,1000,WALL+20000);assertFalse(trip.getBoolean("hasFix"));assertTrue(trip.getBoolean("gpsGap"));
    }
    @Test public void stoppedCounterUsesSavedOdometersInsteadOfTinyGpsSampleTotal()throws Exception {
        JSONObject trip=new JSONObject().put("rawKm",.03).put("startOdometer","1000").put("endOdometer","1100").put("verifiedKm",95);
        assertEquals(100,TripMeterState.confirmedKilometres(trip),0);
    }
    @Test public void outOfOrderAndImpossibleJumpsDoNotCorruptAnchor()throws Exception {
        JSONObject trip=new JSONObject();record(trip,26.1,10000);record(trip,27,12000);TripMeterState.record(trip,point(26.101,9000),13000,WALL+13000);
        assertEquals(26.1,trip.getDouble("lat"),0);assertEquals(10000,trip.getLong("elapsed"));assertEquals(0,trip.getDouble("rawKm"),0);
    }
}
