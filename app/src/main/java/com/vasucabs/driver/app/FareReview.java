package com.vasucabs.driver.app;

import org.json.*;
import java.time.Instant;

/** Durable customer consent for an automatic, net-fare comparison at trip end. */
final class FareReview {
    static final String DENIED="User has denied extra payment.";
    static final String PENDING="PENDING",ACCEPTED="ACCEPTED",REJECTED="REJECTED",UNCHANGED="UNCHANGED",UNAVAILABLE="UNAVAILABLE";
    static String bookingKey(Booking booking) {
        JSONArray values=new JSONArray();
        for(String key:new String[]{"id","status","bookingAmount","grossBookingAmount","discountType","discountValue","discountAmount","bookedKilometers","recalculatedGrossAmount","recalculatedFare","type","startTime","endTime"})values.put(booking.json.opt(key));
        values.put(booking.vehicleId());
        JSONObject details=booking.json.optJSONObject("tripDetails");
        for(String key:new String[]{"startedAt","stoppedAt","startOdometerKilometers","endOdometerKilometers"})values.put(details==null?JSONObject.NULL:details.opt(key));
        return values.toString();
    }
    static String inputKey(JSONObject trip) {
        return new JSONArray().put(trip.optString("startOdometer")).put(trip.optString("endOdometer"))
            .put(trip.optString("startedAt")).put(trip.optString("endedAt")).toString();
    }
    static JSONObject review(JSONObject trip) {return trip==null?null:trip.optJSONObject("fareReview");}
    static boolean current(JSONObject trip,Booking booking) {
        JSONObject review=review(trip);
        return review!=null && bookingKey(booking).equals(review.optString("bookingKey")) && inputKey(trip).equals(review.optString("inputKey"));
    }
    static boolean pending(JSONObject trip) {JSONObject review=review(trip);return review!=null && PENDING.equals(review.optString("choice"));}
    static void synchronizeReadings(JSONObject trip,Booking booking) {
        JSONObject details=booking.json.optJSONObject("tripDetails");if(details==null)return;
        for(String[] pair:new String[][]{{"startOdometerKilometers","startOdometer"},{"endOdometerKilometers","endOdometer"},{"drivenKilometers","verifiedKm"}})
            if(!details.isNull(pair[0]))SecureStore.put(trip,pair[1],details.optString(pair[0]));
        for(String[] pair:new String[][]{{"startedAt","startedAt"},{"stoppedAt","endedAt"}})
            if(!details.isNull(pair[0]))SecureStore.put(trip,pair[1],Instant.parse(details.optString(pair[0])).atZone(TripRules.ZONE).toLocalDateTime().format(TripRules.API_TIME));
    }
    static void stage(JSONObject trip,Booking booking,ApiClient.Fare fare,String error) {
        JSONObject review=new JSONObject();
        SecureStore.put(review,"bookingKey",bookingKey(booking));SecureStore.put(review,"inputKey",inputKey(trip));
        SecureStore.put(review,"existingFare",booking.amount());SecureStore.put(review,"proposedFare",fare==null?booking.amount():fare.recommended());
        SecureStore.put(review,"finalAmount",booking.amount());
        SecureStore.put(review,"choice",fare==null?UNAVAILABLE:fare.recommended()>booking.amount()?PENDING:UNCHANGED);
        if(fare!=null){
            JSONObject quote=new JSONObject();SecureStore.put(quote,"booked",fare.booked());SecureStore.put(quote,"server",fare.server());
            SecureStore.put(quote,"recommended",fare.recommended());SecureStore.put(quote,"type",fare.type());
            SecureStore.put(quote,"breakdown",fare.breakdown());SecureStore.put(quote,"inputs",fare.inputs());SecureStore.put(review,"quote",quote);
        }
        if(error!=null)SecureStore.put(review,"error",error.length()>500?error.substring(0,500):error);
        SecureStore.put(trip,"fareReview",review);SecureStore.put(trip,"finalAmount",booking.amount());
    }
    static void choose(JSONObject trip,boolean accept) {
        JSONObject review=review(trip);if(review==null || !pending(trip))return;
        SecureStore.put(review,"choice",accept?ACCEPTED:REJECTED);
        int amount=review.optInt(accept?"proposedFare":"existingFare");
        SecureStore.put(review,"finalAmount",amount);SecureStore.put(trip,"finalAmount",amount);
        if(!accept && trip.optString("paymentDraft").isBlank())SecureStore.put(trip,"paymentDraft",DENIED);
    }
    static int finalAmount(JSONObject trip) {
        JSONObject review=review(trip);
        if(review==null || pending(trip))throw new IllegalStateException("Accept or reject the extra fare before completing the booking.");
        return review.optInt("finalAmount");
    }
    static ApiClient.Fare completionQuote(JSONObject trip) {
        JSONObject review=review(trip);if(review==null)return null;
        String choice=review.optString("choice");
        if(!ACCEPTED.equals(choice) && !UNCHANGED.equals(choice))return null;
        return quote(review);
    }
    static ApiClient.Fare quote(JSONObject review) {
        JSONObject quote=review==null?null:review.optJSONObject("quote");if(quote==null)return null;
        return new ApiClient.Fare(quote.optInt("booked"),quote.optDouble("server"),quote.optInt("recommended"),quote.optString("type"),quote.optJSONObject("breakdown"),quote.optJSONObject("inputs"));
    }
    static String decisionComment(JSONObject trip) {
        JSONObject review=review(trip);if(review==null)return "";
        return REJECTED.equals(review.optString("choice"))?DENIED:UNAVAILABLE.equals(review.optString("choice"))?"Automatic fare check unavailable; existing fare retained.":"";
    }
}
