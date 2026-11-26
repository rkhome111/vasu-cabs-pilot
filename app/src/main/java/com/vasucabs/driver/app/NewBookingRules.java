package com.vasucabs.driver.app;

import org.json.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Persistent per-driver receipts cover every pickup date and survive midnight and app restarts. */
final class NewBookingRules {
    static final long INTERVAL_MILLIS=2*60*1000L;
    static List<Booking> observe(JSONObject state,String phone,List<Booking> bookings,LocalDate today) {
        JSONObject ledger=state.optJSONObject("bookingReceipts");if(ledger==null)ledger=new JSONObject();
        JSONObject previous=ledger.optJSONObject(phone);
        boolean baseline=previous==null || previous.optInt("version")!=2;
        Set<String> seen=new LinkedHashSet<>();
        if(previous!=null){JSONArray ids=previous.optJSONArray("ids");if(ids!=null)for(int i=0;i<ids.length();i++)seen.add(ids.optString(i));}
        List<Booking> received=new ArrayList<>();
        for(Booking booking:bookings){
            if(booking.id().isBlank() || !phone.equals(TripRules.phone(booking.car().optString("driverContactNo"))))continue;
            if(seen.add(booking.id()) && !baseline && "New".equalsIgnoreCase(booking.status()))received.add(booking);
        }
        JSONObject entry=new JSONObject();SecureStore.put(entry,"version",2);SecureStore.put(entry,"updatedOn",today.toString());SecureStore.put(entry,"ids",new JSONArray(seen));
        SecureStore.put(ledger,phone,entry);SecureStore.put(state,"bookingReceipts",ledger);
        return List.copyOf(received);
    }
    static String message(String name,Booking booking,boolean hindi) {
        String driver=clean(name,hindi?"ड्राइवर":"Driver");
        if(driver.length()>100)driver=driver.substring(0,100);
        if(!driver.matches("(?i).*(?:\\bji|जी)$"))driver+=hindi?" जी":" Ji";
        String from=clean(booking.json.optString("from",""),hindi?"पिकअप स्थान":"pickup location");
        String to=clean(booking.json.optString("to",""),hindi?"ड्रॉप स्थान":"drop location");
        String date;
        try{date=booking.start().toLocalDate().format(DateTimeFormatter.ofPattern("d MMMM uuuu",Locale.forLanguageTag(hindi?"hi-IN":"en-IN")));}
        catch(Exception missing){date=hindi?"तारीख उपलब्ध नहीं":"pickup date unavailable";}
        if(hindi)return "नमस्ते "+driver+", "+date+" के लिए नई बुकिंग मिली है। बुकिंग नंबर "+booking.id()+"। "+from+" से "+to+" तक।";
        return "Hello "+driver+", new booking received for "+date+". Booking number "+booking.id()+". From "+from+" to "+to+".";
    }
    private static String clean(String value,String fallback){String text=value==null?"":value.trim().replaceAll("\\s+"," ");return text.isEmpty() || "null".equalsIgnoreCase(text)?fallback:text;}
}
