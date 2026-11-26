package com.vasucabs.driver.app;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class GoogleRoadDistanceTest {
 @Test public void sumsRoadLegsWithoutBillingMargin() throws Exception {JSONObject response=new JSONObject("{\"routes\":[{\"legs\":[{\"distance\":{\"value\":30000}},{\"distance\":{\"value\":20000}}]}]}");assertEquals(50,GoogleRoadDistance.kilometers(response),0);}
 @Test public void noRouteNeverBecomesZeroKilometres(){assertThrows(Exception.class,()->GoogleRoadDistance.kilometers(new JSONObject("{\"routes\":[]}")));assertThrows(Exception.class,()->GoogleRoadDistance.kilometers(new JSONObject("{\"routes\":[{\"legs\":[]}]}")));}
}
