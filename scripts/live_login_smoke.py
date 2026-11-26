#!/usr/bin/env python3
"""Read-only live login checks. Does not start, complete, or edit any booking."""
import importlib.util,json,re,time,urllib.request
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('emulator_ui',ROOT/'scripts/emulator_smoke.py')
ui=importlib.util.module_from_spec(spec);spec.loader.exec_module(ui)
PACKAGE='com.vasucabs.driver.app'
ACTIVITY=PACKAGE+'/com.vasucabs.driver.app.MainActivity'
api='http://127.0.0.1:8090'

def request(path,body=None):
    req=urllib.request.Request(api+path,data=None if body is None else json.dumps(body).encode(),headers={'Content-Type':'application/json'})
    with urllib.request.urlopen(req,timeout=15) as response:return json.load(response)

def numbers(value):
    phone=re.sub(r'\D','',value or '')
    if len(phone)==12 and phone.startswith('91'):phone=phone[2:]
    return phone if re.fullmatch(r'[6-9][0-9]{9}',phone) else ''

def texts():return [n.get('text','') for n in ui.nodes() if n.get('text')]

cars=request('/vehicle/register-vehicle')
phone=next(numbers(c.get('driverContactNo')) for c in cars if numbers(c.get('driverContactNo')))
unknown='9000000088'
assert unknown not in {numbers(c.get('driverContactNo')) for c in cars}
ui.adb('shell','am','start','-n',ACTIVITY)
ui.find('10-digit mobile number')
assert 'Explore demo' not in texts(),'Demo option must not appear in the live app'
ui.screenshot('live-01-login.png')
ui.input_by_hint('10-digit mobile number',unknown);ui.tap('Continue');ui.find('Please check')
assert any('registered' in text.lower() for text in texts()),'Unknown driver must be rejected by backend'
ui.tap('OK')
ui.input_by_hint('10-digit mobile number',phone);ui.tap('Continue');ui.find('My trips')
ui.screenshot('live-02-dashboard.png')
visible=texts()
assert not any('DEMO' in text for text in visible)
today=[text for text in visible if text.startswith('Today’s bookings')]
assert today,'Dashboard must begin with today\'s bookings'
if any(text.startswith('Upcoming trips') for text in visible):
    assert next(i for i,t in enumerate(visible) if t.startswith('Today’s bookings')) < next(i for i,t in enumerate(visible) if t.startswith('Upcoming trips'))
ui.adb('shell','am','force-stop',PACKAGE);ui.adb('shell','am','start','-n',ACTIVITY)
ui.find('My trips')
assert '10-digit mobile number' not in texts(),'Saved driver login must survive app restart'
ui.screenshot('live-03-saved-login.png')
# Explicit sign out once, leaving the visible emulator at first-page login.
ui.tap('My profile');ui.tap('Sign out',True);ui.find('10-digit mobile number')
ui.screenshot('live-04-ready-login.png')
print('PASS: live backend rejects unknown number, registered driver logs in, today appears first, login survives restart, explicit sign out leaves login page. No live bookings were edited.')
