#!/usr/bin/env python3
"""Automatic end-trip fare approval and rejection against an isolated mock backend."""
import json,subprocess,threading,time,copy
from datetime import datetime,timedelta,timezone
from zoneinfo import ZoneInfo
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
PACKAGE='com.vasucabs.driver.app.locationcheck'
CAR={'id':1,'registrationNo':'CLOSURE-TEST','driverName':'Test driver','driverContactNo':'9000000001'}
day=datetime.now(ZoneInfo('Asia/Kolkata')).date().isoformat()
row={};other={};writes=[];unexpected=[];calculations=[];choice="";discount=0
class Api(BaseHTTPRequestHandler):
    def log_message(self,*args):pass
    def body(self):return json.loads(self.rfile.read(int(self.headers.get('Content-Length',0))) or '{}')
    def reply(self,value,status=200):
        self.send_response(status);self.send_header('Content-Type','application/json');self.end_headers();self.wfile.write(json.dumps(value).encode())
    def do_POST(self):
        body=self.body()
        if self.path=='/api/driver/login':self.reply({'mobileNo':'9000000001','vehicles':[CAR]})
        elif '/bookings/search' in self.path:self.reply({'content':[row,other],'totalPages':1,'last':True})
        elif self.path=='/api/driver/9000000001/bookings/41/start':
            assert row['status']=='New' and body['odometerKilometers']==1000,body
            assert body['latitude']==26.12,body
            row['status']='InProgress'
            row['tripDetails']={'startedAt':body['observedAt'],'startLatitude':body['latitude'],'startLongitude':body['longitude'],'startOdometerKilometers':1000,'gpsKilometers':0}
            self.reply(row)
        elif self.path=='/api/driver/9000000001/bookings/41/road-distance':
            assert body['vehicleId']==1 and abs(body['latitude']-26.12)<0.001,body
            if choice=='UNAVAILABLE_404':self.reply({'details':'Road endpoint unavailable'},404)
            else:self.reply({'roadKilometers':50,'estimatedKilometers':50,'source':'GOOGLE_DIRECTIONS'})
        elif self.path=='/api/driver/9000000001/bookings/41/recalculate':
            assert body['bookingId']==41 and body['startKilometer']==1000 and body['endKilometer']==1100,body
            calculations.append(choice)
            if choice.startswith('UNAVAILABLE'):self.reply({'details':'Fare service unavailable'},404 if choice.endswith('404') else 503);return
            proposed=2000-discount+(500 if choice in ['ACCEPT','REJECT'] else 0)
            self.reply({'bookingId':41,'type':'MINI','grossFare':proposed+discount,'discountAmount':discount,'totalFare':proposed,'recommendedAmount':proposed})
        elif self.path=='/api/driver/9000000001/bookings/41/stop':
            assert body['odometerKilometers']==1100 and body['startOdometerKilometers']==1000,body
            row['tripDetails'].update({'endLatitude':body['latitude'],'endLongitude':body['longitude'],'stoppedAt':body['observedAt'],
                'endOdometerKilometers':1100,'drivenKilometers':100})
            self.reply(row)
        else:unexpected.append(self.path);self.reply({'details':'Unexpected request'},404)
    def do_GET(self):
        if self.path=='/api/driver/9000000001/bookings/41':self.reply(row)
        elif self.path=='/api/driver/9000000001/bookings/42':self.reply(other)
        else:unexpected.append(self.path);self.reply({},404)
    def do_PUT(self):
        body=self.body()
        if self.path=='/api/driver/9000000001/location':self.reply({'available':True})
        elif self.path=='/api/driver/9000000001/bookings/41':
            expected=2000-discount+(500 if choice=='ACCEPT' else 0)
            assert body['status']=='Completed' and body['bookingAmount']==expected,body
            assert body['tripExpense']==(0 if discount==0 else 3001),body
            assert body['expectedBookingAmount']==2000-discount,body
            if choice in ['ACCEPT','UNCHANGED']:assert body['quotedFare']==expected and body['recalculation']['bookingId']==41,body
            else:assert 'recalculation' not in body and 'quotedFare' not in body,body
            if choice=='REJECT':assert 'User has denied extra payment.' in body['comment'],body
            assert 'टोल का भुगतान हो गया' in body['comment'],body
            assert 'Cash collected for test booking' not in body['comment'] and 'null' not in body['comment'],body
            assert len(body['comment'])==512 and '[Driver trip' not in body['comment'] and 'Odometer' not in body['comment'] and 'Payment notes:' not in body['comment'],body
            assert body['from']=='Test pickup' and body['to']=='Test drop' and body['vehicleId']=='1',body
            writes.append(copy.deepcopy(body));row.update({k:v for k,v in body.items() if k!='vehicleId'});self.reply(row)
        else:unexpected.append(self.path);self.reply({},404)
