package com.vasucabs.driver.app;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import org.json.*;
import java.time.Instant;

/** Real ending dialog and completion HTTP request, using only localhost fixtures. */
final class TripClosureDeviceCheck {
    static void run(Instrumentation test,int discount,String choice){
        Context context=test.getTargetContext();Bundle result=new Bundle();
        if(!context.getPackageName().endsWith(".locationcheck") || !BuildConfig.API_ROOT.equals("http://10.0.2.2:18090")){
            result.putString("stream","FAIL: isolated package and localhost API required.\n");test.finish(Activity.RESULT_CANCELED,result);return;
        }
        SecureStore store=new SecureStore(context);
        try {
            context.getSharedPreferences("driver-settings",Context.MODE_PRIVATE).edit().clear().commit();
            JSONObject car=new JSONObject().put("id",1).put("registrationNo","CLOSURE-TEST").put("driverName","Test driver").put("driverContactNo","9000000001");
            String started=Instant.now().minusSeconds(3600).toString();
            JSONObject booking=new JSONObject().put("id",41).put("vehicle",car).put("from","Test pickup").put("to","Test drop")
                .put("startTime",TripRules.today()+"T10:00:00").put("endTime",TripRules.today()+"T23:59:59").put("status","InProgress")
                .put("bookedKilometers",105).put("bookingAmount",2000-discount).put("discountAmount",discount).put("comment",JSONObject.NULL)
                .put("tripDetails",new JSONObject().put("startedAt",started).put("startLatitude",26).put("startLongitude",85).put("startOdometerKilometers",1000));
            JSONObject pending=(JSONObject)new ApiClient(BuildConfig.API_ROOT,false,store).request("GET","/api/driver/9000000001/bookings/42",null);
            JSONObject initial=new JSONObject().put("session",new JSONObject().put("phone","9000000001").put("demo",false))
                .put("cars",new JSONArray().put(car)).put("bookings",new JSONArray().put(booking).put(pending))
                .put("activeTrip",new JSONObject().put("phone","9000000001").put("booking",pending).put("phase","REVIEW")
                    .put("startOdometer","900").put("endOdometer","1000").put("rawKm",100).put("paymentDraft","Earlier payment still pending").put("startedAt",started))
                .put("locationDisclosureAccepted",true).put("idleLocationDisclosureAccepted",true).put("reminderSetupShown",true);
            boolean resetScenario="ACCEPT".equals(choice) && discount==0;
            if(resetScenario){
                JSONObject old=new JSONObject(booking.toString());old.getJSONObject("tripDetails").put("stoppedAt",Instant.now().minusSeconds(1800).toString()).put("endOdometerKilometers",600).put("startOdometerKilometers",500);
                JSONObject pendingDraft=initial.getJSONObject("activeTrip");
                initial.put("bookingTripDrafts",new JSONObject().put("9000000001:42",pendingDraft));
                initial.put("activeTrip",new JSONObject().put("phone","9000000001").put("booking",old).put("phase","STOPPING").put("startOdometer","500").put("endOdometer","600").put("paymentDraft","Old trip notes"));
                booking.put("status","New").put("tripDetails",JSONObject.NULL);
            }
            store.write(initial);
            MainActivity activity=(MainActivity)test.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            click(test,"View trip");
            JSONObject parked=store.read().optJSONObject("bookingTripDrafts");
            if(parked==null || !"Earlier payment still pending".equals(parked.getJSONObject("9000000001:42").optString("paymentDraft")))throw new AssertionError("Payment Due draft blocked current trip or was lost");
            if(resetScenario){
                if(store.read().optJSONObject("activeTrip")!=null)throw new AssertionError("Office reset must retire the earlier stopped trip before Start");
                click(test,"Start trip");
                setInput(test,"Starting odometer, e.g. 10234","1000");click(test,"Start trip");
                waitFor(()->store.read().optJSONObject("activeTrip")!=null && "RUNNING".equals(store.read().optJSONObject("activeTrip").optString("phase")),35000,"Reset booking could not start again");
                JSONObject fresh=store.read().getJSONObject("activeTrip");
                if(!"1000".equals(fresh.optString("startOdometer")) || fresh.has("endOdometer") || fresh.has("paymentDraft"))throw new AssertionError("Restart reused old odometer or payment state");
            }
            scrollTo(test,"105.00 km");
            if(!has(test,"105.00 km") || !has(test,"Total kilometres"))throw new AssertionError("View Trip must show total booked kilometres before ending");
            if(has(test,"Trip start GPS") || has(test,"Trip end GPS") || has(test,"null"))throw new AssertionError("GPS or null comment visible");
            scrollTo(test,"End trip");click(test,"End trip");waitFor(()->has(test,"Ending odometer (km)"),35000,"End odometer dialog missing");
            if(!"UNAVAILABLE_404".equals(choice) && !has(test,"1050"))throw new AssertionError("Road estimate must prefill 1000 + 50 = 1050");
            setInput(test,"Ending odometer, e.g. 10520","");
            click(test,"End trip");if(!has(test,"Ending odometer (km)"))throw new AssertionError("Ending odometer must be mandatory");
            setInput(test,"Ending odometer, e.g. 10520","1100");click(test,"End trip");
            waitFor(()->has(test,"Close booking #41"),35000,"Trip-end review did not open");
            if(!has(test,"Start kilometre") || !has(test,"Total kilometres") || !has(test,TripRules.km(100)))throw new AssertionError("Read-only start/total kilometres missing");
            if(has(test,"Ending odometer (km)") || has(test,"GPS recorded") || has(test,"Trip start GPS") || has(test,"Trip end GPS") || has(test,"null"))throw new AssertionError("Review repeats odometer/GPS/null notes");
            if(has(test,"Calculate final fare"))throw new AssertionError("Manual fare-calculation button must be removed");
            int existing=2000-discount,expected="ACCEPT".equals(choice)?existing+500:existing;
            if("ACCEPT".equals(choice) || "REJECT".equals(choice)){
                scrollTo(test,"Extra fare approval");if(!has(test,"Extra fare approval"))throw new AssertionError("Higher fare comparison missing");
                if(!has(test,TripRules.rupees(existing)) || !has(test,TripRules.rupees(existing+500)))throw new AssertionError("Existing/new net fares missing");
                scrollTo(test,"ACCEPT".equals(choice)?"Accept":"Reject");click(test,"ACCEPT".equals(choice)?"Accept":"Reject");
                waitFor(()->store.read().optJSONObject("activeTrip").optJSONObject("fareReview")!=null && !FareReview.pending(store.read().optJSONObject("activeTrip")),5000,"Fare choice not saved");
                // Leaving and reopening review must retain consent without re-running the calculation.
                scrollTo(test,"Save draft & back to trip");click(test,"Save draft & back to trip");scrollTo(test,"End trip");click(test,"End trip");
                waitFor(()->has(test,"Close booking #41"),5000,"Saved review did not reopen");
                if(has(test,"Extra fare approval"))throw new AssertionError("Saved choice was lost");
            }else if(has(test,"Extra fare approval"))throw new AssertionError("No extra fare should require approval");
            if(FareReview.finalAmount(store.read().getJSONObject("activeTrip"))!=expected)throw new AssertionError("Wrong final fare decision");
            String expense=discount==0?"0":"3001";
            String expenseHint="Defaults to 0";
            scrollToInput(test,expenseHint);
            var expenseField=find(root(test),n->expenseHint.equals(String.valueOf(n.getHintText())));
            if(!"0".equals(String.valueOf(expenseField.getText())))throw new AssertionError("Trip expense should start at zero");
            if(discount!=0)setInput(test,expenseHint,expense);
            else if("REJECT".equals(choice))setInput(test,expenseHint,"");
            scrollToInput(test,"Example: ₹1,000 cash received. ₹800 PhonePe paid to office.");
            setInput(test,"Example: ₹1,000 cash received. ₹800 PhonePe paid to office.","Cash collected for test booking");
            test.runOnMainSync(()->{try{var field=MainActivity.class.getDeclaredField("voiceBookingId");field.setAccessible(true);field.set(activity,"41");Intent voice=new Intent().putStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS,new java.util.ArrayList<>(java.util.List.of("टोल का भुगतान हो गया "+"क".repeat(600))));activity.onActivityResult(31,Activity.RESULT_OK,voice);}catch(Exception error){throw new RuntimeException(error);}});
            String dictated=store.read().optJSONObject("activeTrip").optString("paymentDraft");
            if(dictated.codePointCount(0,dictated.length())!=512 || !dictated.startsWith("टोल का भुगतान हो गया") || dictated.contains("Cash collected"))throw new AssertionError("Voice must replace old text and truncate at 512 before saving");

            clickCompletion(test,activity);click(test,"Complete");
            waitFor(()->has(test,"Booking completed"),15000,"Automatic-fare completion failed");
            JSONObject saved=store.read().getJSONArray("tripReceipts").getJSONObject(0).getJSONObject("booking");
            if(saved.getInt("id")!=41 || !"Completed".equals(saved.getString("status")) || saved.getInt("bookingAmount")!=expected
                || saved.getJSONObject("tripDetails").getDouble("drivenKilometers")!=100 || saved.getInt("discountAmount")!=discount
                || saved.getDouble("tripExpense")!=Double.parseDouble(expense)
                || !saved.getString("comment").contains("टोल का भुगतान हो गया") || saved.getString("comment").contains("null"))throw new AssertionError("Saved booking fields differ");
            if("REJECT".equals(choice) && !saved.getString("comment").contains(FareReview.DENIED))throw new AssertionError("Required denial comment missing");
            result.putString("stream","PASS: "+choice+" discount "+discount+"; mandatory ending odometer, automatic fare check, durable consent, final fare "+expected+", saved 100 km and comment, no manual Calculate button. Localhost only.\n");
            test.finish(Activity.RESULT_OK,result);
        }catch(Throwable error){result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(error)+"\nVISIBLE: "+describe(test.getUiAutomation().getRootInActiveWindow())+"\n");test.finish(Activity.RESULT_CANCELED,result);}
        finally {DriverLocationService.stop(context);context.stopService(new Intent(context,TripLocationService.class));TripReminderRefreshService.cancel(context);}
    }
    private static AccessibilityNodeInfo find(AccessibilityNodeInfo node,java.util.function.Predicate<AccessibilityNodeInfo> match){if(node==null)return null;if(node.isVisibleToUser()&&match.test(node))return node;for(int i=0;i<node.getChildCount();i++){var found=find(node.getChild(i),match);if(found!=null)return found;}return null;}
    private static AccessibilityNodeInfo root(Instrumentation test){return test.getUiAutomation().getRootInActiveWindow();}
    private static boolean has(Instrumentation test,String text){return find(root(test),n->n.getText()!=null&&text.equalsIgnoreCase(n.getText().toString()))!=null;}
    private static void clickCompletion(Instrumentation test,Activity activity){
        waitFor(()->{
            boolean[] clicked={false};
            test.runOnMainSync(()->{
                var matches=new java.util.ArrayList<View>();
                activity.getWindow().getDecorView().findViewsWithText(matches,"Complete booking",View.FIND_VIEWS_WITH_TEXT);
                for(View view:matches){
                    if(view instanceof Button button && "Complete booking".contentEquals(button.getText()) && button.isShown() && button.isEnabled()){
                        clicked[0]=button.performClick();
                        break;
                    }
                }
            });
            return clicked[0];
        },10000,"Completion button unavailable");
        test.waitForIdleSync();
    }
    private static void click(Instrumentation test,String text){waitFor(()->{var node=find(root(test),n->n.isClickable()&&n.isEnabled()&&text.equalsIgnoreCase(String.valueOf(n.getText())));return node!=null&&node.performAction(AccessibilityNodeInfo.ACTION_CLICK);},10000,"Cannot click "+text);SystemClock.sleep(250);}
    private static void setInput(Instrumentation test,String hint,String value){waitFor(()->{var node=find(root(test),n->"android.widget.EditText".contentEquals(n.getClassName())&&hint.equals(String.valueOf(n.getHintText())));if(node==null)return false;Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args);},5000,"Cannot enter "+hint);}
    private static void scrollToInput(Instrumentation test,String hint){for(int i=0;i<10;i++){if(find(root(test),n->hint.equals(String.valueOf(n.getHintText())))!=null)return;scroll(root(test));SystemClock.sleep(200);}throw new AssertionError("Input missing: "+hint);}
    private static void scrollTo(Instrumentation test,String text){for(int i=0;i<10&&!has(test,text);i++){scroll(root(test));SystemClock.sleep(200);}}
    private static boolean scroll(AccessibilityNodeInfo node){if(node==null)return false;if(node.isScrollable()&&node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))return true;for(int i=0;i<node.getChildCount();i++)if(scroll(node.getChild(i)))return true;return false;}
    private static String describe(AccessibilityNodeInfo node){if(node==null)return "";String out="["+node.getText()+"]";for(int i=0;i<node.getChildCount();i++)out+=describe(node.getChild(i));return out;}
    private static void waitFor(java.util.function.BooleanSupplier condition,long timeout,String message){long end=SystemClock.elapsedRealtime()+timeout;while(SystemClock.elapsedRealtime()<end){if(condition.getAsBoolean())return;SystemClock.sleep(100);}throw new AssertionError(message);}
}
