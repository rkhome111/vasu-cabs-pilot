package com.vasucabs.driver.app;

import org.json.*;
import org.junit.Test;
import java.time.LocalDate;
import java.util.List;
import static org.junit.Assert.*;

public class NewBookingRulesTest {
    private static final String PHONE="9000000001";
    private static final LocalDate TODAY=LocalDate.of(2026,11,11);
    private Booking booking(int id,LocalDate day,String phone,String status)throws Exception{return new Booking(ApiClientTest.booking(id,ApiClientTest.car(1,phone)).put("startTime",day+"T14:00:00").put("status",status));}
    @Test public void initialSyncIsSilentAndEveryPickupDateAnnouncesAfterThat()throws Exception{
        JSONObject state=new JSONObject();assertTrue(NewBookingRules.observe(state,PHONE,List.of(booking(1,TODAY,PHONE,"New")),TODAY).isEmpty());
        var received=NewBookingRules.observe(state,PHONE,List.of(booking(1,TODAY,PHONE,"New"),booking(2,TODAY.plusMonths(2),PHONE,"New"),booking(3,TODAY.minusMonths(2),PHONE,"New")),TODAY);
        assertEquals(2,received.size());assertEquals("2",received.get(0).id());assertEquals("3",received.get(1).id());assertEquals(120000,NewBookingRules.INTERVAL_MILLIS);
    }
    @Test public void repeatsEditsDateChangesAndReappearanceDoNotRepeatAcrossMidnight()throws Exception{
        JSONObject state=new JSONObject();NewBookingRules.observe(state,PHONE,List.of(),TODAY);Booking future=booking(1,TODAY.plusDays(5),PHONE,"New");
        assertEquals(1,NewBookingRules.observe(state,PHONE,List.of(future),TODAY).size());
        future.json.put("startTime",TODAY+"T15:00:00").put("from","Edited pickup");
        state=new JSONObject(state.toString());assertTrue(NewBookingRules.observe(state,PHONE,List.of(future),TODAY.plusDays(1)).isEmpty());
        NewBookingRules.observe(state,PHONE,List.of(),TODAY.plusDays(1));assertTrue(NewBookingRules.observe(state,PHONE,List.of(future),TODAY.plusDays(2)).isEmpty());
        assertEquals(1,NewBookingRules.observe(state,PHONE,List.of(booking(2,TODAY.plusDays(9),PHONE,"New")),TODAY.plusDays(2)).size());
    }
    @Test public void onlyNewAssignedBookingsCountAndKnownStatusResetIsNotANewReceipt()throws Exception{
        JSONObject state=new JSONObject();NewBookingRules.observe(state,PHONE,List.of(),TODAY);Booking cancelled=booking(4,TODAY,PHONE,"Cancelled");
        var rows=List.of(booking(1,TODAY.plusDays(1),PHONE,"New"),booking(2,TODAY,"9000000099","New"),booking(3,TODAY,PHONE,"InProgress"),cancelled);
        assertEquals(1,NewBookingRules.observe(state,PHONE,rows,TODAY).size());cancelled.json.put("status","New");assertTrue(NewBookingRules.observe(state,PHONE,rows,TODAY).isEmpty());
    }
    @Test public void migrationDoesNotReadEveryExistingFutureBookingAloud()throws Exception{
        JSONObject state=new JSONObject().put("bookingReceipts",new JSONObject().put(PHONE,new JSONObject().put("date",TODAY.toString()).put("ids",new JSONArray().put("1"))));
        Booking old=booking(2,TODAY.plusMonths(1),PHONE,"New");assertTrue(NewBookingRules.observe(state,PHONE,List.of(old),TODAY).isEmpty());
        assertEquals(1,NewBookingRules.observe(state,PHONE,List.of(old,booking(3,TODAY.plusMonths(2),PHONE,"New")),TODAY).size());
        assertTrue(NewBookingRules.observe(state,"9000000099",List.of(booking(4,TODAY,"9000000099","New")),TODAY).isEmpty());
    }
    @Test public void englishIncludesGreetingDriverNumberDateAndRoute()throws Exception{
        Booking row=booking(784,LocalDate.of(2026,11,25),PHONE,"New");row.json.put("from","Patna").put("to","Darbhanga");
        assertEquals("Hello Kanhaiya Ji, new booking received for 25 November 2026. Booking number 784. From Patna to Darbhanga.",NewBookingRules.message(" Kanhaiya Ji ",row,false));
    }
    @Test public void hindiIncludesGreetingDriverNumberDateAndRoute()throws Exception{
        Booking row=booking(784,LocalDate.of(2026,11,25),PHONE,"New");row.json.put("from","पटना").put("to","दरभंगा");
        String message=NewBookingRules.message("कन्हैया जी",row,true);
        assertEquals("नमस्ते कन्हैया जी, 25 नवंबर 2026 के लिए नई बुकिंग मिली है। बुकिंग नंबर 784। पटना से दरभंगा तक।",message);
        assertFalse(message.contains("जी जी"));
    }
}
