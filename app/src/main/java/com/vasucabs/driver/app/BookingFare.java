package com.vasucabs.driver.app;

/** Server net fare is already discounted; never subtract the discount a second time. */
record BookingFare(double total,double discount,int net,double adjustment) {
    static BookingFare of(Booking booking) {
        double discount=Math.max(0,booking.json.optDouble("discountAmount",0));
        double total=booking.json.optDouble("recalculatedGrossAmount",Double.NaN);
        if(!Double.isFinite(total))total=booking.json.optDouble("grossBookingAmount",booking.json.optDouble("bookingAmount",0)+discount);
        long shownTotal=Math.round(total),shownDiscount=Math.round(discount);
        return new BookingFare(shownTotal,shownDiscount,booking.amount(),booking.amount()-shownTotal+shownDiscount);
    }
}
