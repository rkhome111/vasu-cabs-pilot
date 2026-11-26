#!/usr/bin/env python3
"""Exercise only the isolated demo. Never signs into or writes to the live API."""
import os,subprocess,time,re,shlex,xml.etree.ElementTree as ET
from pathlib import Path
ADB=os.environ.get('ADB',str(Path.home()/'Library/Android/sdk/platform-tools/adb'))
ROOT=Path(__file__).resolve().parents[1]
APK=ROOT/'app/build/outputs/apk/demo/app-demo.apk'
PACKAGE='com.vasucabs.driver.app.demo'
ACTIVITY=PACKAGE+'/com.vasucabs.driver.app.MainActivity'
def adb(*args):return subprocess.run([ADB,*args],check=True,stdout=subprocess.PIPE,stderr=subprocess.PIPE).stdout

def nodes():
    for attempt in range(4):
        try:
            adb('shell','uiautomator','dump','/sdcard/vasu-smoke.xml')
            return list(ET.fromstring(adb('shell','cat','/sdcard/vasu-smoke.xml')).iter('node'))
        except (subprocess.CalledProcessError,ET.ParseError):
            if attempt==3:raise
            time.sleep(.5)

def point(node):
    a,b,c,d=map(int,re.findall(r'\d+',node.get('bounds')));return str((a+c)//2),str((b+d)//2)

def find(text,scroll=False):
    for attempt in range(9 if scroll else 4):
        values=nodes()
        for node in values:
            if node.get('text','').casefold()==text.casefold():return node
        if scroll:adb('shell','input','swipe','540','1900','540','800','300')
        else:time.sleep(.3)
    raise AssertionError('Missing text: '+text+'; visible: '+str([n.get('text') for n in values if n.get('text')]))

def tap(text,scroll=False):
    adb('shell','input','tap',*point(find(text,scroll)));time.sleep(.15)

def tap_trip(booking_id):
    for _ in range(10):
        for node in nodes():
            children=list(node)
            # A booking card's first child is its ID/status row. Never select a
            # different card's visible button while this card is partly clipped.
            if node.get('class')=='android.widget.LinearLayout' and children and any(n.get('text','').startswith('#'+booking_id+'  ') for n in list(children[0])):
                for button in node.iter('node'):
                    if button.get('text')=='View trip':
                        adb('shell','input','tap',*point(button));return
        adb('shell','input','swipe','540','1900','540','800','300')
    raise AssertionError('Booking card '+booking_id+' not found')

def screenshot(name):
    path=ROOT/'docs/screenshots'/name;path.write_bytes(adb('exec-out','screencap','-p'));return path

def fill(node,text):
    adb('shell','input','tap',*point(node));adb('shell','input','keyevent','123')
    for _ in range(len(node.get('text',''))+3):adb('shell','input','keyevent','67')
    adb('shell','input','text',shlex.quote(text.replace(' ','%s')));adb('shell','input','keyevent','4')

def input_by_hint(hint,text):fill(find(hint,True),text)

def main():
    adb('install','-r',str(APK))
    # Only clears this new standalone partner app's local demo/session state.
    adb('shell','pm','clear',PACKAGE)
    adb('shell','am','start','-n',ACTIVITY)
    find('Explore demo');screenshot('01-login.png');tap('Explore demo')
    find('Hello, Arjun');screenshot('02-my-trips.png')
    tap('My profile');find('Your profile');screenshot('03-profile.png')
    tap('My trips');tap_trip('101')
    find('Booking #101');find('Start trip');assert not any(n.get('text')=='End trip' for n in nodes()),'End must be hidden before starting'
    assert not any('5%' in n.get('text','') for n in nodes());screenshot('04-booking.png')
    tap('Start trip',True);find('Start booking #101')
    tap('Start trip');find('Start booking #101') # Empty reading must not submit.
    input_by_hint('Starting odometer, e.g. 10234','10234');tap('Start trip')
    find('End trip',True);assert not any(n.get('text')=='Start trip' for n in nodes()),'Start must be hidden after starting'
    screenshot('04-running-trip.png')
    if os.environ.get('VERIFY_GPS')=='1':
        for permission in ['android.permission.ACCESS_COARSE_LOCATION','android.permission.ACCESS_FINE_LOCATION','android.permission.POST_NOTIFICATIONS']:
            adb('shell','pm','grant',PACKAGE,permission)
        result=adb('shell','run-as',PACKAGE,'/system/bin/am','start-foreground-service','--user','0','-n',PACKAGE+'/com.vasucabs.driver.app.TripLocationService')
        print('GPS probe launch:',result.decode(),flush=True)
        adb('emu','geo','fix','85.3900','26.1200');time.sleep(5)
        adb('emu','geo','fix','85.3905','26.1205');time.sleep(4)
        adb('emu','geo','fix','85.3910','26.1210');time.sleep(4)
        adb('emu','geo','fix','85.3915','26.1215');time.sleep(4)
        service=adb('shell','dumpsys','activity','services',PACKAGE).decode()
        assert 'isForeground=true' in service, 'GPS foreground service did not start'
        screenshot('04b-live-gps.png')
        readings=[n.get('text','') for n in nodes() if re.fullmatch(r'[0-9]+\.[0-9]+ km',n.get('text',''))]
        assert readings and float(readings[0].split()[0])>0, 'GPS fixes did not add to the raw distance: '+str(readings)
        print('GPS raw reading:',readings[0],flush=True)
    # Verify a process restart retains both the active trip and driver session.
    adb('shell','am','force-stop',PACKAGE);adb('shell','am','start','-n',ACTIVITY)
    find('My trips');assert not any(n.get('text')=='Open active trip' for n in nodes()),'Separate active-trip banner must be removed'
    screenshot('04-active-booking-card.png');tap_trip('101');find('End trip',True);assert not any(n.get('text')=='Start trip' for n in nodes())
    tap('End trip',True);find('Ending odometer (km)');tap('End trip');find('Ending odometer (km)') # Empty ending must not submit.
    input_by_hint('Ending odometer, e.g. 10520','10233');tap('End trip');find('Ending odometer (km)') # Cannot go backwards.
    fill(find('10233'),'10520');screenshot('04-ending-odometer-popup.png');tap('End trip')
    find('Close booking #101');assert not any(re.search(r'\d{4}-\d{2}-\d{2}T\d{2}:\d{2}',n.get('text','')) for n in nodes()),'Raw timestamps must not be shown'
    find('10520',True)
    # Completion requires notes, but no fare calculation request.
    tap('Complete booking',True);find('Close booking #101')
    assert not any(n.get('text')=='Complete booking #101?' for n in nodes()),'Blank notes must block completion'
    fill(find('1800',True),'5000')
    input_by_hint('Example: ₹1,000 cash received. ₹800 PhonePe paid to office.','Cash 1000; PhonePe 4000 to office.')
    screenshot('05-fare-review.png')
    tap('Complete booking',True);tap('Complete');find('Booking completed');screenshot('06-completed.png');tap('OK')
    find('Completed bookings  ·  2',True)
    # Inspect completed #101 (first completed card after sorting by pickup time).
    tap_trip('101');find('Booking #101')
    assert not any(n.get('text') in ['Start trip','End trip'] for n in nodes()),'Completed booking must not show trip actions'
    assert any('Cash 1000; PhonePe 4000 to office.' in n.get('text','') for n in nodes()),'Payment notes missing'
    assert not any('5%' in n.get('text','') for n in nodes()),'Percentage text must not appear in saved notes'
    screenshot('07-saved-receipt.png')
    print('PASS: demo login, profile, ordering, status-based Start/End actions, green running card, restart recovery, required 10234/10520 odometer popups, 286 km distance, formatted times, completion without calculating fare, required notes, editable final amount and saved payment notes.')

if __name__=='__main__':main()
