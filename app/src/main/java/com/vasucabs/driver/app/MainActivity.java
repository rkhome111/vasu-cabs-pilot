package com.vasucabs.driver.app;

import android.Manifest;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.core.content.ContextCompat;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends ComponentActivity {
    static volatile boolean visible;
    private static final int GREEN=Color.rgb(10,91,56), DARK=Color.rgb(7,55,37), LIME=Color.rgb(186,231,103), INK=Color.rgb(27,43,34), MUTED=Color.rgb(98,112,102), BG=Color.rgb(245,247,243), LINE=Color.rgb(224,232,222);
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private SecureStore store; private ApiClient api;
    private String phone=""; private boolean demo,busy;
    private List<JSONObject> cars=new ArrayList<>(); private List<Booking> bookings=new ArrayList<>();
    private LocalDate from=TripRules.today().withDayOfMonth(1),to=from.withDayOfMonth(from.lengthOfMonth());
    private LinearLayout root,body; private ProgressBar progress; private TextView errorLine,meterRaw,meterBillable,meterSignal,meterDistanceLabel;
    private EditText loginPhone; private Booking selected,pendingStart;
    private String page="login",tab="trips";
    private EditText paymentNote;
    private EditText tripExpense;
    private TextView finalAmount;
    private String voiceBookingId="";
    private boolean receiverRegistered,locationDisclosureShowing,returningFromReminderSettings;
    private String reminderBookingId="";
    private final BroadcastReceiver meterUpdates=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){refreshMeter();}};
    private final Runnable clock=new Runnable(){@Override public void run(){refreshMeter();handler.postDelayed(this,3000);}};
    private final Runnable bookingRefresh=new Runnable(){@Override public void run(){if(!phone.isEmpty() && !busy && !locationDisclosureShowing)refresh(true);handler.postDelayed(this,NewBookingRules.INTERVAL_MILLIS);}};
    private DateTimeFormatter display;
    private DateTimeFormatter dayDisplay;

    @Override protected void attachBaseContext(Context context){super.attachBaseContext(AppLanguage.wrap(context));}
    @Override protected void onSaveInstanceState(Bundle state){state.putString("voiceBookingId",voiceBookingId);state.putString("selectedTab",tab);state.putString("historyFrom",from.toString());state.putString("historyTo",to.toString());super.onSaveInstanceState(state);}
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);display=DateTimeFormatter.ofPattern("dd MMM yyyy, h:mm a",AppLanguage.locale(this));dayDisplay=DateTimeFormatter.ofPattern("dd MMM yyyy",AppLanguage.locale(this));
        if(saved!=null){voiceBookingId=saved.getString("voiceBookingId","");tab=saved.getString("selectedTab","trips");from=LocalDate.parse(saved.getString("historyFrom",from.toString()));to=LocalDate.parse(saved.getString("historyTo",to.toString()));}
        reminderBookingId=getIntent().getStringExtra(TripReminders.OPEN_BOOKING); store=new SecureStore(this);
        getOnBackPressedDispatcher().addCallback(this,new OnBackPressedCallback(true){@Override public void handleOnBackPressed(){navigateBack();}});
        try {
            JSONObject state=store.read();JSONObject session=state.optJSONObject("session");
            if(session!=null && session.optBoolean("demo") && !BuildConfig.DEMO_ENABLED){
                stopService(new Intent(this,TripLocationService.class));
                store.update(data->{data.remove("session");data.remove("cars");data.remove("bookings");data.remove("demoRows");JSONObject trip=data.optJSONObject("activeTrip");if(trip!=null && trip.optBoolean("demo"))data.remove("activeTrip");});
                state=store.read();session=null;
            }
            if(session!=null) {
                phone=TripRules.phone(session.optString("phone"));demo=session.optBoolean("demo");
                cars=jsonList(state.optJSONArray("cars"));for(JSONObject row:jsonList(state.optJSONArray("bookings")))bookings.add(new Booking(row));
            }
            api=new ApiClient(BuildConfig.API_ROOT,demo,store);TripReminders.sync(this,true);
            if(phone.isEmpty())login();else {home();refresh();}
        } catch(Exception ex) { fatal(ex.getMessage()); }
    }
    @Override public void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);reminderBookingId=intent.getStringExtra(TripReminders.OPEN_BOOKING);if(!phone.isEmpty() && !busy)refresh();}
    @Override public void onResume(){super.onResume();visible=true;if(!receiverRegistered){ContextCompat.registerReceiver(this,meterUpdates,new IntentFilter(TripLocationService.CHANGED),ContextCompat.RECEIVER_NOT_EXPORTED);receiverRegistered=true;}handler.post(clock);handler.removeCallbacks(bookingRefresh);handler.post(bookingRefresh);if(!phone.isEmpty() && !demo)DriverLocationService.start(this);
        if(root!=null)root.post(()->{try{TripReminders.sync(this);if(returningFromReminderSettings){returningFromReminderSettings=false;if(page.equals("home"))home();locationReporting();}JSONObject trip=active();if(!demo && !phone.isEmpty() && trip!=null && "RUNNING".equals(trip.optString("phase")) && !TripLocationService.tracking && store.read().optBoolean("locationDisclosureAccepted") && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED){store.update(state->{JSONObject current=state.optJSONObject("activeTrip");if(current!=null)SecureStore.put(current,"gpsGap",true);});startMeter();}}catch(Exception ex){showError(ex);}});
    }
    @Override public void onPause(){visible=false;if(page.equals("close")){try{saveCloseDraft();}catch(Exception ignored){/* Keep the last safely persisted draft; do not overwrite it. */}}handler.removeCallbacks(clock);handler.removeCallbacks(bookingRefresh);super.onPause();}
    @Override public void onDestroy(){if(receiverRegistered)unregisterReceiver(meterUpdates);handler.removeCallbacks(clock);worker.shutdown();super.onDestroy();}
    private void navigateBack(){if(busy){toast(getString(R.string.ui_please_wait_for_the_current_update));return;}if(page.equals("close"))saveCloseDraft();if(!phone.isEmpty() && (!page.equals("home") || tab.equals("profile"))){tab="trips";home();}else moveTaskToBack(true);}

    private void shell(String title,String subtitle,boolean back) {
        meterRaw=null;meterBillable=null;meterSignal=null;
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        if(Build.VERSION.SDK_INT>=30){
            root.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;
            });
            getWindow().setDecorFitsSystemWindows(false);
        }else root.setOnApplyWindowInsetsListener((v,insets)->{v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        boolean signedIn=!phone.isEmpty();
        LinearLayout head=column();head.setPadding(dp(signedIn?16:22),dp(signedIn?8:18),dp(signedIn?12:22),dp(signedIn?8:20));head.setBackgroundColor(DARK);
        if(signedIn){
            LinearLayout bar=row();
            if(back || (page.equals("home") && tab.equals("profile"))){
                ImageButton go=headerIcon(R.drawable.ic_back,getString(R.string.header_back),false,this::navigateBack);bar.addView(go,new LinearLayout.LayoutParams(dp(40),dp(48)));gap(bar,4);
            }
            ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.vasu_brand_logo);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setPadding(dp(2),dp(2),dp(2),dp(2));logo.setBackground(shape(Color.WHITE,14));logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);bar.addView(logo,new LinearLayout.LayoutParams(dp(28),dp(28)));gap(bar,9);
            LinearLayout brand=column();TextView name=text(getString(R.string.header_brand),17,Color.WHITE);name.setTypeface(null,Typeface.BOLD);brand.addView(name);brand.addView(text(getString(R.string.header_partner),11,0xffd3e4d8));addWeighted(bar,brand);
            ImageButton settings=headerIcon(R.drawable.ic_menu,getString(R.string.ui_settings),true,this::openProfile);bar.addView(settings,new LinearLayout.LayoutParams(dp(48),dp(48)));head.addView(bar);
            if(!page.equals("home")){TextView heading=text(title,20,Color.WHITE);heading.setTypeface(null,Typeface.BOLD);heading.setPadding(dp(4),dp(8),dp(4),dp(4));head.addView(heading);TextView sub=text(subtitle,12,0xffd3e4d8);sub.setPadding(dp(4),0,dp(4),dp(4));head.addView(sub);}
        }else{
            head.addView(text(getString(R.string.ui_vasu_cabs_driver_partner),11,LIME));
            TextView heading=text(title,27,Color.WHITE);heading.setTypeface(null,Typeface.BOLD);heading.setPadding(0,dp(8),0,dp(4));head.addView(heading);
            head.addView(text(subtitle,13,0xffd3e4d8));
        }
        root.addView(head);
        if(demo){TextView demoLabel=text(getString(R.string.ui_demo_sample_trips_only_no_live_booking_updates),12,GREEN);demoLabel.setPadding(dp(20),dp(10),dp(20),dp(10));demoLabel.setBackgroundColor(Color.rgb(232,244,212));root.addView(demoLabel);}
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setVisibility(View.GONE);root.addView(progress,new LinearLayout.LayoutParams(-1,dp(3)));
        errorLine=text("",13,Color.rgb(164,42,34));errorLine.setPadding(dp(20),dp(8),dp(20),dp(8));errorLine.setVisibility(View.GONE);root.addView(errorLine);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);body=column();body.setPadding(dp(18),dp(20),dp(18),dp(24));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);root.requestApplyInsets();
    }
    private void login(){page="login";shell(getString(R.string.ui_your_road_your_partner),getString(R.string.ui_sign_in_to_view_the_trips_assigned_to_your_car),false);
        LinearLayout intro=card();intro.addView(text(getString(R.string.ui_welcome_driver_partner),21,INK));space(intro,8);intro.addView(text(getString(R.string.ui_use_the_mobile_number_registered_with_the_vasu_cabs_office),14,MUTED));space(intro,22);
        intro.addView(label(getString(R.string.ui_mobile_number)));loginPhone=input(getString(R.string.ui_10_digit_mobile_number),InputType.TYPE_CLASS_PHONE);loginPhone.setContentDescription(getString(R.string.ui_driver_mobile_number));intro.addView(loginPhone);space(intro,16);
        intro.addView(button(getString(R.string.ui_continue),true,()->{
            String number=TripRules.phone(loginPhone.getText().toString());if(number.isEmpty()){loginPhone.setError(getString(R.string.ui_enter_a_valid_indian_mobile_number));return;}
            demo=false;api=new ApiClient(BuildConfig.API_ROOT,false,store);signIn(number);
        }));space(intro,12);intro.addView(text(getString(R.string.ui_your_registered_number_keeps_you_signed_in_on_this_phone_no_password_i),12,MUTED));body.addView(intro);space(body,18);
        if(BuildConfig.DEMO_ENABLED){body.addView(button(getString(R.string.ui_explore_demo),false,()->{demo=true;api=new ApiClient(BuildConfig.API_ROOT,true,store);signIn("9000000001");}));space(body,18);}
        body.addView(text(getString(R.string.ui_need_your_number_linked_to_a_car),13,MUTED));body.addView(button(getString(R.string.ui_call_vasu_cabs_office),false,()->dial("9650313516")));
    }
    private void signIn(String number){task(getString(R.string.ui_checking_your_registered_car),()->api.cars(number),value->{
        phone=number;cars=value;
        store.update(state->{SecureStore.put(state,"session",object("phone",phone,"demo",demo));DriverSessionState.restoreTrip(state,phone);SecureStore.put(state,"cars",array(cars));SecureStore.put(state,"bookings",new JSONArray());});
        home();refresh();
    });}
    private void home(){page="home";selected=null;tab=tab.equals("profile")?"profile":"trips";String name=cars.isEmpty()?getString(R.string.ui_driver):cars.get(0).optString("driverName",getString(R.string.ui_driver));
        shell(tab.equals("profile")?getString(R.string.hello_driver,name):getString(R.string.ui_my_trips),tab.equals("profile")?getString(R.string.ui_your_registered_car_and_contact_details):TripRules.today().format(dayDisplay)+getString(R.string.ui_your_live_trip_dashboard),false);
        if(tab.equals("profile")){profile();return;}
        LinearLayout toolbar=row();addWeighted(toolbar,text(getString(R.string.ui_today)+TripRules.today().format(dayDisplay),12,MUTED));toolbar.addView(button(getString(R.string.ui_refresh_trips),false,()->refresh()),new LinearLayout.LayoutParams(dp(122),-2));body.addView(toolbar);space(body,16);
        List<Booking> rows=new ArrayList<>(bookings);
        JSONObject current=active();
        // Keep an earlier running trip reachable through its regular booking card.
        if(current!=null && phone.equals(current.optString("phone"))){
            Booking cached=new Booking(current.optJSONObject("booking"));
            if(rows.stream().noneMatch(booking->booking.id().equals(cached.id())))rows.add(cached);
        }
        rows.sort((a,b)->{int ga=group(a),gb=group(b);if(ga!=gb)return Integer.compare(ga,gb);int cmp=a.start().compareTo(b.start());return ga>=2?-cmp:cmp;});
        String[] titles={getString(R.string.ui_today_s_bookings),getString(R.string.ui_upcoming_trips),getString(R.string.ui_earlier_open_bookings),getString(R.string.ui_completed_bookings),getString(R.string.ui_cancelled_bookings)};
        int shown=0;
        for(int group=0;group<5;group++){
            if(group==3){
        LinearLayout range=card();range.setPadding(dp(14),dp(12),dp(14),dp(12));TextView historyTitle=text(getString(R.string.ui_booking_history),16,INK);historyTitle.setTypeface(null,Typeface.BOLD);range.addView(historyTitle);range.addView(text(getString(R.string.ui_completed_trips_pickup_date_range),11,MUTED));space(range,8);
        LinearLayout dates=row();addWeighted(dates,button(from.format(dayDisplay),false,()->pickDate(true)));gap(dates,8);addWeighted(dates,button(to.format(dayDisplay),false,()->pickDate(false)));range.addView(dates);space(range,8);
        LinearLayout filters=row();addWeighted(filters,button(getString(R.string.ui_today_alt),false,()->{from=to=TripRules.today();home();refresh();}));gap(filters,8);addWeighted(filters,button(getString(R.string.ui_refresh_trips),true,()->refresh()));range.addView(filters);body.addView(range);space(body,14);
            }
            final int which=group;List<Booking> section=new ArrayList<>();for(Booking b:rows)if(group(b)==which)section.add(b);
            if(section.isEmpty()){
                if(group==0){heading(getString(R.string.ui_today_s_bookings_0));LinearLayout empty=card();empty.addView(text(getString(R.string.ui_no_bookings_for_today),18,INK));empty.addView(text(getString(R.string.ui_upcoming_assigned_trips_appear_below_use_refresh_trips_to_check_for_ne),13,MUTED));body.addView(empty);space(body,18);}
                continue;
            }
            heading(titles[group]+"  ·  "+section.size());
            LocalDate previousDay=null;
            for(Booking booking:section){
                if(group==1 && !booking.start().toLocalDate().equals(previousDay)){
                    TextView day=text(booking.start().toLocalDate().format(dayDisplay),13,GREEN);day.setTypeface(null,Typeface.BOLD);day.setPadding(0,0,0,dp(10));body.addView(day);previousDay=booking.start().toLocalDate();
                }
                bookingCard(booking);shown++;
            }
            space(body,12);
        }
        space(body,12);body.addView(text(getString(R.string.ui_office_support_9650313516_9470717201),12,MUTED));
    }
    private int group(Booking b){try{return TripRules.group(b.status(),b.start(),b.end(),TripRules.today(),from,to);}catch(Exception ex){return -1;}}
    private LinearLayout bookingSurface(Booking booking){LinearLayout item=card();if(BookingUiRules.endVisible(booking.status())){GradientDrawable fill=shape(0xffe4f3e7,18);fill.setStroke(dp(1),0xff8fbea0);item.setBackground(fill);}return item;}
    private void bookingCard(Booking b){if(TripRules.terminal(b.status())){historyBookingCard(b);return;}LinearLayout item=bookingSurface(b);LinearLayout line=row();TextView id=text("#"+b.id()+"  ·  "+b.car().optString("registrationNo"),13,MUTED);addWeighted(line,id);TextView badge=text(statusLabel(b.status()),11,"Completed".equals(b.status())?GREEN:INK);badge.setPadding(dp(9),dp(5),dp(9),dp(5));badge.setBackground(shape(BookingUiRules.endVisible(b.status())?0xffbde1c6:0xffeef2eb,10));line.addView(badge);item.addView(line);space(item,12);
        TextView route=text(b.route(),18,INK);route.setTypeface(null,Typeface.BOLD);item.addView(route);space(item,9);item.addView(text(b.start().format(display)+"  ·  "+b.requestedType(),13,MUTED));space(item,12);
        bookingMetrics(item,b);space(item,8);item.addView(text(fareCaption(b),12,MUTED));space(item,8);LinearLayout bottom=row();bottom.setGravity(Gravity.END);Button view=button(getString(R.string.ui_view_trip),false,()->detail(b));bottom.addView(view,new LinearLayout.LayoutParams(dp(110),-2));item.addView(bottom);body.addView(item);space(body,12);
    }
    private void bookingMetrics(LinearLayout parent,Booking booking){
        LinearLayout metrics=row();metrics.setPadding(dp(12),dp(12),dp(12),dp(12));metrics.setBackground(shape(0xffeef8f0,12));
        LinearLayout fare=column();fare.addView(text(getString(R.string.ui_final_fare),11,MUTED));
        TextView amount=text(TripRules.rupees(booking.amount()),19,GREEN);amount.setTypeface(null,Typeface.BOLD);fare.addView(amount);addWeighted(metrics,fare);gap(metrics,12);
        LinearLayout distance=column();distance.addView(text(getString(R.string.ui_total_kilometres),11,MUTED));
        TextView km=text(bookingKilometres(booking),19,INK);km.setTypeface(null,Typeface.BOLD);distance.addView(km);addWeighted(metrics,distance);parent.addView(metrics);
    }
    private String bookingKilometres(Booking booking){Double km=booking.bookedKilometers();return km==null?getString(R.string.ui_not_provided):TripRules.km(km);}
    private void historyBookingCard(Booking booking){
        LinearLayout item=card();item.setPadding(dp(14),dp(10),dp(14),dp(10));
        LinearLayout top=row();TextView reference=text("#"+booking.id()+" · "+booking.car().optString("registrationNo"),12,MUTED);addWeighted(top,reference);
        TextView badge=text(statusLabel(booking.status()),11,"Completed".equalsIgnoreCase(booking.status())?GREEN:MUTED);top.addView(badge);item.addView(top);space(item,5);
        TextView route=text(booking.route(),15,INK);route.setTypeface(null,Typeface.BOLD);route.setMaxLines(2);route.setEllipsize(android.text.TextUtils.TruncateAt.END);item.addView(route);space(item,4);
        item.addView(text(booking.start().format(display)+" · "+booking.requestedType(),12,MUTED));
        space(item,8);bookingMetrics(item,booking);space(item,8);item.addView(text(fareCaption(booking),11,MUTED));LinearLayout bottom=row();bottom.setGravity(Gravity.END);
        Button view=button(getString(R.string.ui_view_trip),false,()->detail(booking));view.setTextSize(13);bottom.addView(view,new LinearLayout.LayoutParams(dp(100),-2));item.addView(bottom);
        item.setOnClickListener(v->{if(!busy)detail(booking);});body.addView(item);space(body,8);
    }
    private void profile(){
        String driver=cars.isEmpty()?getString(R.string.ui_driver):cars.get(0).optString("driverName",getString(R.string.ui_driver));
        LinearLayout account=card();account.setBackground(shape(0xfff0fbf3,14));LinearLayout identity=row();
        TextView avatar=text("VC",16,Color.WHITE);avatar.setTypeface(null,Typeface.BOLD);avatar.setGravity(Gravity.CENTER);avatar.setBackground(shape(GREEN,22));identity.addView(avatar,new LinearLayout.LayoutParams(dp(44),dp(44)));gap(identity,12);
        LinearLayout copy=column();TextView greeting=text(getString(R.string.hello_driver,driver),19,INK);greeting.setTypeface(null,Typeface.BOLD);copy.addView(greeting);copy.addView(text(phone,13,MUTED));addWeighted(identity,copy);account.addView(identity);body.addView(account);space(body,14);
        LinearLayout preferences=card();preferences.setPadding(dp(14),dp(10),dp(14),dp(10));LinearLayout languages=row();addWeighted(languages,label(getString(R.string.ui_app_language)));
        Button english=button("English","en".equals(AppLanguage.code(this)),()->changeLanguage("en"));english.setTextSize(13);english.setPadding(dp(8),dp(8),dp(8),dp(8));english.setSelected("en".equals(AppLanguage.code(this)));languages.addView(english,new LinearLayout.LayoutParams(dp(85),dp(48)));gap(languages,8);
        Button hindi=button("हिन्दी","hi".equals(AppLanguage.code(this)),()->changeLanguage("hi"));hindi.setTextSize(13);hindi.setPadding(dp(8),dp(8),dp(8),dp(8));hindi.setSelected("hi".equals(AppLanguage.code(this)));languages.addView(hindi,new LinearLayout.LayoutParams(dp(85),dp(48)));preferences.addView(languages);body.addView(preferences);space(body,14);
        for(JSONObject car:cars){LinearLayout vehicle=card();headingIn(vehicle,getString(R.string.ui_your_vehicle));value(vehicle,getString(R.string.ui_driver),car.optString("driverName",getString(R.string.ui_driver)));value(vehicle,getString(R.string.ui_driver_mobile),phone);value(vehicle,getString(R.string.ui_car_number),car.optString("registrationNo"));value(vehicle,getString(R.string.ui_cab_type),car.optString("type"));value(vehicle,getString(R.string.ui_owner),car.optString("ownerName",getString(R.string.ui_not_provided)));value(vehicle,getString(R.string.ui_car_location),car.optString("location",getString(R.string.ui_not_provided)));body.addView(vehicle);space(body,14);}
        LinearLayout settings=card();headingIn(settings,getString(R.string.ui_trip_account_settings));settings.addView(text(TripReminders.settingsSummary(this),13,MUTED));space(settings,10);
        settings.addView(button(getString(R.string.ui_trip_reminder_settings),false,this::reminderPreferences));space(settings,10);
        settings.addView(button(getString(R.string.ui_privacy_policy),false,this::privacyPolicy));space(settings,10);
        settings.addView(button(getString(R.string.ui_location_permissions),false,()->showLocationDisclosure(()->{
            store.update(state->SecureStore.put(state,"locationPermissionAsked",true));
            if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)locationReporting();
            else requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},11);
        })));space(settings,10);settings.addView(button(getString(R.string.location_notification_settings),false,this::locationNotificationSettings));space(settings,6);settings.addView(text(getString(R.string.location_notification_settings_help),12,MUTED));space(settings,10);settings.addView(button(getString(R.string.ui_refresh_profile),false,()->refresh()));body.addView(settings);space(body,14);
        body.addView(button(getString(R.string.ui_call_office_9650313516),false,()->dial("9650313516")));space(body,12);
        body.addView(button(getString(R.string.ui_log_out),true,this::logout));space(body,14);body.addView(text(getString(R.string.ui_driver_partner)+BuildConfig.VERSION_NAME+" · "+(demo?getString(R.string.ui_demo):getString(R.string.ui_live_office_connection)),12,MUTED));
    }
    private ImageButton headerIcon(int drawable,String description,boolean circle,Runnable action){
        ImageButton icon=new ImageButton(this);icon.setImageResource(drawable);icon.setScaleType(ImageView.ScaleType.CENTER);icon.setContentDescription(description);icon.setTooltipText(description);icon.setPadding(0,0,0,0);
        if(circle){GradientDrawable background=shape(0xfff0f7f2,20);background.setStroke(dp(1),0x73ffffff);icon.setBackground(new android.graphics.drawable.InsetDrawable(background,dp(4)));}else icon.setBackgroundColor(Color.TRANSPARENT);
        icon.setOnClickListener(v->{if(!busy)action.run();});return icon;
    }
    private void openProfile(){if(page.equals("close"))saveCloseDraft();tab="profile";home();}
    private void changeLanguage(String language){if(AppLanguage.code(this).equals(language))return;AppLanguage.set(this,language);DriverLocationService.refreshLanguage(this);TripLocationService.refreshLanguage(this);recreate();}
    private void logout(){
        BookingAnnouncements.stop();
        stopService(new Intent(this,TripLocationService.class));DriverLocationService.stop(this);
        store.update(DriverSessionState::signOut);TripReminders.sync(this);
        phone="";cars.clear();bookings.clear();tab="trips";selected=null;pendingStart=null;demo=false;login();
    }
    private void pickDate(boolean first){LocalDate day=first?from:to;new DatePickerDialog(this,(view,y,m,d)->{
        LocalDate value=LocalDate.of(y,m+1,d);if(first){from=value;if(to.isBefore(from))to=from;}else{to=value;if(from.isAfter(to))from=to;}home();refresh();
    },day.getYear(),day.getMonthValue()-1,day.getDayOfMonth()).show();}
    private void refresh(){refresh(false);}
    private void refresh(boolean quiet){if(phone.isEmpty()||busy)return;
        String previousPage=page;Booking previousSelection=selected;
        if(page.equals("close"))saveCloseDraft();
        JSONObject trip=active();Booking savedTrip=trip==null?null:new Booking(trip.optJSONObject("booking"));
        task(getString(R.string.ui_refreshing_your_assigned_trips),()->BookingSync.fetch(api,phone,from,to,savedTrip,previousSelection),snapshot->{
        if(page.equals("close"))saveCloseDraft();
        cars=snapshot.dashboard().cars();bookings=snapshot.dashboard().bookings();
        boolean[] stop={false};List<Booking> received=new ArrayList<>();
        store.update(state->{SecureStore.put(state,"cars",array(cars));JSONArray rows=new JSONArray();for(Booking b:bookings)rows.put(b.json);SecureStore.put(state,"bookings",rows);SecureStore.put(state,"lastBookingSync",System.currentTimeMillis());stop[0]=BookingSync.reconcile(state,snapshot.checked());if(!demo)received.addAll(NewBookingRules.observe(state,phone,bookings,TripRules.today()));});
        if(stop[0])stopService(new Intent(this,TripLocationService.class));
        BookingAnnouncements.notify(this,phone,cars.isEmpty()?"":cars.get(0).optString("driverName"),received);
        syncActiveTrip();resumeSavedMeterIfNeeded();TripReminders.sync(this);
        Booking current=previousSelection==null?null:snapshot.checked().get(previousSelection.id());
        if(current!=null && previousPage.equals("close") && activeFor(current)!=null && current.json.toString().equals(previousSelection.json.toString())){
            selected=current; // Keep payment inputs and focus while their booking is unchanged.
        }else if(current!=null && (previousPage.equals("detail") || previousPage.equals("close"))){detail(current);}
        else home();
        if(reminderBookingId!=null && !reminderBookingId.isEmpty()){
            String requested=reminderBookingId;reminderBookingId="";
            for(Booking booking:bookings)if(requested.equals(booking.id())){detail(booking);break;}
        }
        if(!quiet && previousPage.equals("home"))offerTripReminders();
    },quiet);}
    private void detail(Booking booking){selected=booking;page="detail";shell(getString(R.string.ui_booking)+booking.id(),statusLabel(booking.status())+" · "+booking.car().optString("registrationNo"),true);
        LinearLayout trip=bookingSurface(booking);headingIn(trip,booking.route());value(trip,getString(R.string.ui_pickup),booking.start().format(display));value(trip,getString(R.string.ui_scheduled_drop),booking.end().format(display));value(trip,getString(R.string.ui_cab),booking.car().optString("registrationNo")+" · "+booking.car().optString("type"));fareRows(trip,booking);trip.addView(text(getString(R.string.ui_fare_exclusions),13,MUTED));value(trip,getString(R.string.ui_customer),booking.json.optString("mobileNo"));
        value(trip,getString(R.string.ui_total_kilometres),bookingKilometres(booking));
        JSONObject recorded=booking.json.optJSONObject("tripDetails");
        if(recorded!=null){
            if(!recorded.isNull("startOdometerKilometers"))value(trip,getString(R.string.ui_start_kilometre),recorded.optString("startOdometerKilometers")+getString(R.string.ui_km));
            if(!recorded.isNull("drivenKilometers"))value(trip,getString(R.string.ui_driven_kilometres),TripRules.km(recorded.optDouble("drivenKilometers")));
        }
        String comment=BookingUiRules.visibleNotes(booking.json.optString("comment",""));if(!comment.isEmpty()){space(trip,12);trip.addView(text(getString(R.string.ui_office_payment_notes),12,MUTED));trip.addView(text(comment,14,INK));}
        hydrateRunning(booking);
        if(BookingUiRules.startVisible(booking.status())){
            body.addView(button(getString(R.string.ui_start_trip),true,()->{
                JSONObject local=activeFor(booking);
                if(local!=null && "STARTING".equals(local.optString("phase")) && !local.optString("startOdometer","").isEmpty())startTrip(booking,local.optString("startOdometer"));
                else requestStart(booking);
            }));space(body,16);
        }else if("Payment-due".equalsIgnoreCase(booking.status())){
            body.addView(button(getString(R.string.ui_settle_payment),true,()->{
                JSONObject local=activeFor(booking);
                if(local!=null){openSettlement(booking);return;}
                if(!selectTripWork(booking)){showOtherRunningTrip();return;}
                if(activeFor(booking)!=null){openSettlement(booking);return;}
                JSONObject details=booking.json.optJSONObject("tripDetails");
                String startTime=details!=null && !details.isNull("startedAt")?Instant.parse(details.optString("startedAt")).atZone(TripRules.ZONE).toLocalDateTime().format(TripRules.API_TIME):booking.json.optString("startTime");
                String endTime=details!=null && !details.isNull("stoppedAt")?Instant.parse(details.optString("stoppedAt")).atZone(TripRules.ZONE).toLocalDateTime().format(TripRules.API_TIME):booking.json.optString("endTime");
                JSONObject tripState=object("booking",booking.json,"phone",phone,"phase","REVIEW","startedAt",startTime,"endedAt",endTime,"rawKm",0,"gpsGap",true);
                if(details!=null){if(!details.isNull("startOdometerKilometers"))SecureStore.put(tripState,"startOdometer",details.optString("startOdometerKilometers"));if(!details.isNull("endOdometerKilometers"))SecureStore.put(tripState,"endOdometer",details.optString("endOdometerKilometers"));}
                store.update(state->SecureStore.put(state,"activeTrip",tripState));openSettlement(booking);
            }));space(body,16);
        }
        LinearLayout contacts=row();addWeighted(contacts,button(getString(R.string.ui_call_customer),false,()->dial(booking.json.optString("mobileNo"))));gap(contacts,8);addWeighted(contacts,button(getString(R.string.ui_open_route),false,()->route(booking)));body.addView(contacts);space(body,10);
        body.addView(trip);space(body,14);
        JSONObject local=activeFor(booking);
        if(BookingUiRules.endVisible(booking.status())){
            if(local!=null)meterCard(local,booking);
            else {LinearLayout meter=card();headingIn(meter,getString(R.string.ui_trip_kilometre_counter));meter.addView(text(getString(R.string.ui_finish_the_other_active_booking_before_ending_this_trip),13,MUTED));space(meter,14);meter.addView(button(getString(R.string.ui_end_trip),true,()->endTrip(booking)));body.addView(meter);}
            space(body,12);
        }
        space(body,16);body.addView(button(getString(R.string.ui_refresh_booking),false,this::refresh));
    }
    private void fareRows(LinearLayout parent,Booking booking){BookingFare fare=BookingFare.of(booking);
        value(parent,getString(R.string.ui_total_fare),TripRules.rupees(fare.total()));
        value(parent,getString(R.string.ui_discount),TripRules.rupees(fare.discount()));
        if(Math.abs(fare.adjustment())>.005)value(parent,getString(R.string.ui_fare_adjustment),TripRules.rupees(fare.adjustment()));
        value(parent,getString(R.string.ui_final_fare),TripRules.rupees(fare.net()));
    }
    private String fareCaption(Booking booking){BookingFare fare=BookingFare.of(booking);return getString(R.string.ui_total_fare)+" "+TripRules.rupees(fare.total())+" · "+getString(R.string.ui_discount)+" "+TripRules.rupees(fare.discount());}
    private void meterCard(JSONObject active,Booking booking){LinearLayout meter=card();meter.addView(text(getString(R.string.ui_trip_kilometre_counter_alt),11,GREEN));space(meter,12);meterRaw=text("",32,INK);meterRaw.setTypeface(null,Typeface.BOLD);meter.addView(meterRaw);meterDistanceLabel=text("",12,MUTED);meter.addView(meterDistanceLabel);space(meter,14);meterBillable=text("",19,GREEN);meterBillable.setTypeface(null,Typeface.BOLD);meter.addView(meterBillable);meterSignal=text("",12,MUTED);space(meter,8);meter.addView(meterSignal);
        String startReading=active.optString("startOdometer","");if(!startReading.isEmpty())value(meter,getString(R.string.ui_starting_odometer),startReading+getString(R.string.ui_km));
        space(meter,18);meter.addView(button(getString(R.string.ui_end_trip),true,()->endAction(booking)));body.addView(meter);refreshMeter();}
    private void endAction(Booking booking){
        if(TripWorkState.otherInProgress(booking,bookings,active())){showOtherRunningTrip();return;}
        JSONObject local=activeFor(booking);
        if(local!=null && "STOPPING".equals(local.optString("phase")))saveStop(booking);
        else if(local!=null && "REVIEW".equals(local.optString("phase"))){
            JSONObject details=booking.json.optJSONObject("tripDetails");
            if(demo || (details!=null && !details.isNull("stoppedAt")))openSettlement(booking);else endTrip(booking);
        }else endTrip(booking);
    }
    private void refreshMeter(){if(meterRaw==null)return;try{JSONObject trip=active();if(trip==null)return;boolean stopped="REVIEW".equals(trip.optString("phase")) || "STOPPING".equals(trip.optString("phase"));double raw=stopped?TripMeterState.confirmedKilometres(trip):trip.optDouble("rawKm",0);meterRaw.setText(TripRules.km(raw));meterDistanceLabel.setText(getString(stopped?R.string.ui_total_kilometres:R.string.ui_gps_distance_estimate));meterBillable.setText(TripRules.km(TripRules.billableKm(raw))+getString(R.string.ui_billing_distance));meterSignal.setText(stopped?getString(R.string.ui_saved_odometer_distance):trip.optString("gpsMessage",demo?getString(R.string.ui_demo_enter_driven_distance_at_close):getString(R.string.ui_waiting_for_gps))+(trip.optBoolean("gpsGap")?getString(R.string.ui_check_distance_against_the_odometer_at_close):""));}catch(Exception ex){meterSignal.setText(getString(R.string.ui_meter_storage_could_not_be_read_please_check_the_odometer));}}
    private void requestStart(Booking booking){
        if(!BookingUiRules.startVisible(booking.status())){detail(booking);return;}
        if(!demo && booking.start().toLocalDate().isAfter(TripRules.today())){message(getString(R.string.ui_upcoming_booking),getString(R.string.ui_start_this_trip_on_its_pickup_date));return;}
        if(!selectTripWork(booking)){showOtherRunningTrip();return;}
        pendingStart=booking;
        if(!demo && !store.read().optBoolean("locationDisclosureAccepted")){showLocationDisclosure(()->requestStart(booking));return;}
        if(!demo && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){
            ArrayList<String> permissions=new ArrayList<>(Arrays.asList(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION));if(Build.VERSION.SDK_INT>=33)permissions.add(Manifest.permission.POST_NOTIFICATIONS);requestPermissions(permissions.toArray(new String[0]),12);return;
        }
        if(!demo && !((LocationManager)getSystemService(LOCATION_SERVICE)).isProviderEnabled(LocationManager.GPS_PROVIDER)){message(getString(R.string.ui_turn_on_gps),getString(R.string.ui_precise_gps_is_needed_for_the_kilometre_counter_turn_on_device_locatio));startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));return;}
        EditText odometer=input(getString(R.string.ui_starting_odometer_e_g_10234),InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);LinearLayout box=column();box.setPadding(dp(22),dp(8),dp(22),0);box.addView(text(getString(R.string.ui_enter_the_total_kilometres_shown_on_your_car_s_odometer)+("InProgress".equals(booking.status())?getString(R.string.ui_this_trip_is_already_in_progress_earlier_distance_is_not_available_on_):""),14,MUTED));space(box,12);box.addView(odometer);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(getString(R.string.ui_start_booking)+booking.id()).setView(box).setNegativeButton(getString(R.string.ui_cancel),null).setPositiveButton(getString(R.string.ui_start_trip),null).create();dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{
            String reading=odometer.getText().toString().trim();try{odometer(reading);}catch(Exception ex){odometer.setError(ex.getMessage());return;}
            dialog.dismiss();startTrip(booking,reading);
        }));dialog.show();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);if(request==14){TripReminders.sync(this,true);if(TripReminders.notificationsAllowed(this))reminderSettings();else locationReporting();return;}if(request==11){locationReporting();syncActiveTrip();if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED && active()!=null && "RUNNING".equals(active().optString("phase")))startMeter();return;}if(request==13 && pendingStart!=null){if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)endTrip(pendingStart);return;}if(request==12 && pendingStart!=null){if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)requestStart(pendingStart);else message(getString(R.string.ui_precise_location_needed),getString(R.string.ui_allow_precise_location_to_start_the_trip_meter_you_can_enable_it_in_th));}}
    private void startTrip(Booking booking,String odometer){JSONObject prior=activeFor(booking);final JSONObject prepared=prior==null?object("booking",booking.json,"phone",phone,"phase","STARTING","startedAt",TripRules.now(),"rawKm",0,"startOdometer",odometer,"gpsGap","InProgress".equalsIgnoreCase(booking.status()),"demo",demo):prior;
        try{SecureStore.put(prepared,"startOdometer",odometer);store.update(state->SecureStore.put(state,"activeTrip",prepared));}catch(Exception ex){showError(ex);return;}
        task(getString(R.string.ui_starting_your_booking),()->{
            JSONObject point=prepared.optJSONObject("startPoint");
            if(point==null || Instant.parse(point.optString("observedAt")).isBefore(Instant.now().minusSeconds(240))){point=demo?demoPoint():DriverGps.capture(this);JSONObject captured=point;store.update(state->SecureStore.put(state.optJSONObject("activeTrip"),"startPoint",captured));}
            point.put("odometerKilometers",odometer(prepared.optString("startOdometer")));
            Booking saved=api.tripEvent(booking,phone,"start",point,0);
            JSONObject startPoint=point;

            store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");SecureStore.put(trip,"booking",saved.json);SecureStore.put(trip,"phase","RUNNING");TripMeterState.record(trip,startPoint,SystemClock.elapsedRealtime(),System.currentTimeMillis());
                JSONObject details=saved.json.optJSONObject("tripDetails");if(details!=null && !details.isNull("startedAt"))SecureStore.put(trip,"startedAt",Instant.parse(details.optString("startedAt")).atZone(TripRules.ZONE).toLocalDateTime().format(TripRules.API_TIME));cacheBooking(state,saved);});return saved;
        },saved->{startMeter();replaceAndDetail(saved);});
    }
    private void resumeSavedMeterIfNeeded(){JSONObject trip=active();if(!demo && !phone.isEmpty() && trip!=null && phone.equals(trip.optString("phone")) && "RUNNING".equals(trip.optString("phase")) && !TripLocationService.tracking && store.read().optBoolean("locationDisclosureAccepted") && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)startMeter();}
    private void startMeter(){if(demo)return;try{startForegroundService(new Intent(this,TripLocationService.class));}catch(Exception ex){store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");if(trip!=null){SecureStore.put(trip,"gpsGap",true);SecureStore.put(trip,"gpsMessage",getString(R.string.ui_tracking_could_not_start_reopen_the_app_and_check_gps_permissions));}});showError(ex);}}

    private JSONObject demoPoint(){return object("latitude",26.15,"longitude",85.9,"accuracyMeters",5,"observedAt",Instant.now().toString(),"simulated",true);}
    private void hydrateRunning(Booking booking){
        if(!"InProgress".equalsIgnoreCase(booking.status()))return;
        JSONObject details=booking.json.optJSONObject("tripDetails");
        JSONObject local=activeFor(booking);
        if(local!=null){
            if(details!=null && local.optString("startOdometer","").isEmpty() && !details.isNull("startOdometerKilometers"))
                store.update(state->SecureStore.put(state.optJSONObject("activeTrip"),"startOdometer",details.optString("startOdometerKilometers")));
            // A lost start response must not leave Start clickable after the server confirms InProgress.
            if("STARTING".equals(local.optString("phase")) && (details==null || details.isNull("stoppedAt"))){
                store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");SecureStore.put(trip,"booking",booking.json);SecureStore.put(trip,"phase","RUNNING");SecureStore.put(trip,"hasFix",false);
                    if(details!=null && !details.isNull("startedAt"))SecureStore.put(trip,"startedAt",Instant.parse(details.optString("startedAt")).atZone(TripRules.ZONE).toLocalDateTime().format(TripRules.API_TIME));});
                if(!demo && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)startMeter();
            }
            return;
        }
        if(!selectTripWork(booking))return;
        if(activeFor(booking)!=null){hydrateRunning(booking);resumeSavedMeterIfNeeded();return;}
        boolean stopped=details!=null && !details.isNull("stoppedAt");
        String started=details==null?"":details.optString("startedAt","");
        String localStart=started.isEmpty()?TripRules.now():Instant.parse(started).atZone(TripRules.ZONE).toLocalDateTime().format(TripRules.API_TIME);
        JSONObject restored=object("booking",booking.json,"phone",phone,"phase",stopped?"REVIEW":"RUNNING","startedAt",localStart,
            "rawKm",details==null?0:details.optDouble("gpsKilometers",0),"gpsGap",true,"demo",demo);
        if(details!=null){
            if(!details.isNull("startOdometerKilometers"))SecureStore.put(restored,"startOdometer",details.optString("startOdometerKilometers"));
            if(!details.isNull("endOdometerKilometers"))SecureStore.put(restored,"endOdometer",details.optString("endOdometerKilometers"));
            if(!details.isNull("drivenKilometers"))SecureStore.put(restored,"verifiedKm",details.optString("drivenKilometers"));
        }
        if(stopped)SecureStore.put(restored,"endedAt",Instant.parse(details.optString("stoppedAt")).atZone(TripRules.ZONE).toLocalDateTime().format(TripRules.API_TIME));
        store.update(state->SecureStore.put(state,"activeTrip",restored));
        if(!stopped && !demo && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)startMeter();
    }
    private void syncActiveTrip(){
        JSONObject current=active();
        if(current==null){for(Booking booking:bookings)if("InProgress".equalsIgnoreCase(booking.status())){hydrateRunning(booking);break;}return;}
        String id=current.optJSONObject("booking").optString("id");
        for(Booking booking:bookings)if(id.equals(booking.id())){
            hydrateRunning(booking);
            JSONObject details=booking.json.optJSONObject("tripDetails");
            if(TripRules.terminal(booking.status())){store.update(state->state.remove("activeTrip"));stopService(new Intent(this,TripLocationService.class));}
            else if(details!=null && !details.isNull("stoppedAt")){
                store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");SecureStore.put(trip,"booking",booking.json);SecureStore.put(trip,"phase","REVIEW");SecureStore.put(trip,"endedAt",Instant.parse(details.optString("stoppedAt")).atZone(TripRules.ZONE).toLocalDateTime().format(TripRules.API_TIME));});stopService(new Intent(this,TripLocationService.class));
            }
            break;
        }
    }
    private void reminderPreferences(){
        if(!TripReminders.notificationsAllowed(this) || !TripReminders.exactAllowed(this)){reminderSettings();return;}
        returningFromReminderSettings=true;startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,TripReminders.CHANNEL));
    }
    private void offerTripReminders(){
        if(demo || phone.isEmpty()){locationReporting();return;}
        if(!store.read().optBoolean("reminderSetupShown")){
            store.update(state->SecureStore.put(state,"reminderSetupShown",true));
            new AlertDialog.Builder(this).setTitle(getString(R.string.ui_wake_up_reminders_for_pickup))
                .setMessage(getString(R.string.ui_get_a_sound_reminder_one_hour_and_30_minutes_before_each_new_trip_clos))
                .setNegativeButton(getString(R.string.ui_later),(d,w)->locationReporting()).setPositiveButton(getString(R.string.ui_set_up_reminders),(d,w)->reminderSettings()).show();
        }else locationReporting();
    }
    private void reminderSettings(){
        TripReminders.createChannel(this);
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
                && (!store.read().optBoolean("reminderNotificationAsked") || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))){
            store.update(state->SecureStore.put(state,"reminderNotificationAsked",true));requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},14);return;
        }
        android.app.NotificationChannel channel=getSystemService(NotificationManager.class).getNotificationChannel(TripReminders.CHANNEL);
        if(!TripReminders.notificationsAllowed(this) || (channel!=null && (channel.getSound()==null || channel.getImportance()<NotificationManager.IMPORTANCE_DEFAULT))){
            returningFromReminderSettings=true;
            startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,TripReminders.CHANNEL));return;
        }
        if(Build.VERSION.SDK_INT>=31 && !TripReminders.exactAllowed(this)){
            new AlertDialog.Builder(this).setTitle(getString(R.string.ui_allow_precise_trip_reminders))
                .setMessage(getString(R.string.ui_allow_alarms_reminders_in_android_settings_so_pickup_alerts_can_arrive))
                .setNegativeButton(getString(R.string.ui_later),(d,w)->{TripReminders.sync(this);locationReporting();})
                .setPositiveButton(getString(R.string.ui_open_settings),(d,w)->{returningFromReminderSettings=true;startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));}).show();return;
        }
        TripReminders.sync(this,true);toast(getString(R.string.ui_pickup_reminders_enabled));locationReporting();
    }
    private void locationNotificationSettings(){DriverLocationService.createChannel(this);open(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,DriverLocationService.CHANNEL));}
    private void privacyPolicy(){open(new Intent(Intent.ACTION_VIEW,Uri.parse(BuildConfig.API_ROOT+"/driver-privacy.html")));}
    private void showLocationDisclosure(Runnable accepted){
        if(store.read().optBoolean("locationDisclosureAccepted") && store.read().optBoolean("idleLocationDisclosureAccepted")){accepted.run();return;}
        if(locationDisclosureShowing)return;locationDisclosureShowing=true;
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(getString(R.string.ui_location_sharing_including_between_trips))
            .setMessage(getString(R.string.ui_vasu_cabs_driver_partner_collects_your_precise_location_and_sends_it_t))
            .setNegativeButton(getString(R.string.ui_not_now),(d,w)->store.update(state->SecureStore.put(state,"idleLocationDisclosureDeclined",true)))
            .setNeutralButton(getString(R.string.ui_privacy_policy),(d,w)->privacyPolicy())
            .setPositiveButton(getString(R.string.ui_continue),(d,w)->{store.update(state->{SecureStore.put(state,"locationDisclosureAccepted",true);SecureStore.put(state,"idleLocationDisclosureAccepted",true);state.remove("locationDisclosureDeclined");state.remove("idleLocationDisclosureDeclined");});locationDisclosureShowing=false;accepted.run();}).create();
        dialog.setOnDismissListener(d->locationDisclosureShowing=false);dialog.show();
    }
    private void locationReporting(){
        if(demo || phone.isEmpty())return;
        if(!store.read().optBoolean("locationDisclosureAccepted") || !store.read().optBoolean("idleLocationDisclosureAccepted")){
            if(!store.read().optBoolean("idleLocationDisclosureDeclined"))showLocationDisclosure(this::locationReporting);
            return;
        }
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED){DriverLocationService.start(this);return;}
        if(!store.read().optBoolean("locationPermissionAsked")){
            store.update(state->SecureStore.put(state,"locationPermissionAsked",true));
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},11);
        }
    }
    private void endTrip(Booking booking){
        if(TripWorkState.otherInProgress(booking,bookings,active())){showOtherRunningTrip();return;}
        JSONObject existing=activeFor(booking);
        if(existing!=null && "STOPPING".equals(existing.optString("phase"))){saveStop(booking);return;}
        hydrateRunning(booking);
        if(activeFor(booking)==null){message(getString(R.string.ui_another_trip_is_open),getString(R.string.ui_finish_the_active_trip_first));return;}
        if(!demo && !store.read().optBoolean("locationDisclosureAccepted")){showLocationDisclosure(()->endTrip(booking));return;}
        if(!demo && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){pendingStart=booking;requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},13);return;}
        if(demo){showEndOdometer(booking,null);return;}
        task(getString(R.string.ui_estimating_end_odometer),()->{
            try {
                JSONObject point=DriverGps.capture(this);
                JSONObject trip=activeFor(booking);if(trip==null)return null;
                try{return api.roadDistance(booking,phone,point,trip.optDouble("rawKm",0));}
                catch(ApiClient.BookingNotAssigned ex){throw ex;}
                catch(Exception unavailable){return GoogleRoadDistance.estimate(booking,trip,point);}
            }catch(ApiClient.BookingNotAssigned ex){throw ex;}catch(Exception unavailable){return null;}
        },estimate->showEndOdometer(booking,estimate));
    }
    private void showEndOdometer(Booking booking,Double estimatedKm){
        JSONObject current=activeFor(booking);if(current==null)return;
        String savedStart=current.optString("startOdometer","");
        LinearLayout box=column();box.setPadding(dp(22),dp(10),dp(22),0);
        EditText missingStart;
        if(savedStart.isEmpty()){
            box.addView(text(getString(R.string.ui_the_starting_reading_is_missing_on_this_phone_enter_the_reading_from_w),13,MUTED));space(box,10);
            missingStart=input(getString(R.string.ui_starting_odometer_e_g_10234),InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);box.addView(missingStart);space(box,12);
        }else{missingStart=null;box.addView(text(getString(R.string.ui_starting_odometer_alt)+savedStart+getString(R.string.ui_km),15,INK));space(box,12);}
        box.addView(label(getString(R.string.ui_ending_odometer_km)));
        EditText ending=input(getString(R.string.ui_ending_odometer_e_g_10520),InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        String draft=current.optString("endOdometer","");
        if(draft.isEmpty() && !savedStart.isEmpty() && estimatedKm!=null){try{draft=EndOdometerEstimate.reading(odometer(savedStart),estimatedKm);}catch(Exception ignored){}}
        ending.setText(draft);box.addView(ending);space(box,8);
        box.addView(text(getString(estimatedKm==null?R.string.ui_road_estimate_unavailable:R.string.ui_road_estimate_editable),13,MUTED));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(getString(R.string.ui_end_trip)).setView(box).setNegativeButton(getString(R.string.ui_keep_driving),null).setPositiveButton(getString(R.string.ui_end_trip),null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{
            if(TripWorkState.otherInProgress(booking,bookings,active())){showOtherRunningTrip();return;}
            String startReading=missingStart==null?savedStart:missingStart.getText().toString().trim();
            if(missingStart!=null){try{odometer(startReading);}catch(Exception ex){missingStart.setError(ex.getMessage());return;}}
            String endReading=ending.getText().toString().trim();double driven;
            try{driven=BookingUiRules.driven(startReading,endReading);}catch(Exception ex){ending.setError(ex.getMessage());return;}
            store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");SecureStore.put(trip,"startOdometer",startReading);SecureStore.put(trip,"endOdometer",endReading);SecureStore.put(trip,"verifiedKm",String.format(Locale.ENGLISH,"%.3f",driven));});
            dialog.dismiss();
            task(getString(R.string.ui_recording_trip_end_gps),()->{
                JSONObject point=demo?demoPoint():DriverGps.capture(this);
                point.put("odometerKilometers",odometer(endReading)).put("startOdometerKilometers",odometer(startReading));
                store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");TripMeterState.record(trip,point,SystemClock.elapsedRealtime(),System.currentTimeMillis());SecureStore.put(trip,"phase","STOPPING");SecureStore.put(trip,"stopPoint",point);SecureStore.put(trip,"endedAt",Instant.parse(point.optString("observedAt")).atZone(TripRules.ZONE).toLocalDateTime().format(TripRules.API_TIME));});
                return point;
            },point->{stopService(new Intent(this,TripLocationService.class));saveStop(booking);});
        }));dialog.show();
    }
    private void saveStop(Booking booking){
        task(getString(R.string.ui_saving_trip_end_coordinates),()->{
            JSONObject trip=activeFor(booking);if(trip==null || trip.optJSONObject("stopPoint")==null)throw new IllegalStateException(getString(R.string.ui_trip_end_coordinates_are_missing_open_the_trip_and_stop_it_again));
            Booking saved=api.tripEvent(booking,phone,"stop",trip.getJSONObject("stopPoint"),trip.optDouble("rawKm",0));
            store.update(state->{JSONObject active=state.optJSONObject("activeTrip");SecureStore.put(active,"phase","REVIEW");SecureStore.put(active,"booking",saved.json);
                JSONObject details=saved.json.optJSONObject("tripDetails");if(details!=null){
                    if(!details.isNull("startOdometerKilometers"))SecureStore.put(active,"startOdometer",details.optString("startOdometerKilometers"));
                    if(!details.isNull("endOdometerKilometers"))SecureStore.put(active,"endOdometer",details.optString("endOdometerKilometers"));
                    if(!details.isNull("drivenKilometers"))SecureStore.put(active,"verifiedKm",details.optString("drivenKilometers"));
                    if(!details.isNull("stoppedAt"))SecureStore.put(active,"endedAt",Instant.parse(details.optString("stoppedAt")).atZone(TripRules.ZONE).toLocalDateTime().format(TripRules.API_TIME));
                }cacheBooking(state,saved);});return saved;
        },saved->{stopService(new Intent(this,TripLocationService.class));replaceBooking(saved);openSettlement(saved);});
    }
    private record CheckedFare(Booking booking,JSONObject trip,ApiClient.Fare quote,String error) {}
    private void openSettlement(Booking booking){
        JSONObject saved=activeFor(booking);if(saved==null){detail(booking);return;}
        if(FareReview.current(saved,booking) && !FareReview.UNAVAILABLE.equals(FareReview.review(saved).optString("choice"))){closePage(booking);return;}
        if(page.equals("close"))saveCloseDraft();
        selected=booking;page="close";finalAmount=null;paymentNote=null;tripExpense=null;
        JSONObject snapshot;try{snapshot=new JSONObject(activeFor(booking).toString());}catch(Exception ex){showError(ex);return;}
        task(getString(R.string.ui_automatic_fare_check),()->{
            Booking current=booking;
            try {
                current=api.fresh(booking,phone);
                if(!current.vehicleId().equals(booking.vehicleId()) || (!"InProgress".equalsIgnoreCase(current.status()) && !"Payment-due".equalsIgnoreCase(current.status())))
                    throw new ApiClient.BookingNotAssigned("This booking changed at the office. Refresh your trips.");
                FareReview.synchronizeReadings(snapshot,current);
                ApiClient.Fare quote=api.fareByBooking(current,phone,odometer(snapshot.optString("startOdometer")),odometer(snapshot.optString("endOdometer")),snapshot.optString("startedAt"),snapshot.optString("endedAt"));
                return new CheckedFare(current,snapshot,quote,null);
            }catch(ApiClient.BookingNotAssigned|ApiClient.DriverNotRegistered|ApiClient.FareChanged ex){throw ex;}
            catch(Exception ex){return new CheckedFare(current,snapshot,null,ex.getMessage());}
        },result->{
            if(activeFor(result.booking())==null){home();return;}
            replaceBooking(result.booking());
            store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");
                if(trip==null || !new Booking(trip.optJSONObject("booking")).id().equals(result.booking().id()))throw new IllegalStateException("The active trip changed. Refresh before continuing.");
                SecureStore.put(trip,"booking",result.booking().json);
                for(String key:new String[]{"startOdometer","endOdometer","startedAt","endedAt","verifiedKm"})if(result.trip().has(key))SecureStore.put(trip,key,result.trip().opt(key));
                FareReview.stage(trip,result.booking(),result.quote(),result.error());cacheBooking(state,result.booking());
            });
            closePage(result.booking());
        });
    }
    private void chooseFare(Booking booking,boolean accept){
        JSONObject trip=activeFor(booking);
        if(!FareReview.current(trip,booking)){openSettlement(booking);return;}
        store.update(state->FareReview.choose(state.optJSONObject("activeTrip"),accept));closePage(booking);
    }
    private void closePage(Booking booking){
        JSONObject active=activeFor(booking);if(active==null){detail(booking);return;}
        if(!FareReview.current(active,booking)){openSettlement(booking);return;}
        selected=booking;page="close";finalAmount=null;paymentNote=null;tripExpense=null;
        JSONObject review=FareReview.review(active);ApiClient.Fare quote=FareReview.quote(review);
        shell(getString(R.string.ui_close_booking)+booking.id(),getString(R.string.ui_review_distance_fare_and_payment_before_saving),true);
        LinearLayout distanceCard=card();headingIn(distanceCard,getString(R.string.ui_distance_review));
        value(distanceCard,getString(R.string.ui_start_kilometre),active.optString("startOdometer",getString(R.string.ui_not_provided))+getString(R.string.ui_km));
        value(distanceCard,getString(R.string.ui_total_kilometres),TripRules.km(drivenDistance()));body.addView(distanceCard);space(body,16);
        if(FareReview.pending(active)){
            LinearLayout comparison=card();headingIn(comparison,getString(R.string.ui_extra_fare_title));
            value(comparison,getString(R.string.ui_existing_fare),TripRules.rupees(review.optInt("existingFare")));
            value(comparison,getString(R.string.ui_new_fare),TripRules.rupees(review.optInt("proposedFare")));
            value(comparison,getString(R.string.ui_extra_payment),TripRules.rupees(review.optInt("proposedFare")-review.optInt("existingFare")));
            comparison.addView(text(getString(R.string.ui_extra_fare_explanation),14,MUTED));space(comparison,16);
            comparison.addView(button(getString(R.string.ui_accept_extra_fare),true,()->chooseFare(booking,true)));space(comparison,8);
            comparison.addView(button(getString(R.string.ui_reject_extra_fare),false,()->chooseFare(booking,false)));body.addView(comparison);space(body,16);
            body.addView(button(getString(R.string.ui_save_draft_back_to_trip),false,()->detail(booking)));return;
        }
        boolean accepted=FareReview.ACCEPTED.equals(review.optString("choice"));
        BookingFare original=BookingFare.of(booking);
        double total=accepted && quote!=null?quote.breakdown().optDouble("grossFare",quote.server()+quote.breakdown().optDouble("discountAmount",0)):original.total();
        double discount=accepted && quote!=null?quote.breakdown().optDouble("discountAmount",0):original.discount();
        LinearLayout charge=card();headingIn(charge,getString(R.string.ui_fare_payment));
        value(charge,getString(R.string.ui_total_fare),TripRules.rupees(total));value(charge,getString(R.string.ui_discount),TripRules.rupees(discount));
        charge.addView(label(getString(R.string.ui_final_fare)));finalAmount=text(TripRules.rupees(FareReview.finalAmount(active)),24,GREEN);charge.addView(finalAmount);space(charge,12);
        if(FareReview.REJECTED.equals(review.optString("choice")))charge.addView(text(getString(R.string.ui_extra_fare_rejected),14,MUTED));
        else if(FareReview.UNAVAILABLE.equals(review.optString("choice")))charge.addView(text(getString(R.string.ui_auto_fare_unavailable),14,0xff9a5b16));
        else charge.addView(text(getString(accepted?R.string.ui_extra_fare_accepted:R.string.ui_existing_fare_retained),14,MUTED));
        space(charge,12);
        charge.addView(label(getString(R.string.ui_trip_expense)));
        tripExpense=input(getString(R.string.ui_trip_expense_hint),InputType.TYPE_CLASS_NUMBER);
        tripExpense.setSelectAllOnFocus(true);
        String savedExpense=active.optString("expenseDraft",booking.json.isNull("tripExpense")?"":booking.json.optString("tripExpense"));
        String displayedExpense="0";
        if(!savedExpense.isBlank()){
            try{displayedExpense=new BigDecimal(savedExpense).setScale(0,RoundingMode.HALF_UP).toPlainString();}
            catch(NumberFormatException ignored){/* A saved draft may contain an incomplete entry. */}
        }
        tripExpense.setText(displayedExpense);
        charge.addView(tripExpense);space(charge,12);
        charge.addView(label(getString(R.string.ui_payment_collection_notes_required)));paymentNote=input(getString(R.string.ui_example_1_000_cash_received_800_phonepe_paid_to_office),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);paymentNote.setFilters(new android.text.InputFilter[]{(source,start,end,dest,dstart,dend)->{
            int available=CommentRules.MAX_LENGTH-Character.codePointCount(dest,0,dstart)-Character.codePointCount(dest,dend,dest.length());
            String entered=source.subSequence(start,end).toString();
            return CommentRules.length(entered)<=available?null:CommentRules.truncate(entered,Math.max(0,available));
        }});paymentNote.setMinLines(3);paymentNote.setGravity(Gravity.TOP);paymentNote.setText(active.optString("paymentDraft",""));charge.addView(paymentNote);space(charge,8);
        charge.addView(button(getString(R.string.ui_speak_comment),false,()->new AlertDialog.Builder(this).setTitle(R.string.ui_voice_comment_language).setItems(new String[]{"हिन्दी","English"},(dialog,which)->startVoiceComment(which==0?"hi-IN":"en-IN")).show()));space(charge,8);charge.addView(text(getString(R.string.ui_the_existing_office_notes_are_preserved_your_notes_and_trip_kilometre_),12,MUTED));body.addView(charge);space(body,16);
        body.addView(button(getString(R.string.ui_complete_booking),true,()->complete(booking)));space(body,10);body.addView(button(getString(R.string.ui_save_draft_back_to_trip),false,()->{saveCloseDraft();detail(booking);}));
    }
    private double drivenDistance(){return TripMeterState.confirmedKilometres(active());}
    private double odometer(String text){return BookingUiRules.odometer(text);}
    private void startVoiceComment(String language){
        if(paymentNote==null || active()==null)return;saveCloseDraft();voiceBookingId=active().optJSONObject("booking").optString("id");
        android.content.Intent intent=new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,language);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT,getString(R.string.ui_speak_comment_prompt));
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS,1);
        try{startActivityForResult(intent,31);}catch(android.content.ActivityNotFoundException unavailable){voiceBookingId="";message(getString(R.string.ui_voice_unavailable),getString(R.string.ui_voice_unavailable_detail));}
    }
    @Override public void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request!=31)return;
        String bookingId=voiceBookingId;voiceBookingId="";
        if(result!=RESULT_OK || data==null)return;
        ArrayList<String> results=data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
        if(results==null || results.isEmpty() || results.get(0).trim().isEmpty()){toast(getString(R.string.ui_voice_no_words));return;}
        JSONObject current=active();if(current==null || !bookingId.equals(current.optJSONObject("booking").optString("id")))return;
        String spoken=results.get(0).trim();
        String note=CommentRules.truncate(spoken,CommentRules.MAX_LENGTH);
        store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");if(trip!=null && bookingId.equals(trip.optJSONObject("booking").optString("id")))SecureStore.put(trip,"paymentDraft",note);});
        if(paymentNote!=null && page.equals("close")){paymentNote.setText(note);paymentNote.setSelection(note.length());if(CommentRules.length(note)>512)paymentNote.setError(getString(R.string.ui_comment_limit));}
    }
    private void saveCloseDraft(){
        if(paymentNote==null || tripExpense==null || active()==null)return;
        String note=paymentNote.getText().toString(),expense=tripExpense.getText().toString();
        store.update(state->{
            JSONObject trip=state.optJSONObject("activeTrip");
            if(trip!=null){SecureStore.put(trip,"paymentDraft",note);SecureStore.put(trip,"expenseDraft",expense);}
        });
    }
    private void complete(Booking booking){try{
        String expenseText=tripExpense.getText().toString().trim();
        if(!expenseText.isEmpty() && !expenseText.matches("[\\p{Nd}]{1,12}")){
            tripExpense.setError(getString(R.string.ui_trip_expense_invalid));tripExpense.requestFocus();return;
        }
        BigDecimal expense=expenseText.isEmpty()?BigDecimal.ZERO:new BigDecimal(expenseText);
        String payment=paymentNote.getText().toString().trim();if(payment.isEmpty()){paymentNote.setError(getString(R.string.ui_enter_payment_collection_notes_before_completing_the_booking));paymentNote.requestFocus();return;}
        JSONObject trip=activeFor(booking);
        if(!FareReview.current(trip,booking)){saveCloseDraft();openSettlement(booking);return;}
        if(FareReview.pending(trip)){closePage(booking);return;}
        double raw=drivenDistance();int amount=FareReview.finalAmount(trip);
        ApiClient.Fare completionQuote=FareReview.completionQuote(trip);
        saveCloseDraft();String expectedKey=FareReview.review(trip).optString("bookingKey");
        String summary;
        try{summary=CommentRules.completion(payment,FareReview.REJECTED.equals(FareReview.review(trip).optString("choice")));}
        catch(IllegalArgumentException ex){paymentNote.setError(getString(R.string.ui_comment_limit));paymentNote.requestFocus();return;}
        String confirmation=getString(R.string.ui_save_alt)+TripRules.rupees(amount)+getString(R.string.ui_as_the_final_booking_amount_and_mark_this_trip_completed)
                +"\n\n"+getString(R.string.ui_confirm_trip_expense,TripRules.rupees(expense.longValueExact()));
        new AlertDialog.Builder(this).setTitle(getString(R.string.ui_complete_booking_alt)+booking.id()+"?").setMessage(confirmation).setNegativeButton(getString(R.string.ui_review),null).setPositiveButton(getString(R.string.ui_complete),(d,w)->task(getString(R.string.ui_saving_final_amount_and_payment_notes),()->{
            Booking saved=api.updateReviewed(booking,phone,"Completed",amount,summary,completionQuote,expectedKey,expense);
            store.update(state->{JSONObject active=state.optJSONObject("activeTrip");if(active!=null){SecureStore.put(active,"booking",saved.json);SecureStore.put(active,"finalAmount",amount);SecureStore.put(active,"verifiedKm",raw);SecureStore.put(active,"phase","COMPLETED");JSONArray history=state.optJSONArray("tripReceipts");if(history==null)history=new JSONArray();JSONArray limited=new JSONArray();limited.put(active);for(int i=0;i<Math.min(99,history.length());i++)limited.put(history.opt(i));SecureStore.put(state,"tripReceipts",limited);state.remove("activeTrip");}cacheBooking(state,saved);});return saved;
        },saved->{stopService(new Intent(this,TripLocationService.class));replaceBooking(saved);TripReminders.sync(this);home();message(getString(R.string.ui_booking_completed),TripRules.rupees(saved.amount())+getString(R.string.ui_and_your_payment_notes_have_been_saved_to_the_office_booking));})).show();
    }catch(Exception ex){showError(ex);}}
    private static void cacheBooking(JSONObject state,Booking saved){
        JSONArray old=state.optJSONArray("bookings"),updated=new JSONArray();boolean found=false;
        if(old!=null)for(int i=0;i<old.length();i++){JSONObject row=old.optJSONObject(i);if(row==null)continue;if(saved.id().equals(row.optString("id"))){updated.put(saved.json);found=true;}else updated.put(row);}
        if(!found)updated.put(saved.json);SecureStore.put(state,"bookings",updated);
    }
    private void replaceBooking(Booking saved){List<Booking> next=new ArrayList<>();boolean found=false;for(Booking b:bookings){if(b.id().equals(saved.id())){next.add(saved);found=true;}else next.add(b);}if(!found)next.add(saved);bookings=next;}
    private void replaceAndDetail(Booking saved){replaceBooking(saved);store.update(state->cacheBooking(state,saved));TripReminders.sync(this);detail(saved);}
    private void showOtherRunningTrip(){message(getString(R.string.ui_another_trip_is_open),getString(R.string.ui_only_in_progress_blocks));}
    private boolean selectTripWork(Booking booking){
        if(TripWorkState.otherInProgress(booking,bookings,active()))return false;
        JSONObject previous=active();boolean switching=previous!=null && !booking.id().equals(previous.optJSONObject("booking").optString("id"));
        if(switching){if(page.equals("close"))saveCloseDraft();stopService(new Intent(this,TripLocationService.class));}
        boolean[] allowed={false};store.update(state->allowed[0]=TripWorkState.activate(state,phone,booking,bookings));return allowed[0];
    }
    private JSONObject active(){return store.read().optJSONObject("activeTrip");}
    private JSONObject activeFor(Booking booking){JSONObject trip=active();return trip!=null && phone.equals(trip.optString("phone")) && trip.optJSONObject("booking").optString("id").equals(booking.id())?trip:null;}
    private void route(Booking booking){Uri.Builder url=Uri.parse("https://www.google.com/maps/dir/").buildUpon().appendQueryParameter("api","1").appendQueryParameter("travelmode","driving");url.appendQueryParameter("origin",booking.json.optString("from")).appendQueryParameter("destination",booking.json.optString("to"));open(new Intent(Intent.ACTION_VIEW,url.build()));}
    private void dial(String number){String normalized=TripRules.phone(number);if(normalized.isEmpty()){toast(getString(R.string.ui_no_valid_contact_number_is_available));return;}open(new Intent(Intent.ACTION_DIAL,Uri.parse("tel:+91"+normalized)));}
    private void open(Intent intent){try{startActivity(intent);}catch(ActivityNotFoundException ex){toast(getString(R.string.ui_no_app_is_available_for_this_action));}}
    private String statusLabel(String status){if("InProgress".equalsIgnoreCase(status))return getString(R.string.status_in_progress);if("Payment-due".equalsIgnoreCase(status))return getString(R.string.status_payment_due);if("Completed".equalsIgnoreCase(status))return getString(R.string.status_completed);if("Cancelled".equalsIgnoreCase(status))return getString(R.string.status_cancelled);if("New".equalsIgnoreCase(status))return getString(R.string.status_new);return status;}
    private interface Job<T>{T run() throws Exception;}
    private <T>void task(String title,Job<T> job,java.util.function.Consumer<T> success){task(title,job,success,false);}
    private <T>void task(String title,Job<T> job,java.util.function.Consumer<T> success,boolean quiet){if(busy)return;busy=true;if(!quiet){if(progress!=null)progress.setVisibility(View.VISIBLE);if(errorLine!=null){errorLine.setText(title);errorLine.setTextColor(MUTED);errorLine.setVisibility(View.VISIBLE);}enable(body,false);}
        worker.execute(()->{try{T result=job.run();handler.post(()->{if(isDestroyed())return;busy=false;if(!quiet){enable(body,true);if(progress!=null)progress.setVisibility(View.GONE);}if(errorLine!=null)errorLine.setVisibility(View.GONE);try{success.accept(result);}catch(Exception ex){showError(ex);}});}catch(Exception ex){handler.post(()->{if(isDestroyed())return;busy=false;if(!quiet){enable(body,true);if(progress!=null)progress.setVisibility(View.GONE);showError(ex);}else if(ex instanceof ApiClient.DriverNotRegistered){showError(ex);}});}});
    }
    private void enable(View view,boolean enabled){if(view==null)return;view.setEnabled(enabled);if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)enable(group.getChildAt(i),enabled);}
    private void showError(Exception error){
        if(error instanceof ApiClient.FareChanged && selected!=null && activeFor(selected)!=null){
            Booking booking=selected;if(page.equals("close"))saveCloseDraft();
            store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");if(trip!=null)trip.remove("fareReview");});openSettlement(booking);return;
        }
        if(error instanceof ApiClient.BookingNotAssigned){refresh();}
        if(error instanceof ApiClient.DriverNotRegistered){
            DriverLocationService.stop(this);
            stopService(new Intent(this,TripLocationService.class));
            store.update(state->{JSONObject trip=state.optJSONObject("activeTrip");if(trip!=null){SecureStore.put(trip,"phase","REVIEW");SecureStore.put(trip,"endedAt",TripRules.now());SecureStore.put(trip,"gpsGap",true);}state.remove("session");state.remove("cars");state.remove("bookings");});
            TripReminders.sync(this);phone="";cars.clear();bookings.clear();demo=false;login();
        }
        String message=error.getMessage();if(message==null||message.trim().isEmpty())message=getString(R.string.ui_could_not_reach_the_office_check_your_connection_and_try_again);if(errorLine!=null){errorLine.setText(message);errorLine.setTextColor(0xffa42a22);errorLine.setVisibility(View.VISIBLE);}message(getString(R.string.ui_please_check),message);}
    private void fatal(String error){shell(getString(R.string.ui_saved_trip_needs_attention),getString(R.string.ui_your_saved_trip_has_not_been_deleted),false);body.addView(text(error==null?getString(R.string.ui_could_not_open_saved_data):error,16,INK));body.addView(button(getString(R.string.ui_call_office),true,()->dial("9650313516")));}
    private void message(String title,String message){new AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton(getString(R.string.ui_ok),null).show();}
    private void toast(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout view=new LinearLayout(this);view.setOrientation(LinearLayout.VERTICAL);return view;}
    private LinearLayout row(){LinearLayout view=new LinearLayout(this);view.setOrientation(LinearLayout.HORIZONTAL);view.setGravity(Gravity.CENTER_VERTICAL);return view;}
    private GradientDrawable shape(int color,int radius){GradientDrawable drawable=new GradientDrawable();drawable.setColor(color);drawable.setCornerRadius(dp(radius));drawable.setStroke(dp(1),LINE);return drawable;}
    private LinearLayout card(){LinearLayout view=column();view.setPadding(dp(18),dp(18),dp(18),dp(18));view.setBackground(shape(Color.WHITE,18));view.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));return view;}
    private TextView text(String value,int size,int color){TextView view=new TextView(this);view.setText(value);view.setTextSize(size);view.setTextColor(color);view.setLineSpacing(dp(3),1);return view;}
    private TextView label(String name){TextView view=text(name,13,INK);view.setTypeface(null,Typeface.BOLD);view.setPadding(0,0,0,dp(7));return view;}
    private void heading(String title){TextView h=text(title,19,INK);h.setTypeface(null,Typeface.BOLD);h.setPadding(0,0,0,dp(12));body.addView(h);}
    private void headingIn(LinearLayout card,String title){TextView h=text(title,21,INK);h.setTypeface(null,Typeface.BOLD);h.setPadding(0,0,0,dp(12));card.addView(h);}
    private void value(LinearLayout view,String label,String value){TextView key=text(label.toUpperCase(Locale.ENGLISH),10,MUTED);key.setPadding(0,dp(9),0,dp(3));view.addView(key);view.addView(text(value==null||value.trim().isEmpty()?getString(R.string.ui_not_provided):value,15,INK));}
    private EditText input(String hint,int type){EditText view=new EditText(this);view.setSingleLine((type&InputType.TYPE_TEXT_FLAG_MULTI_LINE)==0);view.setInputType(type);view.setTextColor(INK);view.setHintTextColor(MUTED);view.setTextSize(15);view.setHint(hint);view.setPadding(dp(14),dp(13),dp(14),dp(13));view.setMinHeight(dp(50));view.setBackground(shape(BG,11));view.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));return view;}
    private Button button(String title,boolean primary,Runnable click){Button view=new Button(this);view.setText(title);view.setAllCaps(false);view.setTextSize(14);view.setTypeface(null,Typeface.BOLD);view.setTextColor(primary?Color.WHITE:GREEN);view.setBackground(shape(primary?GREEN:Color.WHITE,12));view.setMinHeight(dp(48));view.setMinimumHeight(dp(48));view.setPadding(dp(14),dp(9),dp(14),dp(9));view.setStateListAnimator(null);view.setOnClickListener(v->{if(!busy)click.run();});view.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));return view;}
    private void addWeighted(LinearLayout row,View view){row.addView(view,new LinearLayout.LayoutParams(0,-2,1));}
    private void gap(LinearLayout view,int width){view.addView(new View(this),new LinearLayout.LayoutParams(dp(width),1));}
    private void space(LinearLayout view,int height){view.addView(new View(this),new LinearLayout.LayoutParams(1,dp(height)));}
    private static JSONObject object(Object... pairs){JSONObject object=new JSONObject();for(int i=0;i<pairs.length;i+=2)SecureStore.put(object,(String)pairs[i],pairs[i+1]);return object;}
    private static JSONArray array(List<JSONObject> values){JSONArray result=new JSONArray();for(JSONObject item:values)result.put(item);return result;}
    private static List<JSONObject> jsonList(JSONArray array){List<JSONObject> result=new ArrayList<>();if(array!=null)for(int i=0;i<array.length();i++){JSONObject row=array.optJSONObject(i);if(row!=null)result.add(row);}return result;}
}
