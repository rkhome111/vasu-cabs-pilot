# Vasu Cabs Driver Partner

A separate native Android pilot app in Documents. Package: `com.vasucabs.driver.app`.
Version 1.0.21 uses dedicated driver login and booking routes in `cab-api`.
The backend validates registered mobile numbers and scopes bookings to the driver's
current cars. Trip endpoints and latest driver location are now stored in nullable
backend columns. Existing customer/admin APIs are preserved.

## Live emulator

The visible Android emulator is running the **live app**, not demo mode, against
`http://10.0.2.2:8090` (the Mac's local backend with the live database). Enter the number registered under a car's driver contact on the login page.
After successful validation, login is saved in encrypted storage and survives app
restarts. Explicit Sign out or removal of the registered driver number clears it.

The configured public HTTPS API currently passes the login, fare and privacy
preflight checks. Default/release builds use HTTPS. Only debug builds can allow
HTTP to the emulator host `10.0.2.2`; arbitrary cleartext hosts remain blocked.

[Live emulator APK](build/releases/1.0.7/com.vasucabs.driver.app/vasu-cabs-driver-partner-1.0.7-live-emulator.apk)
· [Login preview](docs/screenshots/live-04-ready-login.png)
· [Dashboard preview](docs/screenshots/live-02-dashboard.png)
· [Saved-login preview](docs/screenshots/live-03-saved-login.png)

## Build and run

Open this directory in Android Studio, or use Java 21 and the installed SDK:

```sh
# Direct connection from Android emulator to the Mac's updated backend:
JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home ./gradlew \
  -PdriverApiRoot=http://10.0.2.2:8090 :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Public HTTPS endpoint (after backend deployment):
./gradlew :app:assembleDebug
```

Requires Android 8.0 / API 26 or newer; targets API 36. The development-signed app
is separate from the customer app and is not a Play Store release. Configure the
HTTPS API origin in `app/build.gradle`. No Firebase project, OTP, password, or Maps
API key is needed. Normal app builds have no demo button and never restore an old
demo login. The prior 1.0.0 demo session is cleared during upgrade.

For isolated automated trip tests only, `:app:assembleDemo` creates a separate
`com.vasucabs.driver.app.demo` package with an Explore demo option. It never changes
live bookings. The smoke script installs this separate test package, so it does
not erase the live app's saved login.

## Features

- Server-validated mobile-number login against registered cars; no self-registration/password. Login is remembered on the phone.
- Profile: driver name/mobile, all linked car numbers/types, owner name, location.
  The existing API has no owner-phone field. An optional owner contact can be
  saved only on this phone; it does not modify the office database.
- Today's unfinished bookings first, then upcoming unfinished bookings, earlier
  open bookings when returned by the date search, and completed/cancelled history.
  Completed history defaults to today's pickup date. Date range changes affect
  history while today/upcoming trips stay visible. All driver-scoped result pages are loaded. Today appears at the top of the dashboard, upcoming trips follow with date headings; the history filter is below them.
- Booking details, customer dialer, Google Maps route, and office contact.
- Start trip records actual start GPS/time and changes status to `InProgress`, then starts the GPS
  meter. Only one trip can be active on this phone. Future-date live trips cannot
  be started early. A fresh assignment check precedes every update.
- Location foreground service with an ongoing notification; GPS progress survives
  Activity/process recreation. It continues automatically when reopening an active trip.
  Start appears only for New bookings; End trip appears only for InProgress.
  Both are immediately below Call customer / Open route, above booking details.
  Running bookings are light green and other booking cards are white.
  Latest location is reported every ten minutes while signed in, including between trips and while minimized, after the updated disclosure is accepted.
  No background-location permission or full route trail is used.
- End trip saves actual end GPS/time, stops the meter, and opens distance/fare/payment review.
  A failed upload retains the original captured endpoint for retry; stopped trips cannot resume.
  Driver can verify full distance using start/end odometer readings or enter a
  corrected driven distance, particularly after an interrupted GPS signal.
- GPS distance + 5% **once** gives billable kilometres. Fare calculation uses
  `/api/calculate-fare`, the booking's requested category, and actual local trip
  start/end times. Upgraded assigned cars do not silently change the fare category.
- For round trips, measured total billable distance is halved before sending
  `oneSideDistance`, because the existing API doubles that input. This prevents
  charging twice for an already measured return journey.
- Recommended amount is the higher of the booked amount and rounded server fare.
  Driver can explicitly adjust the final whole-rupee amount, including lowering it.
- Completing writes `Completed`, the final `bookingAmount`, and free-text payment
  notes to the existing booking record. Existing office notes, scheduled times,
  coordinates, email and customer details are preserved. Notes can describe cash,
  PhonePe to office, outstanding payment, etc.
- Appends a human-readable trip summary (actual local times, confirmed distance,
  5% uplift, server fare and final amount) to the existing `comment` field.
- Encrypted on-device session, cached owned bookings, owner contacts, active meter,
  draft settlement, and last 100 local trip receipts using Android Keystore/AES-GCM.
  Cloud backup and device transfer of this device-bound state are disabled.

## Access and storage boundaries

Login checks that the entered number is a registered driver number. It does not
prove possession of the phone (there is no password or OTP, as requested). The new
server routes filter data and validate ownership of the current assigned car;
they are not a replacement for phone-ownership verification if that is wanted
later. The old admin/customer API routes have not been converted to a new global
authentication scheme.

Driver updates are serialized using the booking/car locks and preserve the latest
server reservation/customer fields. A driver cannot assign a different car or
change the reservation through these routes. Ownership follows the car's current
`driverContactNo`; the existing schema has no historical driver-assignment snapshot.

Actual trip endpoints/times and the last reported GPS kilometres are saved in the
backend. Current driver location is reported every 10 minutes while signed in,
including between trips and while minimized, with an ongoing notification. Full GPS samples, payment splits and owner phone are not
separate backend records. The final confirmed distance/payment summary uses the
existing comment column. Do not clear device data during a trip; uploads can lag
behind the local meter, and tracking gaps require whole-trip odometer verification.

For assignment, a real report up to 15 minutes old gives drivers within 20 km of pickup priority
over farther compatible drivers. Cab type/upgrade/priority rules apply within each
group. Drivers with unended trips are excluded; Our cars and overlap checks remain. Emulator/mock locations are marked simulated and ignored for ranking.

GPS is an estimate, not a certified taximeter. Low-accuracy fixes, implausible
jumps, stationary jitter and long sampling gaps are rejected or flagged. The
odometer/confirmed-distance field provides a fallback. First-time GPS start needs
precise location and device GPS enabled; Android may interrupt a foreground
service after force-stop, permission changes, battery restrictions, or reboot.
The app keeps saved distance and flags interruption when it reconnects.

The fare endpoint supplies **current** active-category rules; it cannot reconstruct
historical tariff snapshots absent from the backend. Fare calculations include the
backend's base/time/night/discount rules, not only a local per-km multiplication.
If that endpoint is unavailable or the booked category is inactive, the app does
not invent a fare or silently mark the trip completed. Review with the office.

## Verification

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
python3 scripts/emulator_smoke.py
# Optional emulator-only GPS injection and foreground-service probe:
VERIFY_GPS=1 python3 scripts/emulator_smoke.py
```

The emulator smoke script clears **only this partner app's** local state and uses
its isolated demo. It verifies profile/history, trip start, process restart,
odometer distance, 5% once, server-fare mapping, editable settlement, completion,
and preserved payment notes. It never signs into the live API.

Screenshots: [docs/screenshots](docs/screenshots). API contract:
[docs/api-contract.md](docs/api-contract.md).

References for location-service behavior:
[Android location permissions](https://developer.android.com/develop/sensors-and-location/location/permissions)
and [foreground service launch restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start).

## Driver UI 1.0.4

The dashboard uses normal booking cards for running trips, with a green background;
there is no extra Open active trip banner. An earlier cached running booking stays
reachable through its regular booking card. In details, Call customer and Open route
appear first, with the permitted trip action directly below: Start trip for New,
End trip for InProgress. Completed, Payment-due, Cancelled and unknown statuses
do not show Start or End. Payment-due retains a separate Settle payment action.

Percentage/formula explanations are hidden from the app's meter, start dialog,
fare review and saved-summary display. Existing fare calculations are preserved;
older summaries are cleaned for display without changing stored payment notes.

## Actual-mode and Play release 1.0.5

The actual app is running in the emulator using the updated production-profile
local API and live database. Demo is stopped. Required start/end odometer popups
use car readings such as 10234 / 10520 (286 driven km). Start is at the top, End is
below the kilometre counter, and visible dates/times omit seconds and ISO suffixes.
Readings are persisted with trip events in the backend.

Signed APK/AAB and public upload certificate are under build/releases/1.0.5.
Release uses SDK 36, HTTPS, a dedicated upload key, shrinking, and no demo entry
point. The profile exposes the privacy policy and location disclosure.

The public backend is NOT ready: its old ngrok tunnel is still running on another
machine and blocks attaching this updated API. Public driver login/policy checks
fail. Stop/update that existing tunnel or configure a working production HTTPS
apiRoot in release.properties, then rebuild and rerun scripts/release-preflight.py.
See [Play submission guide](play-store/submission-guide.md). No Play upload has
been performed. Private signing material is excluded from release artifacts.

## Booking discounts and production endpoint · 1.0.6

Driver fare review now calls the owned booking recalculation API with booking ID,
starting/ending odometer and actual trip times. The backend retains the booked
gross fare, charges only excess distance/time at the booked category's configured
rates, and applies the saved amount/percentage discount once. The app shows the
returned reduction and net total. Completing sends the quote inputs again; a stale
quote is rejected if the office changed rates/discount. Approved final collection
can still be edited, without a second discount subtraction. Older bookings need
their real included kilometres set by the office first.

Production HTTPS is configured once in `release.properties` (`apiRoot`), currently
`https://api.vasucabs.com`. Override it with the environment
variable `VASU_DRIVER_API_ROOT` or Gradle `-PdriverReleaseApiRoot=https://your-api`.
Default builds use that URL; the current emulator uses the local actual backend
through its debug-only `-PdriverApiRoot=http://10.0.2.2:8090` override. Release
builds reject local/HTTP URLs and do not contain that emulator exception.

Deploy the updated backend before the admin UI/driver release. A deployable Java
21 JAR is built with `./mvnw -Pproduction -DskipTests clean package`, under
`cab-api/target/production/rr-0.0.1-SNAPSHOT.jar`. It excludes the computer's local
credentials and SSL key; configure deployment DB/SMTP secrets on the server. The
public URL currently serves the older backend, so the release preflight must pass
after deployment.

## Pickup reminders · 1.0.7 (version code 8)

The com.vasucabs.driver.app release schedules sound reminders one hour and 30
minutes before every saved New booking's pickup. Each has a Close button, a
private lock-screen view, and an alarm-volume sound/vibration. Sound repeats until
closed or for at most two minutes. Closing the first reminder leaves the second
scheduled. Tapping a reminder opens that booking. Profile → Trip reminder settings
lets drivers enable notifications/precise alarms and adjust notification sound.

Local alarms work without keeping the activity open or needing a network request
at pickup time. A short read-only status check suppresses known cancellations,
reassignments and already-started trips; offline delivery uses the cached schedule.
Alarms are restored on reboot after unlock/app update/time changes. A persisted
15-minute JobScheduler refresh discovers new/changed assignments when Android
allows background work; this is not instant server push. New trips must sync before
their local reminders can be scheduled. Users should reopen the app after force-stop.

Android 13+ needs notification permission. Android 12+ needs the user-granted
Alarms & reminders access for precise delivery; without it, Android may delay
fallback reminders. Alarm volume, notification channel sound and device Do Not
Disturb settings remain under the driver's control. No full-screen intent,
restricted USE_EXACT_ALARM permission or Do Not Disturb override is requested.
The two reminders are spaced 30 minutes apart and do not repeat across app restarts.

Verification: 42 native tests, release lint/build, and a real Android instrumentation
check of notification posting, alarm sound configuration, Close and exact-alarm
delivery. The device check uses only temporary test notifications and does not
create fake cached bookings or change the backend.

## Optional fare calculation · 1.0.8 (version code 9)

After ending a trip, drivers can complete it without calculating the fare.
Payment / collection notes are required; the existing net booked amount is
prefilled and remains editable. Calculate final fare is an optional action;
a quote is included only while its distance/time inputs still match.
The backend accepts completion without a quote even for discounted bookings,
preserves the discount, and does not subtract it again from the driver's amount.

Starting/ending still requires a GPS capture and successful server save. The
app now checks returned latitude and longitude as well as the timestamp before
advancing. Saved coordinates survive final amount/comment updates.

Signed APK/AAB: `build/releases/1.0.8/com.vasucabs.driver.app/`.
Validation: 45 Android unit tests, release lint/build, and 30 driver backend
tests using an isolated database. No live booking was changed by tests.

## Closing screen comments · 1.0.9 (version code 10)

The Calculate final fare button remains visible and updates the final amount with
the backend recommendation. It is optional. Both calculated and manual completion
require new payment / collection notes. Existing booking comments are displayed
separately above that input and preserved when the new notes are saved.

## Compact booking history · 1.0.10 (version code 11)

History opens with the first through last day of the current month in IST.
Completed/cancelled cards use smaller padding, type and spacing while retaining
the car, status, route, pickup time, fare and View trip action. The date filter
card is more compact. Today and Refresh trips retain their existing behavior.

## Between-trip location sharing · 1.0.11 (version code 12)

A dedicated location foreground service reports every ten minutes while signed in,
including when no trip is active, the activity is minimized or the screen is locked.
The driver must accept the updated disclosure; older trip-only consent does not
automatically enable between-trip sharing. Android precise location permission is
required. An ongoing notification explains sharing; sign-out stops the service.
The shared upload throttle prevents the trip meter and idle service sending twice.
Ending a trip stops its counter but leaves availability sharing running.

Start the app after reboot or force-stop to resume sharing. Android battery limits,
disabled GPS and loss of internet can delay uploads; no stale or invented fix is
sent. The location service is started from a visible activity, without requesting
ACCESS_BACKGROUND_LOCATION or adding an exact alarm for location.

Idle service device check (isolated package/mock server only):

    ./gradlew -PdriverDebugSuffix=.locationcheck -PdriverApiRoot=http://10.0.2.2:18090 :app:assembleDebug :app:assembleDebugAndroidTest
    python3 scripts/idle_location_device_check.py

The check uses its own app data and sends no production requests. Rebuild normal
debug artifacts without those properties afterwards.

## Profile, language and logout · 1.0.12 (version code 13)

The header settings button opens My profile with Hello, <driver name>. Owner
mobile fields and local owner-contact editing are removed. English is the initial
language; drivers can select Hindi or English in profile. The selection persists
independently of login and localizes screens, dialogs and notifications. Driver
names, routes and office/payment notes remain as entered.

Back from profile opens My trips; Back from My trips minimizes the app. Log out
clears the saved session and visible profile/booking caches, stops both location
services and reminders, and shows login. An unfinished trip is parked in encrypted
per-driver drafts and restored only when that same number logs in again; no
backend trip status or coordinates are changed by logout. The meter records a
tracking gap so the driver must verify the full distance against the odometer.

Validation: 49 unit tests, release lint/build, isolated Android profile/language/
Back/logout check and between-trip location regression check. The device tests
use a separate package and localhost mock API, without production booking edits.

## Compact header menu · 1.0.13 (version code 14)

The logged-in header uses the customer app's circular three-horizontal-line menu
style and existing brand logo. The large dashboard banner and My trips/My profile
button row are removed. The menu opens all profile, language, vehicle and account
actions; the driver greeting is in the profile account card. An arrow and Android
Back return to trips, and Back on trips minimizes. Opening settings from trip
closure saves the current payment draft. English remains the initial language.

Menu/device check: `python3 scripts/idle_location_device_check.py --profile` after
building the isolated .locationcheck APK/test APK with localhost mock API.

## Compact language row · 1.0.14 (version code 15)

The profile language card is a single row labelled Language (भाषा in Hindi),
with English/Hindi choices beside it. The Settings heading is removed. Padding
is reduced while both choices retain 48 dp touch height. Isolated Android profile
checks and release lint/build, bundle and signature verification passed.

## Play upload release · 1.0.15 (version code 16)

Signed AAB/APK, mapping, public certificate, checksums, manifest and validation
logs are under `build/releases/1.0.15/com.vasucabs.driver.app/`. This bumps the
version of the current behavior. All 49 tests, release lint, bundle/signing and
public-backend preflight checks passed. See RELEASE-NOTES.md for app content
declarations required before Play submission. No Play Console upload was made.

## Quiet location notification · 1.0.16 (version code 17)

Location still reports every ten minutes while signed in. The location channel
defaults to silent LOW importance and no badge; the notification is shorter, has
no time label and does not re-alert on updates. Existing user channel choices
remain under Android control. Profile → Location notification opens that channel's
visibility settings; pickup reminder settings/channel are separate and unchanged.
Android still requires the service notification to be provided. This is not an
invisible tracking service or a switch to less reliable periodic jobs.

## Backend booking changes · 1.0.17 (version code 18)

Refresh trips and Refresh booking now revalidate the saved active trip and open
booking directly using driver-scoped GET requests, independently of history dates.
Deleted/unassigned/reassigned bookings leave the list after server confirmation;
an old meter cannot add them back. Route, schedule, fare, notes, car and status
changes replace cached booking data. Completion, cancellation, a reset to New,
or a different car retires the old meter; a server-stopped trip stops tracking.
Retired trip readings and payment drafts stay encrypted under `retiredTrips`
(up to 100 records) and never restore as an active booking.

The app checks when opened or resumed and when the driver taps Refresh trips or
Refresh booking. There is no periodic foreground booking refresh. Unchanged payment inputs retain focus; backend changes return the
review to updated details while retaining its draft. Automatic network failures
keep cached trip data without repeated popup dialogs. Manual refresh still reports
errors. A missing booking in a filtered search alone never retires a trip, and a
connection/server failure is never treated as confirmed removal. Changes made
while the app is closed appear on the next successful resume/refresh.

## New booking voice alerts · 1.0.18 (version code 19)

The app now checks bookings every two minutes while visible, in addition to app
open/resume and manual refresh. The existing availability location foreground
service performs the same two-minute check while minimized; this needs the
existing location-sharing consent and precise-location permission. It skips its
check while the activity is visible. Location uploads remain every ten minutes.
Android sleep, battery restrictions, force-stop, no internet or a stopped service
can delay checks; reopening the app retries. The existing 15-minute Android
reminder job remains a fallback for pickup reminder scheduling.

A new `New` booking with today's pickup date in IST produces a normal notification
and a spoken announcement using the registered driver's name, for example
“Kanhaiya Ji, one new booking received.” Hindi uses Hindi speech. Multiple new
bookings in a check produce one announcement with the count. Future/past bookings,
booking edits and repeated refreshes do not announce. The first successful check
for each driver/day establishes the baseline without announcing existing bookings.
The encrypted receipt ledger survives app restarts and sign-out, so a deleted
booking reappearing during the same day is not announced twice.

The new-booking notification channel is separate from pickup alarms. Speech uses
the phone's text-to-speech engine, respects silent mode, Do Not Disturb, calls,
notification/channel settings and audio focus. A normal notification sound is the
fallback if speech is unavailable. No sound volume or DND settings are changed.
Signing out stops speech and the availability service. Backend booking changes
continue to reconcile as in 1.0.17.

Isolated device validation (requires the .locationcheck debug/test APKs and emulator):

    python3 scripts/booking_sync_device_check.py

## Compact trip closing · 1.0.19 (version code 20)

Trip details no longer show start/end GPS coordinates. The ending odometer is
entered only in the End trip dialog. Closing review displays the saved start
kilometre and total odometer kilometres as read-only values; it does not ask for
the odometer again. GPS coordinates/timestamps remain saved in the backend.

Discount applied is visible before calculating, and the editable final fare starts
at the existing net booked amount. Calculate final fare remains optional for all
discount types. Without calculation, completion sends the final amount and new
comment to the same booking; the distance already saved at trip stop, discount,
car, route, customer and scheduled times are preserved. Calculation uses the same
saved odometer readings; its quote is sent only if Calculate final fare was used.
The completion summary includes the applied discount even without calculation.
Null/blank booking comments have no notes section and no literal null text.

Validation: 67 Android unit tests, release lint/build/signature, 30 isolated H2
backend/controller checks, and actual Android trip-end/HTTP completion flows with
and without a discount. Both device flows enter the ending odometer once, show
start/total kilometres and discount, and complete with final fare/comment without
any recalculation request. No live booking was modified by validation.

    python3 scripts/trip_closure_device_check.py

## Fare breakdown and GPS endpoint counter · 1.0.20 (version code 21)

Booking cards, details and closing review show total fare, discount and the saved
net/final fare. Details show a separate adjustment when the driver-approved amount
differs from total less discount. Recalculated gross fare is used when present;
the discount is never subtracted from an already-net booking amount again.

The GPS counter now seeds from the captured start fix and includes the fresh end
fix before saving the stop. Start/end capture requests a new fix instead of reusing
up to 30 seconds of cached location. Local monotonic timing is stripped from API
requests. Rejected jitter no longer advances an accepted coordinate's timestamp;
continuous stationary samples do not falsely become a missing-data gap. A process
restart keeps a valid anchor, while a reboot or incompatible clock reanchors and
flags interruption without adding fabricated distance.

Running distance sums accepted movement segments. Long tracking gaps, poor fixes
and impossible jumps remain flagged; two endpoints cannot reconstruct the driven
road route or a round trip. The stopped meter now displays confirmed odometer
kilometres, matching review/backend trip distance, instead of a small partial GPS
sample total. Earlier missing samples cannot be recovered from the counter alone.
No GPS coordinates are reintroduced into the driver UI, and fare calculation stays
optional on trip completion.

Validation includes 79 unit tests, release lint/build/signature, isolated Android
GPS-provider movement (0.224 km plus end capture to 0.299 km, no double counting),
fare breakdown 4000/400/3600 and stopped odometer total 100 km, plus completion
regression checks with and without a discount. No production booking is modified.

    python3 scripts/gps_meter_device_check.py

## Automatic end-trip fare approval · 1.0.21 (version code 22)

The manual Calculate final fare button is removed. Ending odometer is mandatory.
After saving the actual stop time/location and odometer distance, End trip fetches
the latest driver-scoped booking and calls its recalculation endpoint automatically.
The captured end time is used, so reviewing payment does not extend the charged trip.

If the rounded calculated net fare exceeds the existing saved net fare, review
shows Existing fare, New fare and Extra payment with Accept and Reject buttons.
Accept selects the new fare. Reject retains the original fare and guarantees the
backend completion comment includes exactly `User has denied extra payment.`
This note cannot be removed by editing payment notes. Choice and quote are saved
in encrypted trip state and survive reopening review/restarting the app. Final
fare is read-only and saved with payment notes when Complete booking is confirmed.
Unchanged/lower calculations keep the existing fare without another approval.

Rejection does not submit the higher quote or change the saved discount. Accepted
quotes (and unchanged-fare checks) are verified by the backend at completion.
If calculation is unavailable, the stop remains saved and completion can keep the
existing amount, with a clear notice and an automatic explanation in the comment.
Reopening End trip retries an unavailable check. Driver notes remain required;
rejection starts them with the denial text. Booking price/input changes invalidate
old consent; stale-fare errors trigger a fresh check instead of exposing a Calculate
button. The backend optional expectedBookingAmount guard checks the original amount
under its booking lock; it requires deploying the updated backend for server-side
race protection. Older callers can continue omitting this field.

Validation: 90 Android unit tests, release lint/build/signature, 113 isolated backend
tests and seven Android HTTP/device flows: Accept/Reject with and without discount,
no increase and calculation unavailable (HTTP 503 and a missing 404 endpoint). All keep the same booking and confirmed
100 km, and verify automatic calculation, durable choices, correct saved fare and
the rejection comment. The test pauses the regular emulator app before injecting
mock GPS and uses only the separate .locationcheck package/localhost backend.

    python3 scripts/trip_closure_device_check.py

### Version 1.0.22: road estimate and spoken comments

The end-trip dialog now requests an actual-start-to-current-GPS Google driving distance, prefills starting odometer plus raw estimated kilometres, and lets the driver edit it. It retains tracked distance as a lower bound; endpoint routing cannot reconstruct untracked detours. Route or start-location failures leave the required ending reading for manual entry. The microphone button appends Hindi/English speech-recognition results to the saved payment/comment draft for the same booking.

Optional compatibility configuration: add `googleMapsApiKey` to private `release.properties`, or set `VASU_DRIVER_GOOGLE_MAPS_API_KEY`, to support direct Google Directions estimates while the backend road endpoint is being deployed. The key is not required when the backend provides estimates. The isolated `.locationcheck` test build always disables direct Google calls. See `build/releases/1.0.22/com.vasucabs.driver.app/RELEASE-NOTES.md` for validation.

### Version 1.0.23: comments limited to 512 characters

Dictation replaces the current comment. The app truncates excess Unicode text to 512 characters before saving or sending it; typed/pasted text is capped too. Completion sends the driver comment alone, with the required refusal sentence inside the same limit when extra payment is rejected. Odometers, kilometres, GPS and fare stay in structured booking fields. Deploy the matching backend update to replace stored comments instead of appending office notes.

### Version 1.0.24: only another InProgress trip blocks ending

End Trip is available for the current started booking when other bookings have any status except InProgress. Payment Due drafts no longer occupy the running trip slot: their notes and odometer readings are retained separately and restored when revisiting settlement. Checks use both the booking list and the local trip and run again before the ending odometer is submitted. Signed APK and validation are in `build/releases/1.0.24/com.vasucabs.driver.app/`.

### Version 1.0.25: office reset and total kilometres

View Trip shows the booked total kilometres and recorded driven kilometres separately. An office reset to New retires old meter readings, payment/fare-review drafts and pending stop events. Parked drafts from the old attempt cannot be reused. New start GPS and odometer are recorded with the matching backend release, which clears stale trip details on office reset and supports already-New legacy rows with an old stopped record. Driver APK, mapping and validation are in `build/releases/1.0.25/com.vasucabs.driver.app/`.

### Version 1.0.26: detailed booking announcements for any pickup date

Newly received New-status bookings assigned to the signed-in driver are announced for any pickup date. The voice and notification include a greeting, driver name, booking number, pickup date and From–To route. Hindi text/speech is used when the app language is Hindi; English is available with English selected. Multiple new bookings are spoken one after another rather than replacing an earlier message.

Discovery uses the existing paginated driver API across all pickup dates, independent of the chosen history window. Checks remain on app open, manual refresh and every two minutes while the availability service runs. Per-driver receipts survive midnight, edits, app restarts and list filtering. The first sync after install or migration loads existing bookings silently; later unseen bookings announce once.

The implementation changes only the driver project. No backend or user/website app changes are required. Signed APK, mappings and checks are under `build/releases/1.0.26/com.vasucabs.driver.app/`.

## Driver upload bundle 1.0.27 (code 28)

[Signed Play AAB](build/releases/1.0.27/com.vasucabs.driver.app/vasu-cabs-driver-partner-1.0.27-release.aab)
· [Test APK](build/releases/1.0.27/com.vasucabs.driver.app/vasu-cabs-driver-partner-1.0.27-release.apk)
· [Release notes](build/releases/1.0.27/com.vasucabs.driver.app/RELEASE-NOTES.md).

111 tests passed; release lint has no errors; bundle, signatures, and APK alignment
validated. No Play upload was made. The public backend privacy/login checks pass,
but the global fare-recalculation preflight returns 404. Verify deployed fare
recalculation before driver rollout; details are in the release notes.

## Driver upload bundle 1.0.28 (code 29)

[Signed Play AAB](build/releases/1.0.28/com.vasucabs.driver.app/vasu-cabs-driver-partner-1.0.28-release.aab)
· [Test APK](build/releases/1.0.28/com.vasucabs.driver.app/vasu-cabs-driver-partner-1.0.28-release.apk).

Version-only rebuild of 1.0.27, targeting SDK 36 with the existing upload key.
111 tests and release lint (no errors) passed; bundle/signature and APK alignment
validated. No Play upload was made. Backend readiness was not rechecked; see
release notes for the prior fare-recalculation preflight limitation.

## Production API release 1.0.29 (code 30)

Uses `https://api.vasucabs.com/`. Signed Play AAB, test APK, validation and release notes: `build/releases/1.0.29/com.vasucabs.driver.app`. Tests, release lint, bundle validation, existing upload certificate and alignment checks passed. No Play upload or device smoke test was performed.
