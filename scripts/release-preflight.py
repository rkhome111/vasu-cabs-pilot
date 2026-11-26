#!/usr/bin/env python3
"""Read-only checks that distinguish a signed bundle from a working public backend."""
import argparse,json,sys
from pathlib import Path
from urllib.request import Request,urlopen
from urllib.error import HTTPError
from urllib.parse import urlparse
parser=argparse.ArgumentParser();parser.add_argument('--api-root');parser.add_argument('--output',default='build/releases/1.0.30/com.vasucabs.driver.app/backend-preflight.json');args=parser.parse_args()
props=dict(line.split('=',1) for line in Path('release.properties').read_text().splitlines() if '=' in line and not line.startswith('#'))
root=(args.api_root or props['apiRoot']).rstrip('/')
if urlparse(root).scheme!='https':raise SystemExit('Release backend must use HTTPS.')
checks=[]
for path,payload,expected in [('/driver-privacy.html',None,200),('/api/driver/login',{},400),('/api/driver/0000000000/bookings/0/recalculate',{},400)]:
    req=Request(root+path,data=None if payload is None else json.dumps(payload).encode(),headers={'Content-Type':'application/json'})
    try:
        with urlopen(req,timeout=15) as response:status=response.status;body=response.read().decode();error=None
    except HTTPError as ex:status=ex.code;body=ex.read().decode();error=None
    except Exception as ex:status=None;body='';error=type(ex).__name__
    okay=status==expected and ('Vasu Cabs Driver Partner' in body if payload is None else 'static resource' not in body.lower())
    checks.append({'path':path,'status':status,'expected':expected,'passed':okay,'error':error})
result={'apiRoot':root,'readyForLiveDriverSignIn':all(c['passed'] for c in checks),'checks':checks}
Path(args.output).parent.mkdir(parents=True,exist_ok=True);Path(args.output).write_text(json.dumps(result,indent=2)+'\n')
for c in checks:print(c['path'],c['status'],'PASS' if c['passed'] else 'FAIL')
print('Public backend ready:',result['readyForLiveDriverSignIn'])
sys.exit(0 if result['readyForLiveDriverSignIn'] else 1)
