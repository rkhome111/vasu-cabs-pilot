package com.vasucabs.driver.app;

import java.math.BigDecimal;

import org.json.*;
import java.net.*;
import java.io.*;
import java.time.*;
import java.util.*;

public class ApiClient {
    public static final class DriverNotRegistered extends IOException {
        public DriverNotRegistered(String message) { super(message); }
    }
    public static final class BookingNotAssigned extends IOException {
        public BookingNotAssigned(String message){super(message);}
    }
    public static final class FareChanged extends IOException {
        public FareChanged(String message){super(message);}
    }
    private final int connectTimeout,readTimeout;
    private final String origin;
    public final boolean demo;
    private final DemoData demoData;
    public ApiClient(String origin,boolean demo,SecureStore store){this(origin,demo,store,15000,20000);}
    public ApiClient(String origin,boolean demo,SecureStore store,int connectTimeout,int readTimeout){this.connectTimeout=connectTimeout;this.readTimeout=readTimeout;this.origin=origin.replaceAll("/$", ""); this.demo=demo; demoData=demo ? new DemoData(store) : null; }
    public Object request(String method, String path, JSONObject body) throws Exception {
        if (demo) return demoData.request(method,path,body);
        URL url = new URL(origin+path);
        boolean emulatorDebug = BuildConfig.DEBUG && "http".equalsIgnoreCase(url.getProtocol()) && "10.0.2.2".equals(url.getHost());
        if (!"https".equalsIgnoreCase(url.getProtocol()) && !emulatorDebug) throw new IOException("The live API requires HTTPS.");
        HttpURLConnection connection=(HttpURLConnection)url.openConnection();
        connection.setConnectTimeout(connectTimeout); connection.setReadTimeout(readTimeout); connection.setRequestMethod(method);
        connection.setInstanceFollowRedirects(false); connection.setRequestProperty("Accept","application/json");
        try {
            if (body != null) {
                connection.setDoOutput(true); connection.setRequestProperty("Content-Type","application/json");
                try (OutputStream out=connection.getOutputStream()) { out.write(body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
            }
            int status=connection.getResponseCode();
            InputStream stream=status>=200 && status<300 ? connection.getInputStream() : connection.getErrorStream();
            String text="";
            if (stream!=null) try (stream) { text=new String(SecureStore.readFully(stream),java.nio.charset.StandardCharsets.UTF_8); }
            Object result;
            try { result=new JSONTokener(text).nextValue(); } catch (JSONException ex) { throw new IOException("API returned an unreadable response (HTTP "+status+")."); }
            if (status<200 || status>=300) {
                String message=result instanceof JSONObject obj ? obj.optString("details",obj.optString("message","Request failed")) : "Request failed";
                if(result instanceof JSONObject obj && "DRIVER_NOT_REGISTERED".equals(obj.optString("code"))) throw new DriverNotRegistered(message);
                if(status==404 && path.startsWith("/api/driver/") && path.contains("/bookings/"))throw new BookingNotAssigned(message);
                if(status==409 && path.startsWith("/api/driver/") && message.toLowerCase(Locale.ROOT).contains("fare") && message.toLowerCase(Locale.ROOT).contains("changed"))throw new FareChanged(message);
                throw new IOException(message+" (HTTP "+status+")");
            }
            return result;
        } finally { connection.disconnect(); }
    }
    public List<JSONObject> cars(String phone) throws Exception {
        String normalized=TripRules.phone(phone);
        if(normalized.isEmpty()) throw new IOException("Enter a valid driver mobile number.");
        Object response=request("POST","/api/driver/login",new JSONObject().put("mobileNo",normalized));
        if(!(response instanceof JSONObject profile) || !normalized.equals(profile.optString("mobileNo"))) throw new IOException("The office did not confirm this driver mobile number.");
        JSONArray rows=profile.optJSONArray("vehicles");
        if(rows==null) throw new IOException("The office returned an incomplete driver profile.");
        List<JSONObject> cars=new ArrayList<>();
        for(int i=0;i<rows.length();i++) {JSONObject car=rows.getJSONObject(i);if(normalized.equals(TripRules.phone(car.optString("driverContactNo"))))cars.add(car);}
        if(cars.isEmpty()) throw new DriverNotRegistered("This mobile number is not linked to a registered car. Please contact the office.");
        return cars;
    }
    public Double roadDistance(Booking booking,String phone,JSONObject point,double trackedKm) throws Exception {
        JSONObject body=new JSONObject(point.toString());body.remove("elapsedRealtimeMillis");
        body.put("vehicleId",Long.parseLong(booking.vehicleId())).put("gpsKilometers",trackedKm);
        Object response;
        try{response=request("POST","/api/driver/"+TripRules.phone(phone)+"/bookings/"+booking.id()+"/road-distance",body);}
        catch(BookingNotAssigned missing){fresh(booking,phone);throw new IOException("Road estimate unavailable. Enter the ending odometer manually.");}
        double km=response instanceof JSONObject row?row.optDouble("estimatedKilometers",Double.NaN):Double.NaN;
        if(!Double.isFinite(km)||km<0||km>100000)throw new IOException("No road distance estimate is available.");return km;
    }
    public record Dashboard(List<JSONObject> cars,List<Booking> bookings) {}
    public Dashboard dashboard(String phone,LocalDate from,LocalDate to) throws Exception {
        List<JSONObject> cars=cars(phone); Map<String,Booking> bookings=new LinkedHashMap<>();
        // Discovery covers all pickup dates; the selected history window controls presentation only.
        search(phone,cars,LocalDate.of(1970,1,1).atStartOfDay(),null,bookings);
        return new Dashboard(cars,new ArrayList<>(bookings.values()));
    }
    public Dashboard reminderBookings(String phone) throws Exception {
        List<JSONObject> cars=cars(phone);Map<String,Booking> rows=new LinkedHashMap<>();
        search(phone,cars,TripRules.today().atStartOfDay(),null,rows);return new Dashboard(cars,new ArrayList<>(rows.values()));
    }
    private void search(String phone,List<JSONObject> cars,LocalDateTime from,LocalDateTime to,Map<String,Booking> destination) throws Exception {
        Set<String> ids=new HashSet<>(); for(JSONObject car:cars) ids.add(car.optString("id"));
        JSONObject filter=new JSONObject().put("fromDate",from.format(TripRules.API_TIME));
        if(to!=null) filter.put("toDate",to.format(TripRules.API_TIME));
        int page=0;
        while(true) {
            Object response=request("POST","/api/driver/"+TripRules.phone(phone)+"/bookings/search?page="+page+"&size=100",filter);
            JSONArray rows=response instanceof JSONArray array ? array : ((JSONObject)response).getJSONArray("content");
            for(int i=0;i<rows.length();i++) {
                Booking booking=new Booking(rows.getJSONObject(i));
                if(ids.contains(booking.vehicleId()) && phone.equals(TripRules.phone(booking.car().optString("driverContactNo")))) destination.put(booking.id(),booking);
            }
            if(response instanceof JSONArray || ((JSONObject)response).optBoolean("last",false) || page+1>=((JSONObject)response).optInt("totalPages",1)) break;
            if(++page>999) throw new IOException("Too many booking pages. Narrow the history date range.");
        }
    }
    public Booking fresh(Booking known,String phone) throws Exception {
        Object response=request("GET","/api/driver/"+TripRules.phone(phone)+"/bookings/"+known.id(),null);
        if(!(response instanceof JSONObject row))throw new IOException("The office returned an incomplete booking.");
        Booking current=new Booking(row);
        if(!known.id().equals(current.id()) || !TripRules.phone(phone).equals(TripRules.phone(current.car().optString("driverContactNo"))))throw new BookingNotAssigned("This booking is no longer assigned to your mobile number. Refresh your trips.");
        return current;
    }
    public Booking update(Booking known,String phone,String status,int amount,String comment) throws Exception {return update(known,phone,status,amount,comment,null);}
    public Booking update(Booking known,String phone,String status,int amount,String comment,Fare quote) throws Exception {
        return updateReviewed(known,phone,status,amount,comment,quote,null);
    }
    public Booking updateReviewed(Booking known,String phone,String status,int amount,String comment,Fare quote,String expectedBookingKey) throws Exception {
        return updateReviewed(known,phone,status,amount,comment,quote,expectedBookingKey,null);
    }
    public Booking updateReviewed(Booking known,String phone,String status,int amount,String comment,Fare quote,String expectedBookingKey,BigDecimal tripExpense) throws Exception {
        if("Completed".equals(status) && (comment==null || comment.trim().isEmpty()))throw new IOException("Payment / collection notes are required to complete the booking.");
        if("Completed".equals(status))comment=CommentRules.truncate(comment.trim(),CommentRules.MAX_LENGTH);
        Booking current=fresh(known,phone);
        if(!current.vehicleId().equals(known.vehicleId())) throw new IOException("The office changed this booking's car. Refresh before continuing.");
        if("Completed".equals(status) && "Completed".equals(current.status()) && current.amount()==amount
                && current.json.optString("comment").contains(comment.trim()) && matchesTripExpense(current,tripExpense)) return current;
        if(expectedBookingKey!=null && !expectedBookingKey.equals(FareReview.bookingKey(current)))throw new FareChanged("Booking fare changed. Checking the latest fare before completing the trip.");
        if(TripRules.terminal(current.status())) throw new IOException("This booking is already "+current.status()+". Refresh your trips.");
        if("InProgress".equals(status) && !"New".equalsIgnoreCase(current.status()) && !"InProgress".equalsIgnoreCase(current.status())) throw new IOException("This booking cannot be started from its current status.");
        if("Completed".equals(status) && !"InProgress".equalsIgnoreCase(current.status()) && !"Payment-due".equalsIgnoreCase(current.status())) throw new IOException("Start this booking before completing it.");
        JSONObject payload=new JSONObject();
        for(String key:new String[]{"from","to","tripType","startTime","endTime","mobileNo","email","fromLatitude","fromLongitude","toLatitude","toLongitude"}) if(current.json.has(key)) payload.put(key,current.json.get(key));
        payload.put("vehicleId",current.vehicleId()).put("status",status);
        payload.put("bookingAmount","InProgress".equals(status) ? current.amount() : amount);
        payload.put("comment","InProgress".equals(status) ? current.json.optString("comment","") : comment.trim());
        if(quote!=null && "Completed".equals(status))payload.put("recalculation",quote.inputs()).put("quotedFare",quote.server());
        if(expectedBookingKey!=null && "Completed".equals(status))payload.put("expectedBookingAmount",known.amount());
        if(tripExpense!=null && "Completed".equals(status))payload.put("tripExpense",tripExpense);
        Object response=request("PUT","/api/driver/"+TripRules.phone(phone)+"/bookings/"+current.id(),payload);
        if(!(response instanceof JSONObject json)) throw new IOException("The server did not confirm the booking update.");
        Booking saved=new Booking(json);
        if(!status.equalsIgnoreCase(saved.status()) || !phone.equals(TripRules.phone(saved.car().optString("driverContactNo")))) throw new IOException("The server did not confirm the requested status and assignment. Refresh before retrying.");
        if("Completed".equals(status) && saved.amount()!=amount) throw new IOException("The server returned a different final amount. Refresh before retrying.");
        if(!matchesTripExpense(saved,tripExpense)) throw new IOException("The server did not confirm the trip expense. Refresh before retrying.");
        return saved;
    }
    private static boolean matchesTripExpense(Booking booking,BigDecimal expense) {
        if(expense==null)return true;
        String saved=booking.json.optString("tripExpense","");
        try{return new BigDecimal(saved).compareTo(expense)==0;}
        catch(NumberFormatException ex){return false;}
    }
    public Booking tripEvent(Booking known,String phone,String event,JSONObject point,double rawKm) throws Exception {
        JSONObject payload=new JSONObject(point.toString()).put("vehicleId",known.vehicleId()).put("gpsKilometers",rawKm);
        payload.remove("elapsedRealtimeMillis");
        Object response=request("POST","/api/driver/"+TripRules.phone(phone)+"/bookings/"+known.id()+"/"+event,payload);
        if(!(response instanceof JSONObject row))throw new IOException("The server did not confirm the trip event.");
        Booking saved=new Booking(row);
        if(!saved.id().equals(known.id()) || !saved.vehicleId().equals(known.vehicleId())
                || !TripRules.phone(phone).equals(TripRules.phone(saved.car().optString("driverContactNo"))))
            throw new IOException("The booking assignment changed. Refresh before continuing.");
        if(("start".equals(event) && !"InProgress".equals(saved.status())) || ("stop".equals(event)
                && !Arrays.asList("InProgress","Payment-due","Completed").contains(saved.status())))
            throw new IOException("The server did not confirm the trip status.");
        JSONObject details=row.optJSONObject("tripDetails");
        String prefix="start".equals(event)?"start":"end";
        if(details==null || details.isNull("start".equals(event)?"startedAt":"stoppedAt")
                || !validCoordinate(details,prefix+"Latitude",90) || !validCoordinate(details,prefix+"Longitude",180))
            throw new IOException("The server did not save the trip coordinates.");
        return saved;
    }
    private static boolean validCoordinate(JSONObject details,String key,double limit){
        double value=details.optDouble(key,Double.NaN);return Double.isFinite(value) && Math.abs(value)<=limit;
    }
    public static String combineComment(String existing,String added) {
        return added==null || "null".equalsIgnoreCase(added.trim())?"":added.trim();
    }
    public record Fare(int booked,double server,int recommended,String type,JSONObject breakdown,JSONObject inputs) {}
    public Fare fareByBooking(Booking booking,String phone,double startKm,double endKm,String actualStart,String actualEnd) throws Exception {
        if(!Double.isFinite(startKm)||!Double.isFinite(endKm)||startKm<0||endKm<startKm)throw new IOException("Check the starting and ending odometer readings.");
        LocalDateTime start=LocalDateTime.parse(actualStart),end=LocalDateTime.parse(actualEnd);
        if(!end.isAfter(start))throw new IOException("Trip end time must be after start time.");
        JSONObject body=new JSONObject().put("bookingId",Long.parseLong(booking.id())).put("startKilometer",startKm).put("endKilometer",endKm)
            .put("startTime",start.format(TripRules.API_TIME)).put("endTime",end.format(TripRules.API_TIME));
        Object response;
        try {response=request("POST","/api/driver/"+TripRules.phone(phone)+"/bookings/"+booking.id()+"/recalculate",body);}
        catch(BookingNotAssigned missing) {
            // A 404 can also mean an older server lacks recalculation. Confirm ownership
            // before allowing the existing-fare fallback; a genuinely removed trip stays blocked.
            Booking latest=fresh(booking,phone);
            if(!latest.vehicleId().equals(booking.vehicleId()) || TripRules.terminal(latest.status()))throw missing;
            throw new IOException("The fare check is unavailable on this server. Existing fare retained.");
        }
        if(!(response instanceof JSONObject result) || !booking.id().equals(result.optString("bookingId")))throw new IOException("The server did not confirm this booking's recalculated fare.");
        double net=result.getDouble("totalFare");int recommended=result.getInt("recommendedAmount");
        if(!Double.isFinite(net)||net<0||recommended<0)throw new IOException("The server returned an invalid fare.");
        return new Fare(booking.amount(),net,recommended,result.getString("type"),result,body);
    }
}
