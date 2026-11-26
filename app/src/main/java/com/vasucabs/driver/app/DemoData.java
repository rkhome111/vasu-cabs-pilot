package com.vasucabs.driver.app;

import org.json.*;
import java.time.*;
import java.util.*;

final class DemoData {
    private final JSONArray cars=new JSONArray();
    private final List<JSONObject> bookings=new ArrayList<>();
    private final SecureStore store;
    DemoData(SecureStore store) {
        this.store=store;
        try {
            JSONObject car=new JSONObject().put("id",1).put("registrationNo","BR06PG0533").put("type","MINI").put("ownerName","Vasu Cabs Fleet").put("driverName","Arjun Kumar").put("driverContactNo","9000000001").put("location","Darbhanga");
            cars.put(car);
            add(101,"Darbhanga Airport","Muzaffarpur",TripRules.today().atTime(10,0),"New",1800,car);
            add(102,"Darbhanga Station","Patna Airport",TripRules.today().plusDays(1).atTime(7,30),"New",2800,car);
            add(103,"Laheriasarai","Samastipur",TripRules.today().atTime(6,0),"Completed",1400,car);
            add(104,"Patna","Darbhanga",TripRules.today().minusDays(3).atTime(12,0),"Completed",3100,car);
            JSONArray saved=store.read().optJSONArray("demoRows");
            if(saved!=null) {bookings.clear();for(int i=0;i<saved.length();i++)bookings.add(saved.getJSONObject(i));}
        } catch (JSONException ex) { throw new IllegalStateException(ex); }
    }
    private void add(int id,String from,String to,LocalDateTime start,String status,int amount,JSONObject car) throws JSONException {
        bookings.add(new JSONObject().put("id",id).put("from",from).put("to",to).put("startTime",start.format(TripRules.API_TIME)).put("endTime",start.plusHours(4).format(TripRules.API_TIME)).put("status",status).put("bookingAmount",amount).put("mobileNo","9000000002").put("tripType","ONE_WAY").put("type","MINI").put("vehicle",car).put("comment","Please call before pickup."));
    }
    synchronized Object request(String method,String path,JSONObject body) throws Exception {
        if(path.equals("/api/driver/login")) return new JSONObject().put("mobileNo",body.getString("mobileNo")).put("driverName","Arjun Kumar").put("vehicles",cars);
        if(path.startsWith("/api/driver/") && path.contains("/bookings/search")) {
            JSONArray result=new JSONArray();
            LocalDateTime from=LocalDateTime.parse(body.getString("fromDate"));
            LocalDateTime to=body.has("toDate")?LocalDateTime.parse(body.getString("toDate")):null;
            for(JSONObject row:bookings) {
                LocalDateTime start=LocalDateTime.parse(row.getString("startTime")),end=LocalDateTime.parse(row.getString("endTime"));
                if(to==null ? !start.isBefore(from) : !end.isBefore(from) && !start.isAfter(to)) result.put(new JSONObject(row.toString()));
            }
            return new JSONObject().put("content",result).put("totalPages",1).put("last",true);
        }
        if(path.startsWith("/api/driver/") && path.contains("/bookings/") && method.equals("POST") && (path.endsWith("/start") || path.endsWith("/stop"))) {
            String[] parts=path.split("/");String id=parts[parts.length-2];boolean starting=path.endsWith("/start");
            for(JSONObject row:bookings)if(row.optString("id").equals(id)){
                JSONObject details=row.optJSONObject("tripDetails");if(details==null){details=new JSONObject();row.put("tripDetails",details);}
                String prefix=starting?"start":"end";
                details.put(prefix+"Latitude",body.get("latitude")).put(prefix+"Longitude",body.get("longitude")).put(starting?"startedAt":"stoppedAt",body.get("observedAt")).put("gpsKilometers",body.optDouble("gpsKilometers",0));
                if(starting){row.put("status","InProgress");if(body.has("odometerKilometers"))details.put("startOdometerKilometers",body.get("odometerKilometers"));}
                else if(body.has("odometerKilometers")){
                    details.put("endOdometerKilometers",body.get("odometerKilometers"));
                    if(body.has("startOdometerKilometers"))details.put("startOdometerKilometers",body.get("startOdometerKilometers"));
                    if(details.has("startOdometerKilometers"))details.put("drivenKilometers",body.getDouble("odometerKilometers")-details.getDouble("startOdometerKilometers"));
                }
                JSONArray all=new JSONArray();for(JSONObject item:bookings)all.put(item);store.update(state->SecureStore.put(state,"demoRows",all));return new JSONObject(row.toString());
            }
        }
        if(path.startsWith("/api/driver/") && path.contains("/bookings/") && method.equals("GET")) {
            String id=path.substring(path.lastIndexOf('/')+1);
            for(JSONObject row:bookings)if(row.optString("id").equals(id))return new JSONObject(row.toString());
        }
        if(path.startsWith("/api/driver/") && path.contains("/bookings/") && method.equals("PUT")) {
            String id=path.substring(path.lastIndexOf('/')+1);
            for(JSONObject row:bookings) if(row.optString("id").equals(id)) {
                for(Iterator<String> keys=body.keys();keys.hasNext();) {String key=keys.next();if(!key.equals("vehicleId")) row.put(key,body.get(key));}
                JSONArray all=new JSONArray();for(JSONObject item:bookings)all.put(item);
                store.update(state->SecureStore.put(state,"demoRows",all));
                return new JSONObject(row.toString());
            }
        }
        if(path.equals("/api/calculate-fare")) return new JSONArray().put(new JSONObject().put("totalFare",500+body.getDouble("oneSideDistance")*14).put("breakup",new JSONObject().put("type","MINI")));
        throw new IllegalStateException("Unknown demo request");
    }
}
