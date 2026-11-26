# Release 1.0.30 / version code 31

Upload `build/releases/1.0.30/com.vasucabs.driver.app/vasu-cabs-driver-partner-1.0.30-release.aab` to the existing `com.vasucabs.driver.app` Play Console app.
The same folder contains the signed device-test APK, Play release text, R8 mapping, and validation results. This release uses the existing upload key and the public HTTPS API.

The bundle passed bundletool validation and targets API 36. It includes English and Hindi resources for the in-app language picker. All 112 unit tests passed and release lint reported zero errors. The signed APK upgraded from 1.0.29 and opened the driver login screen on the emulator.

The public preflight passed and the deployed driver booking schema includes optional trip expenses. A live booking closure and Play Console upload remain unverified. Confirm version code availability and upload key registration in Play Console before rollout.

## Previous submission guidance (1.0.16)

# Release 1.0.16 / version code 17

Package: com.vasucabs.driver.app

Signed upload bundle: ../build/releases/1.0.16/com.vasucabs.driver.app/vasu-cabs-driver-partner-1.0.16-release.aab

Release APK for direct device testing: ../build/releases/1.0.16/com.vasucabs.driver.app/vasu-cabs-driver-partner-1.0.16-release.apk

The actual app is running in the existing emulator using the local backend and
live database. Its debug signature is retained to preserve saved login/trip data;
the release APK/AAB use a separate upload key. Do not uninstall the actual app
mid-trip just to replace its debug signature with the release signature.

## Public backend verification

The configured HTTPS URL in release.properties currently passes the driver login,
fare and updated privacy-page preflight checks. Results are saved beside the signed
1.0.16 artifacts in backend-preflight.json. This release was checked against the
backend running on this computer through the existing tunnel; sustained production
availability requires keeping the deployed API and public HTTPS endpoint running.
Re-run before uploading:

    python3 scripts/release-preflight.py --output build/releases/1.0.16/com.vasucabs.driver.app/backend-preflight.json

No booking is created or changed by this check. Do not rely on a temporary
emulator endpoint for the release; release builds use the configured public HTTPS URL.

## Signing

A dedicated upload key was created for this new driver package. The private
keystore is outside the project in Documents/.vasu-cabs-signing. Its local
signing.properties file is excluded from version control. Keep an encrypted backup
of both; do not send the private key/passwords with the AAB or put them in a ZIP.
The public driver-partner-upload-certificate.pem can be supplied to Play Console.
Enable Play App Signing for this new application. Future uploads should use the
same upload key and a higher version code. Do not reuse a different application's
key just because it is available on the computer.

## Play Console entries that still need the account owner

- Create/select this package's app entry, choose countries/pricing, and accept
  the applicable account agreements. No Play Console submission has been made.
- Complete App access with an office-approved registered review driver number
  and instructions. There is no password/OTP per the requested policy. Do not
  invent a reviewer number: it must be registered in the deployed backend.
- Publish the policy at the final API URL + /driver-privacy.html and supply its URL.
- Complete Data safety based on actual operations: registered mobile number,
  precise location, booking/driver information, and driver-entered payment notes.
  Declare app-functionality collection, HTTPS transport, office access and data
  deletion request handling. No advertising or analytics SDK is present.
- Declare location foreground-service use for nearby-driver availability sharing
  while signed in, including between trips and while minimized, plus trip GPS.
  Review video: updated disclosure → Android location permission → location-sharing
  notification → minimize with no active trip → start/end trip. There is no
  ACCESS_BACKGROUND_LOCATION permission; the visible activity starts the ongoing
  location foreground service. Update location/Data safety answers accordingly.
- Complete content rating, target audience, ads declaration (no ads) and any
  account-specific testing requirements. Use genuine, privacy-safe screenshots.
- Start with internal testing. Confirm a physical phone can log in, fetch its
  assigned trips, start/end a designated test booking, preserve GPS/odometer
  events, calculate fare and save office notes against the deployed backend.

## Technical validation completed

- Target/compile SDK 36, min SDK 26; release is non-debuggable and HTTPS-only.
- Release BuildConfig disables the demo entry point.
- AAB validated using bundletool; AAB and APK signatures verified.
- APK ZIP alignment verified with -P 16. No native .so files are shipped.
- Release shrinking/obfuscation enabled; mapping.txt included for crash analysis.
- Debug/release lint and native tests passed; backend tests cover event persistence.
- Public endpoint preflight passed; Play Console submission and account-specific
  declarations/testing remain the account owner’s steps.

Official references:
- https://developer.android.com/studio/publish/app-signing
- https://developer.android.com/google/play/requirements/target-sdk
- https://support.google.com/googleplay/android-developer/answer/9799150

## Backend deployment for discount recalculation

Use the executable JAR from `cab-api/target/production/rr-0.0.1-SNAPSHOT.jar`.
See `cab-api/docs/production.env.example` and `docs/booking-discounts-recalculation.md`.
Deploy on the host already serving the configured HTTPS URL; then the existing
tunnel/reverse proxy can keep its URL. New routes include POST /api/recalculate-fare
and the driver-owned booking recalculation route. Legacy bookings need their
bookedKilometers allowance filled before charging extra distance.

The signed driver build reads release.properties apiRoot (or VASU_DRIVER_API_ROOT /
-PdriverReleaseApiRoot). Rebuild if that HTTPS address changes. Release 1.0.7 includes
server-checked discount-aware final fare calculation.

## Reminder permissions in 1.0.7

This release adds SCHEDULE_EXACT_ALARM (user-granted special access),
RECEIVE_BOOT_COMPLETED (restore saved reminders) and VIBRATE. It does not use
restricted USE_EXACT_ALARM or full-screen intents. Explain that precise alarms
provide user-facing pickup reminders 60/30 minutes before assigned trips.
Include reminder setup and the Close action in review screenshots/video.
Background booking refresh is read-only and does not collect background GPS.
Notification sound/volume and special alarm access require the driver's settings.

## Location-policy scope for this release

Sharing continues between trips while signed in, including when minimized.
Declare that actual use and provide the consent/notification demonstration.
Google Play may apply background-location requirements to equivalent foreground
service collection even without ACCESS_BACKGROUND_LOCATION in the manifest:
https://support.google.com/googleplay/android-developer/answer/9799150
This folder contains signed upload artifacts; publishing still requires the
account owner's Play Console declarations, testing and review submission.
