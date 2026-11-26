#!/usr/bin/env python3
"""Inject a plausible short drive into the isolated Android GPS meter."""
import json,subprocess,threading,time
from datetime import datetime
from zoneinfo import ZoneInfo
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1];PACKAGE='com.vasucabs.driver.app.locationcheck'
car={'id':1,'registrationNo':'GPS-TEST','driverName':'GPS test','driverContactNo':'9000000001'}
day=datetime.now(ZoneInfo('Asia/Kolkata')).date().isoformat()
row={'id':61,'vehicle':car,'from':'Test start','to':'Test end','startTime':day+'T10:00:00','endTime':day+'T23:59:59','status':'InProgress','bookingAmount':3600,'grossBookingAmount':4000,'discountAmount':400,'comment':None}
unexpected=[]
class Api(BaseHTTPRequestHandler):
 def log_message(self,*args):pass
 def reply(self,data,status=200):
  self.send_response(status);self.send_header('Content-Type','application/json');self.end_headers();self.wfile.write(json.dumps(data).encode())
 def do_POST(self):
  self.rfile.read(int(self.headers.get('Content-Length',0)))
  if self.path=='/api/driver/login':self.reply({'mobileNo':'9000000001','vehicles':[car]})
  elif '/bookings/search' in self.path:self.reply({'content':[row],'last':True,'totalPages':1})
  else:unexpected.append(self.path);self.reply({},404)
 def do_GET(self):
  if self.path=='/api/driver/9000000001/bookings/61':self.reply(row)
  else:unexpected.append(self.path);self.reply({},404)
 def do_PUT(self):
  body=json.loads(self.rfile.read(int(self.headers.get('Content-Length',0))) or '{}')
  if self.path=='/api/driver/9000000001/location':
   assert 'elapsedRealtimeMillis' not in body
   self.reply({'available':True})
  else:unexpected.append(self.path);self.reply({},404)
def adb(*args):return subprocess.run(['adb','-s','emulator-5554',*args],check=True,capture_output=True,text=True)
def main():
 server=ThreadingHTTPServer(('127.0.0.1',18090),Api);threading.Thread(target=server.serve_forever,daemon=True).start()
 position=[85.39,26.12];running=True
 def fixes():
  while running:
   adb('emu','geo','fix',str(position[0]),str(position[1]));time.sleep(.5)
 threading.Thread(target=fixes,daemon=True).start()
 try:
  for path in ['app/build/outputs/apk/debug/app-debug.apk','app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk']:print(adb('install','-r',str(ROOT/path)).stdout.strip(),flush=True)
  for permission in ['android.permission.ACCESS_COARSE_LOCATION','android.permission.ACCESS_FINE_LOCATION','android.permission.POST_NOTIFICATIONS']:adb('shell','pm','grant',PACKAGE,permission)
  adb('shell','input','keyevent','KEYCODE_WAKEUP');adb('shell','wm','dismiss-keyguard')
  process=subprocess.Popen(['adb','-s','emulator-5554','shell','am','instrument','-w','-e','checkGpsMeter','true',PACKAGE+'.test/com.vasucabs.driver.app.ReminderDeviceCheck'],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
  output=[]
  for line in process.stdout:
   print(line,end='',flush=True);output.append(line)
   if 'METER_READY' in line:
    def drive():
     for lon,lat in [(85.3905,26.1205),(85.391,26.121),(85.3915,26.1215)]:time.sleep(5);position[:]=[lon,lat]
    threading.Thread(target=drive,daemon=True).start()
   elif 'CAPTURE_END' in line:position[:]=[85.392,26.122]
  process.wait();joined=''.join(output)
  assert 'PASS:' in joined and 'FAIL:' not in joined,joined
  assert not unexpected,unexpected
 finally:
  running=False;subprocess.run(['adb','-s','emulator-5554','shell','am','force-stop',PACKAGE],capture_output=True);server.shutdown()
if __name__=='__main__':main()
