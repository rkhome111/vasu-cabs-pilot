# Pilot road test

Before relying on distance for a real trip, verify on the driver's device:

1. Login with the registered driver mobile; verify car/profile and office assignment.
2. Allow precise location and notifications when starting. Verify backend InProgress.
3. Drive a short known route; compare GPS and odometer distance. Confirm raw × 1.05.
4. Lock the screen/background the app while driving; check the ongoing notification.
5. Reopen it; confirm the saved meter continues automatically; Start is hidden and End trip is visible directly below Call customer / Open route and any gaps are shown.
6. Turn GPS off/on; ensure no invented straight-line distance is charged for a gap.
7. End the counter. Use end odometer or verified whole-trip distance.
8. Calculate fare. Compare with the office API for the requested cab category.
9. Enter final whole-rupee amount and cash/PhonePe-to-office notes; complete.
10. Confirm Completed, amount and appended notes in the admin website.
11. Verify a reassigned/cancelled booking cannot be changed from its stale screen.
12. Try with network unavailable: existing meter keeps running; start/finish must
    receive a server confirmation and must not silently discard local trip data.

The automated emulator demo avoids live customer/booking changes; it cannot
replace a GPS/odometer check on the actual car/phone.

Verify actual start/end coordinates appear on the saved booking. Retry End trip after a network failure: the original endpoint should be retained, with no Resume action. While visible, confirm GET driver location reports its age; emulator positions must be simulated and ineligible for assignment.

For 1.0.4, verify the active booking card is green and New/completed/cancelled cards
are white. No Open active trip banner should appear. Check Start is shown only for
New, End trip only for InProgress, and neither for Payment-due/Completed/Cancelled.
No percentage or uplift formula should appear in the trip/start/fare/receipt UI.
