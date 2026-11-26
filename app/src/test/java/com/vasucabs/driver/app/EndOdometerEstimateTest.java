package com.vasucabs.driver.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class EndOdometerEstimateTest {
 @Test public void roadKmAddedToActualStartWithoutFareMargin(){assertEquals("1050",EndOdometerEstimate.reading(1000,50));assertEquals("1012.345",EndOdometerEstimate.reading(1000,12.345));assertEquals("1000",EndOdometerEstimate.reading(1000,0));}
 @Test public void invalidEstimatesAreNeverUsed(){for(double km:new double[]{-1,Double.NaN,Double.POSITIVE_INFINITY,100001})assertThrows(IllegalArgumentException.class,()->EndOdometerEstimate.reading(1000,km));}
}
