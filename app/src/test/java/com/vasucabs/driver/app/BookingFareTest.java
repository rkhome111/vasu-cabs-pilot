package com.vasucabs.driver.app;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class BookingFareTest {
    @Test public void totalDiscountAndNetUseSavedBackendFields()throws Exception {
        var row=new Booking(new JSONObject().put("grossBookingAmount",2000).put("discountAmount",200).put("bookingAmount",1800));
        var fare=BookingFare.of(row);assertEquals(2000,fare.total(),0);assertEquals(200,fare.discount(),0);assertEquals(1800,fare.net());assertEquals(0,fare.adjustment(),0);
    }
    @Test public void recalculatedGrossAndSavedDiscountMatchTheFinalFare()throws Exception {
        var fare=BookingFare.of(new Booking(new JSONObject().put("grossBookingAmount",2000).put("recalculatedGrossAmount",2710).put("discountAmount",271).put("bookingAmount",2439)));
        assertEquals(2710,fare.total(),0);assertEquals(271,fare.discount(),0);assertEquals(2439,fare.net());
    }
    @Test public void approvedFareAdjustmentDoesNotSubtractDiscountAgain()throws Exception {
        var fare=BookingFare.of(new Booking(new JSONObject().put("grossBookingAmount",2000).put("discountAmount",200).put("bookingAmount",1900)));
        assertEquals(1900,fare.net());assertEquals(100,fare.adjustment(),0);
    }
    @Test public void olderBookingsWithoutPricingFieldsHaveNoInventedDiscount()throws Exception {
        var fare=BookingFare.of(new Booking(new JSONObject().put("bookingAmount",1800).put("grossBookingAmount",JSONObject.NULL)));
        assertEquals(1800,fare.total(),0);assertEquals(0,fare.discount(),0);assertEquals(1800,fare.net());
    }
    @Test public void legacyDecimalsRoundInTheDisplayedFareBreakdown() throws Exception {
        var row = new Booking(new JSONObject().put("bookingAmount", 100.6).put("discountAmount", 0.6));
        var fare = BookingFare.of(row);
        assertEquals(101, fare.net());
        assertEquals(101, fare.total(), 0);
        assertEquals(1, fare.discount(), 0);
        assertEquals(1, fare.adjustment(), 0);
    }
}
