package com.vasucabs.driver.app;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.*;

/** Presentation and odometer rules are independent of the saved meter's local phase. */
final class BookingUiRules {
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("dd MMM yyyy, h:mm a",Locale.ENGLISH);
    private static final Pattern ISO_TIME=Pattern.compile("\\b\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d{1,9})?)?(?:Z|[+-]\\d{2}:\\d{2})?");
    private BookingUiRules() {}
    static boolean startVisible(String status) { return status!=null && "New".equalsIgnoreCase(status.trim()); }
    static boolean endVisible(String status) { return status!=null && "InProgress".equalsIgnoreCase(status.trim()); }
    static String time(String raw) {
        if(raw==null || raw.isBlank() || "null".equals(raw))return "Not available";
        try{return Instant.parse(raw).atZone(TripRules.ZONE).format(TIME);}catch(Exception ignored){}
        try{return OffsetDateTime.parse(raw).atZoneSameInstant(TripRules.ZONE).format(TIME);}catch(Exception ignored){}
        try{return LocalDateTime.parse(raw).format(TIME);}catch(Exception ignored){}
        return "Not available";
    }
    static double odometer(String text) {
        try {double value=Double.parseDouble(text.trim());if(!Double.isFinite(value) || value<0 || value>10000000)throw new NumberFormatException();return value;}
        catch(Exception ex){throw new IllegalArgumentException("Enter the car's odometer reading, zero or above.");}
    }
    static double driven(String start,String end) {
        double difference=odometer(end)-odometer(start);
        if(difference<0)throw new IllegalArgumentException("Ending odometer must be at least the starting reading.");
        if(difference>100000)throw new IllegalArgumentException("Check the odometer readings; trip distance is too large.");
        return difference;
    }
    static String visibleNotes(String notes) {
        if(notes==null || notes.isBlank() || "null".equalsIgnoreCase(notes.trim()))return "";
        String clean=notes.replaceAll("(?i)\\s*\\(\\+?\\s*5\\s*%\\s*once\\)", "")
                .replaceAll("(?i)\\+?5\\s*%\\s*(?:uplift|up|once)", "");
        Matcher matcher=ISO_TIME.matcher(clean);StringBuffer formatted=new StringBuffer();
        while(matcher.find())matcher.appendReplacement(formatted,Matcher.quoteReplacement(time(matcher.group())));
        matcher.appendTail(formatted);return formatted.toString();
    }
}
