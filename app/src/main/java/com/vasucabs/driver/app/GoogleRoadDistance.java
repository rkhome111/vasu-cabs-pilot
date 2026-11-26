package com.vasucabs.driver.app;

import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Compatibility with offices whose backend does not yet expose road-distance. */
final class GoogleRoadDistance {
    private GoogleRoadDistance() {}
    static double estimate(Booking booking,JSONObject trip,JSONObject end) throws Exception {
        if(BuildConfig.GOOGLE_MAPS_API_KEY.isBlank())throw new IOException("Road estimate unavailable.");
        JSONObject start=booking.json.optJSONObject("tripDetails");
        double latitude=start==null?Double.NaN:start.optDouble("startLatitude",Double.NaN);
        double longitude=start==null?Double.NaN:start.optDouble("startLongitude",Double.NaN);
        if(!Double.isFinite(latitude)||!Double.isFinite(longitude)){
            start=trip.optJSONObject("startPoint");
            latitude=start==null?Double.NaN:start.optDouble("latitude",Double.NaN);
            longitude=start==null?Double.NaN:start.optDouble("longitude",Double.NaN);
        }
        if(!Double.isFinite(latitude)||Math.abs(latitude)>90||!Double.isFinite(longitude)||Math.abs(longitude)>180)throw new IOException("Actual trip start location unavailable.");
        String url="https://maps.googleapis.com/maps/api/directions/json?origin="+latitude+","+longitude+"&destination="+end.getDouble("latitude")+","+end.getDouble("longitude")+"&mode=driving&region=in&key="+URLEncoder.encode(BuildConfig.GOOGLE_MAPS_API_KEY,"UTF-8");
        HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();connection.setConnectTimeout(5000);connection.setReadTimeout(10000);
        try{
            if(connection.getResponseCode()!=200)throw new IOException("Google road estimate unavailable.");
            JSONObject result;try(InputStream stream=connection.getInputStream()){result=new JSONObject(new String(SecureStore.readFully(stream),StandardCharsets.UTF_8));}
            if(!"OK".equals(result.optString("status")))throw new IOException("Google could not find a driving route.");
            double road=kilometers(result);
            return Math.max(road,trip.optDouble("rawKm",0));
        }finally{connection.disconnect();}
    }
    static double kilometers(JSONObject response) throws Exception {
        JSONArray legs=response.getJSONArray("routes").getJSONObject(0).getJSONArray("legs");
        if(legs.length()==0)throw new IOException("Google road estimate unavailable.");
        double metres=0;for(int i=0;i<legs.length();i++){double value=legs.getJSONObject(i).getJSONObject("distance").getDouble("value");if(!Double.isFinite(value)||value<0)throw new IOException("Invalid road distance.");metres+=value;}
        double km=metres/1000;if(!Double.isFinite(km)||km>100000)throw new IOException("Invalid road distance.");return km;
    }
}