def adb(*args):return subprocess.run(['adb','-s','emulator-5554',*args],check=True,capture_output=True,text=True)
def main():
    global row,other,choice,discount
    # Emulator GPS fixes are global; keep them out of the regular app's live session.
    adb('shell','am','force-stop','com.vasucabs.driver.app')
    server=ThreadingHTTPServer(('127.0.0.1',18090),Api);threading.Thread(target=server.serve_forever,daemon=True).start()
    running=True
    def fixes():
        while running:
            adb('emu','geo','fix','85.39','26.12');time.sleep(1)
    threading.Thread(target=fixes,daemon=True).start()
    try:
        for path in ['app/build/outputs/apk/debug/app-debug.apk','app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk']:
            print(adb('install','-r',str(ROOT/path)).stdout.strip(),flush=True)
        for permission in ['android.permission.ACCESS_COARSE_LOCATION','android.permission.ACCESS_FINE_LOCATION','android.permission.POST_NOTIFICATIONS']:
            adb('shell','pm','grant',PACKAGE,permission)
        adb('shell','input','keyevent','KEYCODE_WAKEUP');adb('shell','wm','dismiss-keyguard')
        for choice,discount in [("ACCEPT",0),("REJECT",0),("ACCEPT",200),("REJECT",200),("UNCHANGED",200),("UNAVAILABLE",200),("UNAVAILABLE_404",200)]:
            row={'id':41,'vehicle':CAR,'from':'Test pickup','to':'Test drop','tripType':'ONE_WAY','type':'MINI','mobileNo':'9000000002',
                'startTime':day+'T10:00:00','endTime':day+'T23:59:59','status':'InProgress','bookingAmount':2000-discount,'grossBookingAmount':2000,'discountAmount':discount,'bookedKilometers':105,'comment':None,
                'tripDetails':{'startedAt':(datetime.now(timezone.utc)-timedelta(hours=1)).isoformat(),'startLatitude':26,'startLongitude':85,'startOdometerKilometers':1000}}
            other=copy.deepcopy(row);other.update({'id':42,'status':'Payment-due','startTime':day+'T11:00:00'})
            other['tripDetails'].update({'startedAt':(datetime.now(timezone.utc)-timedelta(hours=3)).isoformat(),'stoppedAt':(datetime.now(timezone.utc)-timedelta(hours=2)).isoformat(),'startOdometerKilometers':900,'endOdometerKilometers':1000,'drivenKilometers':100})
            if choice=='ACCEPT' and discount==0:row.update({'status':'New','tripDetails':None})
            result=adb('shell','am','instrument','-w','-e','checkTripClosure','true','-e','closureDiscount',str(discount),'-e','closureChoice',choice,PACKAGE+'.test/com.vasucabs.driver.app.ReminderDeviceCheck')
            print(result.stdout,flush=True)
            assert 'PASS:' in result.stdout and 'FAIL:' not in result.stdout,result.stdout
            assert row['status']=='Completed' and row['bookingAmount']==2000-discount+(500 if choice=='ACCEPT' else 0) and row['tripDetails']['drivenKilometers']==100
            assert row['discountAmount']==discount
            adb('shell','am','force-stop',PACKAGE)
        assert len(writes)==7 and len(calculations)==7 and not unexpected,(writes,calculations,unexpected)
        print('PASS: seven automatic fare checks and completions: Accept/Reject with and without discount, unchanged fare, HTTP 503/404 fallback; exact denial comment, same booking/car/reservation and saved 100 km.',flush=True)
    finally:
        running=False
        subprocess.run(['adb','-s','emulator-5554','shell','am','force-stop',PACKAGE],capture_output=True)
        server.shutdown()
if __name__=='__main__':main()
