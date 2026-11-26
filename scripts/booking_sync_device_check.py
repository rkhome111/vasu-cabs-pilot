#!/usr/bin/env python3
"""Two-minute Android booking sync against an isolated localhost backend only."""
import json, subprocess, threading, time
from datetime import datetime,timedelta
from zoneinfo import ZoneInfo
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
PACKAGE='com.vasucabs.driver.app.locationcheck'
CAR={'id':1,'registrationNo':'TEST-ONLY','driverName':'Kanhaiya','driverContactNo':'9000000001'}
DAY=datetime.now(ZoneInfo('Asia/Kolkata')).date().isoformat()
changed=False
unexpected=[]
searches=[]
def booking(identifier,amount):
    return {'id':identifier,'vehicle':CAR,'from':'Updated pickup' if changed else 'Original pickup','to':'Local test drop',
            'startTime':((datetime.now(ZoneInfo('Asia/Kolkata')).date()+timedelta(days=35)).isoformat() if identifier==2 else DAY)+'T23:00:00','endTime':((datetime.now(ZoneInfo('Asia/Kolkata')).date()+timedelta(days=35)).isoformat() if identifier==2 else DAY)+'T23:59:59','status':'New','bookingAmount':amount,'type':'MINI','tripType':'ONE_WAY'}
class Api(BaseHTTPRequestHandler):
    def log_message(self,*args):pass
    def reply(self,value,status=200):
        self.send_response(status);self.send_header('Content-Type','application/json');self.end_headers();self.wfile.write(json.dumps(value).encode())
    def do_POST(self):
        self.rfile.read(int(self.headers.get('Content-Length',0)))
        if self.path=='/api/driver/login':self.reply({'mobileNo':'9000000001','vehicles':[CAR]})
        elif '/bookings/search' in self.path:
            searches.append(time.monotonic());rows=[booking(1,2500 if changed else 1000)]
            if changed:rows.append(booking(2,1800))
            self.reply({'content':rows,'totalPages':1,'last':True})
        else:unexpected.append(self.path);self.reply({},404)
    def do_GET(self):
        global changed
        if self.path=='/api/driver/9000000001/bookings/784':
            changed=True;self.reply({'details':'This booking is not assigned to your driver mobile number.'},404)
        else:unexpected.append(self.path);self.reply({},404)
    def do_PUT(self):
        self.rfile.read(int(self.headers.get('Content-Length',0)))
        if self.path=='/api/driver/9000000001/location':self.reply({'available':True})
        else:unexpected.append(self.path);self.reply({},404)
def adb(*args):return subprocess.run(['adb','-s','emulator-5554',*args],check=True,capture_output=True,text=True)
def main():
    adb('shell','am','force-stop','com.vasucabs.driver.app')
    server=ThreadingHTTPServer(('127.0.0.1',18090),Api)
    threading.Thread(target=server.serve_forever,daemon=True).start()
    try:
        for path in ['app/build/outputs/apk/debug/app-debug.apk','app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk']:
            print(adb('install','-r',str(ROOT/path)).stdout.strip(),flush=True)
        for permission in ['android.permission.ACCESS_COARSE_LOCATION','android.permission.ACCESS_FINE_LOCATION','android.permission.POST_NOTIFICATIONS']:
            adb('shell','pm','grant',PACKAGE,permission)
        adb('shell','input','keyevent','KEYCODE_WAKEUP');adb('shell','wm','dismiss-keyguard')
        print('Running actual two-minute background timer against localhost; no production bookings touched.',flush=True)
        run=adb('shell','am','instrument','-w','-e','checkBookingSync','true',PACKAGE+'.test/com.vasucabs.driver.app.ReminderDeviceCheck')
        print(run.stdout,flush=True)
        assert 'PASS:' in run.stdout and 'FAIL:' not in run.stdout,run.stdout
        assert not unexpected,unexpected
        assert changed and len(searches)>=3,searches
    finally:
        subprocess.run(['adb','-s','emulator-5554','shell','am','force-stop',PACKAGE],capture_output=True)
        server.shutdown()
if __name__=='__main__':main()
