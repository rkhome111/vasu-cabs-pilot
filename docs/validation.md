# Driver Partner 1.0.16 (version code 17)

Ten-minute location sharing remains enabled between trips and while minimized,
subject to consent, GPS/network availability and Android restrictions.

The location notification is shorter and marked only-alert-once, without a time
label. Its channel defaults to LOW importance, no sound/vibration/lights/badge.
Existing user channel choices remain controlled by Android and are not overridden.
Profile > Location notification opens only the location-sharing channel's settings.
Drivers can control visibility/minimization there where supported by their phone.
Upcoming-trip reminders use a different channel and are unchanged.

The app still provides the foreground-service notification required by Android;
it does not implement invisible tracking or replace the ten-minute service with
less frequent background jobs. Android's Task Manager/location indicators remain
under system control, even when notifications are hidden by the driver.

Validation: all 49 unit tests and release lint/build passed. Android device checks
verified quiet notification flags, ongoing idle background uploads, the ten-minute
throttle, the channel settings shortcut, language/navigation and logout. Tests
used an isolated app/mock backend, without production booking/location writes.
AAB bundle validation and APK/AAB signature checks passed.

Official Android guidance:
https://developer.android.com/develop/ui/compose/notifications/notification-permission
https://developer.android.com/develop/ui/compose/notifications/channels
