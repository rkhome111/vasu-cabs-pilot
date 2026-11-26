package com.vasucabs.driver.app;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import org.json.*;

/** Exercises UI and logout only in the isolated package; the host supplies a mock API. */
final class ProfileSettingsDeviceCheck {
    static void run(Instrumentation test) {
        Context context=test.getTargetContext();Bundle result=new Bundle();
        if(!context.getPackageName().endsWith(".locationcheck") || !BuildConfig.API_ROOT.equals("http://10.0.2.2:18090")){
            result.putString("stream","FAIL: profile check requires isolated package and localhost mock API.\n");test.finish(Activity.RESULT_CANCELED,result);return;
        }
        SecureStore store=new SecureStore(context);
        try {
            context.getSharedPreferences("driver-settings",Context.MODE_PRIVATE).edit().clear().commit();
            JSONObject car=new JSONObject().put("id",1).put("registrationNo","LOCATION-CHECK").put("driverName","Location check").put("driverContactNo","9000000001").put("ownerName","Owner");
            store.write(new JSONObject().put("session",new JSONObject().put("phone","9000000001").put("demo",false))
                .put("cars",new JSONArray().put(car)).put("bookings",new JSONArray()).put("idleLocationDisclosureDeclined",true).put("reminderSetupShown",true));
            test.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor(()->hasText(test,"Refresh trips"),10000,"English must be the default.");
            if(hasText(test,"My trips") || hasText(test,"My profile"))throw new AssertionError("Trips/profile tab buttons must be removed.");
            capture(test,"trips-menu-header.png");
            clickDescription(test,"Settings");waitFor(()->hasText(test,"Hello, Location check"),5000,"Driver greeting missing on profile.");
            if(hasText(test,"Owner mobile") || hasText(test,"Save owner contact on this phone"))throw new AssertionError("Owner phone UI must be removed.");
            if(hasText(test,"Settings") || !hasText(test,"Language"))throw new AssertionError("Profile language settings missing.");
            capture(test,"profile-english.png");
            click(test,"हिन्दी");waitFor(()->hasText(test,"नमस्ते, Location check"),10000,"Hindi greeting missing after language change.");
            if(!"hi".equals(AppLanguage.code(context)) || !hasText(test,"भाषा"))throw new AssertionError("Hindi choice was not saved/applied.");
            capture(test,"profile-hindi.png");
            shell(test,"input keyevent KEYCODE_BACK");waitFor(()->hasText(test,"यात्राएँ रीफ़्रेश करें") && !hasText(test,"नमस्ते, Location check"),5000,"Back from Profile must show My trips.");
            shell(test,"input keyevent KEYCODE_BACK");waitFor(()->!inApp(test,context.getPackageName()),5000,"Back from My trips must minimize.");
            context.startActivity(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP));
            waitFor(()->hasText(test,"यात्राएँ रीफ़्रेश करें"),5000,"Saved Hindi choice did not survive reopening.");clickDescription(test,"सेटिंग्स");
            waitFor(()->hasText(test,"नमस्ते, Location check"),5000,"Reopened profile missing.");click(test,"English");
            waitFor(()->hasText(test,"Hello, Location check"),10000,"English switch did not apply.");
            scrollTo(test,"Location notification");click(test,"Location notification");
            waitFor(()->!inApp(test,context.getPackageName()),5000,"Location notification settings did not open.");
            shell(test,"input keyevent KEYCODE_BACK");waitFor(()->hasText(test,"Hello, Location check"),5000,"Returning from notification settings lost profile.");
            // Logout must work even with an unfinished local trip; no trip API is called.
            store.update(state->SecureStore.put(state,"activeTrip",new JSONObject()));
            store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");SecureStore.put(trip,"phone","9000000001");SecureStore.put(trip,"phase","RUNNING");SecureStore.put(trip,"rawKm",12.5);});
            scrollTo(test,"Log out");click(test,"Log out");waitFor(()->hasText(test,"10-digit mobile number"),5000,"Logout must return to login.");
            if(store.read().has("session") || store.read().has("cars") || store.read().has("bookings"))throw new AssertionError("Logout retained login/cache.");
            if(store.read().optJSONObject("driverTripDrafts")==null || store.read().has("activeTrip"))throw new AssertionError("Unfinished trip was not safely parked on logout.");
            if(DriverLocationService.sharing || TripLocationService.tracking)throw new AssertionError("Logout must stop location services.");
            result.putString("stream","PASS: compact header menu without tab buttons, English default, greeting/settings without owner mobile, saved Hindi/English switching, Profile Back to trips, trips Back minimizes, location notification settings shortcut, active-trip logout clears session and returns to login without losing draft. Mock backend only.\n");test.finish(Activity.RESULT_OK,result);
        } catch(Throwable error){result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(error)+"\nVISIBLE: "+describe(test.getUiAutomation().getRootInActiveWindow())+"\n");test.finish(Activity.RESULT_CANCELED,result);}
        finally {DriverLocationService.stop(context);context.stopService(new Intent(context,TripLocationService.class));TripReminderRefreshService.cancel(context);}
    }
    private static void capture(Instrumentation test,String name){try{android.graphics.Bitmap bitmap=test.getUiAutomation().takeScreenshot();try(var out=new java.io.FileOutputStream(new java.io.File(test.getTargetContext().getExternalFilesDir(null),name))){bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}}catch(Exception error){throw new IllegalStateException(error);}}
    private static String describe(AccessibilityNodeInfo node){if(node==null)return "";String value=node.getText()==null?"": "["+node.getText()+", enabled="+node.isEnabled()+", clickable="+node.isClickable()+"]";for(int i=0;i<node.getChildCount();i++)value+=describe(node.getChild(i));return value;}
    private static boolean inApp(Instrumentation test,String name){AccessibilityNodeInfo node=test.getUiAutomation().getRootInActiveWindow();return node!=null && name.equals(String.valueOf(node.getPackageName()));}
    private static AccessibilityNodeInfo find(AccessibilityNodeInfo node,String text){if(node==null)return null;if(text.equals(String.valueOf(node.getText())))return node;for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo found=find(node.getChild(i),text);if(found!=null)return found;}return null;}
    private static boolean hasText(Instrumentation test,String text){return find(test.getUiAutomation().getRootInActiveWindow(),text)!=null;}
    private static AccessibilityNodeInfo findDescription(AccessibilityNodeInfo node,String text){if(node==null)return null;if(text.equals(String.valueOf(node.getContentDescription())))return node;for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo found=findDescription(node.getChild(i),text);if(found!=null)return found;}return null;}
    private static void clickDescription(Instrumentation test,String description){waitFor(()->{AccessibilityNodeInfo node=findDescription(test.getUiAutomation().getRootInActiveWindow(),description);if(node==null || !node.isEnabled())return false;node.performAction(AccessibilityNodeInfo.ACTION_CLICK);return true;},5000,"Cannot click "+description);SystemClock.sleep(300);}
    private static void click(Instrumentation test,String text){waitFor(()->{AccessibilityNodeInfo node=find(test.getUiAutomation().getRootInActiveWindow(),text);if(node==null || !node.isEnabled())return false;node.performAction(AccessibilityNodeInfo.ACTION_CLICK);return true;},5000,"Cannot click "+text);SystemClock.sleep(300);}
    private static void scrollTo(Instrumentation test,String text){for(int i=0;i<8&&!hasText(test,text);i++){scroll(test.getUiAutomation().getRootInActiveWindow());SystemClock.sleep(300);}}
    private static boolean scroll(AccessibilityNodeInfo node){if(node==null)return false;if(node.isScrollable()&&node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))return true;for(int i=0;i<node.getChildCount();i++)if(scroll(node.getChild(i)))return true;return false;}
    private static void shell(Instrumentation test,String command){try(var descriptor=test.getUiAutomation().executeShellCommand(command)){}catch(Exception error){throw new IllegalStateException(error);}SystemClock.sleep(500);}
    private static void waitFor(java.util.function.BooleanSupplier condition,long timeout,String error){long end=SystemClock.elapsedRealtime()+timeout;while(SystemClock.elapsedRealtime()<end){if(condition.getAsBoolean())return;SystemClock.sleep(100);}throw new AssertionError(error);}
}
