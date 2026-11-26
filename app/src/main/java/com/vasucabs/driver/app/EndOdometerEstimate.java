package com.vasucabs.driver.app;
import java.math.BigDecimal;
import java.math.RoundingMode;
final class EndOdometerEstimate {
 private EndOdometerEstimate() {}
 static String reading(double start,double km){if(!Double.isFinite(start)||start<0||!Double.isFinite(km)||km<0||km>100000||start+km>10000000)throw new IllegalArgumentException("Invalid odometer estimate");return BigDecimal.valueOf(start).add(BigDecimal.valueOf(km)).setScale(3,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();}
}
