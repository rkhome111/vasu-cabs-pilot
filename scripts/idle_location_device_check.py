#!/usr/bin/env python3
"""Exercise idle background uploads on an isolated emulator app against localhost only."""
import json, subprocess, threading, time, sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
PACKAGE='com.vasucabs.driver.app.locationcheck'
CAR={'id':1,'registrationNo':'LOCATION-CHECK','driverName':'Location check','driverContactNo':'9000000001'}
reports=[];unexpected=[]
class Api(BaseHTTPRequestHandler):
    def log_message(self,*args):pass
    def do_POST(self):
        self.rfile.read(int(self.headers.get('Content-Length',0)))
        if self.path=='/api/driver/login': self.reply({'mobileNo':'9000000001','vehicles':[CAR]})
        elif '/bookings/search' in self.path:self.reply({'content':[],'totalPages':1,'last':True})
        else:unexpected.append(self.path);self.reply({},404)
    def do_PUT(self):
        payload=json.loads(self.rfile.read(int(self.headers.get('Content-Length',0))))
        if self.path=='/api/driver/9000000001/location':reports.append(payload);self.reply({'available':True})
        else:unexpected.append(self.path);self.reply({},404)
    def reply(self,value,status=200):
        self.send_response(status);self.send_header('Content-Type','application/json');self.end_headers();self.wfile.write(json.dumps(value).encode())
def adb(*args,check=True):return subprocess.run(['adb','-s','emulator-5554',*args],check=check,capture_output=True,text=True)
def main():
    profile='--profile' in sys.argv
    server=ThreadingHTTPServer(('0.0.0.0',18090),Api);threading.Thread(target=server.serve_forever,daemon=True).start()
    for path in ['app/build/outputs/apk/debug/app-debug.apk','app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk']:
        print(adb('install','-r',str(ROOT/path)).stdout.strip(),flush=True)
    for permission in ['android.permission.ACCESS_COARSE_LOCATION','android.permission.ACCESS_FINE_LOCATION','android.permission.POST_NOTIFICATIONS']:
        adb('shell','pm','grant',PACKAGE,permission)
    # Keep the regular app's saved state and services separate from injected emulator fixes.
    adb('shell','am','force-stop','com.vasucabs.driver.app')
    process=subprocess.Popen(['adb','-s','emulator-5554','shell','am','instrument','-w','-e','checkProfileSettings' if profile else 'checkIdleLocationSharing','true',PACKAGE+'.test/com.vasucabs.driver.app.ReminderDeviceCheck'],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
    try:
        deadline=time.monotonic()+50
        while process.poll() is None and time.monotonic()<deadline:
            if not profile:adb('emu','geo','fix','85.3900','26.1200')
            time.sleep(1)
        if process.poll() is None:process.terminate();raise AssertionError('Device check timed out')
        output=process.communicate()[0];print(output,flush=True)
        assert 'PASS:' in output and 'FAIL:' not in output,output
        if profile:
            assert len(reports)==0,'Profile check should send no location report'
            assert not unexpected,unexpected
            print('PASS: isolated Android profile, language, Back and logout checks; no production requests or booking mutations.')
            return
        assert len(reports)==1,f'Expected one throttled report, got {len(reports)}'
        assert not unexpected,unexpected
        report=reports[0]
        assert 'bookingId' not in report and 'gpsKilometers' not in report,'Idle report must not invent trip details'
        assert report['simulated'] is True,'Emulator fix must be labelled simulated'
        assert abs(report['latitude']-26.12)<.001 and abs(report['longitude']-85.39)<.001
        print('PASS: one real Android idle GPS HTTP upload, isolated mock server; no production requests or booking mutations.')
    finally:
        if process.poll() is None:process.terminate()
        adb('shell','am','force-stop',PACKAGE,check=False);server.shutdown()
if __name__=='__main__':main()
