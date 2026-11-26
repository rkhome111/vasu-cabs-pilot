package com.vasucabs.driver.app;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class TripRules {
    private TripRules() {}
    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    public static final DateTimeFormatter API_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    public static LocalDate today() { return LocalDate.now(ZONE); }
    public static String now() { return LocalDateTime.now(ZONE).format(API_TIME); }
    public static String phone(String input) {
        String value = input == null ? "" : input.replaceAll("\\D", "");
        if (value.length() == 12 && value.startsWith("91")) value = value.substring(2);
        return value.matches("[6-9][0-9]{9}") ? value : "";
    }
    public static boolean terminal(String status) { return "Completed".equalsIgnoreCase(status) || "Cancelled".equalsIgnoreCase(status); }
    public static boolean roundTrip(String type) { return !"oneway".equalsIgnoreCase(type) && !"one_way".equalsIgnoreCase(type); }
    public static double billableKm(double rawKm) {
        if (!Double.isFinite(rawKm) || rawKm < 0) throw new IllegalArgumentException("Enter a valid driven distance.");
        return rawKm * 1.05;
    }
    public static double fareInputKm(double rawKm, String type) { return billableKm(rawKm) / (roundTrip(type) ? 2 : 1); }
    public static int recommendedFare(int booked, double calculated) {
        if (!Double.isFinite(calculated) || calculated < 0 || calculated > Integer.MAX_VALUE) throw new IllegalArgumentException("Invalid fare returned by server.");
        return Math.max(booked, (int)Math.round(calculated));
    }
    public static int amount(String input) {
        if (input == null || !input.trim().matches("[0-9]{1,10}")) throw new IllegalArgumentException("Enter a whole-rupee amount, zero or above.");
        try { return Integer.parseInt(input.trim()); } catch (NumberFormatException ex) { throw new IllegalArgumentException("Amount is too large."); }
    }
    public static int group(String status, LocalDateTime start, LocalDateTime end, LocalDate today, LocalDate from, LocalDate to) {
        if ("Completed".equalsIgnoreCase(status)) return inRange(start.toLocalDate(), from, to) ? 3 : -1;
        if ("Cancelled".equalsIgnoreCase(status)) return inRange(start.toLocalDate(), from, to) ? 4 : -1;
        if (!start.toLocalDate().isAfter(today) && !end.toLocalDate().isBefore(today)) return 0;
        if (start.toLocalDate().isAfter(today)) return 1;
        return 2;
    }
    private static boolean inRange(LocalDate day, LocalDate from, LocalDate to) { return !day.isBefore(from) && !day.isAfter(to); }
    public static String km(double km) { return String.format(Locale.ENGLISH, "%.2f km", km); }
    public static String rupees(double amount) { return String.format(Locale.ENGLISH, "₹ %,.0f", amount); }
    public record Fix(double lat, double lon, double accuracy, long elapsedMs) {}
    public record Segment(double metres, boolean accept, boolean gap) {}
    public static Segment segment(Fix last, Fix next) {
        return segment(last,next,last==null?0:last.elapsedMs);
    }
    public static Segment segment(Fix last, Fix next,long lastSampleElapsed) {
        if (next == null || !Double.isFinite(next.lat) || !Double.isFinite(next.lon) || Math.abs(next.lat) > 90 || Math.abs(next.lon) > 180 || !Double.isFinite(next.accuracy) || next.accuracy < 0 || next.accuracy > 40) return new Segment(0, false, false);
        if (last == null) return new Segment(0, true, false);
        long duration = next.elapsedMs - last.elapsedMs;
        if (duration <= 0) return new Segment(0, false, false);
        if (next.elapsedMs-lastSampleElapsed > 120000) return new Segment(0, true, true);
        double p = Math.PI / 180, dlat = (next.lat-last.lat)*p, dlon = (next.lon-last.lon)*p;
        double a = Math.sin(dlat/2)*Math.sin(dlat/2) + Math.cos(last.lat*p)*Math.cos(next.lat*p)*Math.sin(dlon/2)*Math.sin(dlon/2);
        double metres = 6371000 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0,1-a)));
        if (metres / (duration/1000.0) > 55.6) return new Segment(0, false, true);
        if (metres < Math.max(5, Math.max(last.accuracy, next.accuracy)*0.5)) return new Segment(0, false, false);
        return new Segment(metres, true, false);
    }
}
