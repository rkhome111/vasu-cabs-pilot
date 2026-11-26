# Driver API integration · 1.0.3

The updated `cab-api` adds driver-specific routes with additive nullable trip/location columns.
Existing customer and admin routes continue to work.

| Action | Endpoint | Behavior |
|---|---|---|
| Login / refresh profile | POST `/api/driver/login` with `{ "mobileNo": "..." }` | Normalize Indian mobile; validate against registered cars; return canonical number, driver name and only their vehicles. |
| Bookings | POST `/api/driver/{mobileNo}/bookings/search?page=N&size=100` | Filter by driver vehicle IDs on the server before pagination. Supports existing From/To dates, overnight overlap and ascending pickup order. |
| Single booking | GET `/api/driver/{mobileNo}/bookings/{id}` | Validate current assigned driver, independent of booking reschedules. |
| Complete / legacy status update | PUT `/api/driver/{mobileNo}/bookings/{id}` | Lock booking/car, verify current driver; allow New → InProgress, InProgress/Payment-due → Completed, and safe retries. Preserve server reservation/customer fields. |
| Fare | POST `/api/calculate-fare` | Existing fare endpoint and its current active-category pricing rules. |

An unknown driver returns HTTP 404 with `code=DRIVER_NOT_REGISTERED`; the app clears
an obsolete saved login only for that explicit result. A temporary connection or
server failure keeps the saved session available for retry. Invalid phone input is
HTTP 400. An unassigned/other-driver booking is HTTP 404 and cannot be updated.

Login has no password/OTP, per the requested pilot policy. The encrypted phone
session survives restarts; each profile refresh is checked again by the backend.
A new login is saved only after the canonical server number and matching vehicles
are confirmed. There is no silent fallback to fetching the full fleet.

Dates are formatted `yyyy-MM-dd'T'HH:mm:ss` in Asia/Kolkata. Today and upcoming trips
are always loaded; the selected date range controls completed/cancelled history by
pickup date. The app sorts today's active trips first, upcoming trips by pickup
then date, followed by earlier open trips and completed history. Today and upcoming
sections are above the history filter.

Driver update payloads use the existing booking DTO. The backend preserves its
locked current From/To, trip type, scheduled start/end, customer phone/email, and
route coordinates. Drivers cannot change the vehicle. Starting keeps the current
amount and office notes. Completing accepts a non-negative integer amount and
preserves existing comments when adding driver notes. Car overlap checks still run
through VehicleBookingService; existing source/app attribution remains intact.

## Runtime / deployment

- Local API `http://127.0.0.1:8090` has the new routes and live fleet data.
- The emulator uses `http://10.0.2.2:8090` through a debug-only network exception.
- The public HTTPS API still requires deployment of the updated backend.
- No live booking mutations are part of login/dashboard verification.

## Trip events and location

- POST `/api/driver/{mobileNo}/bookings/{id}/start`: recent actual GPS fix, vehicleId; records first start and InProgress.
- POST `/api/driver/{mobileNo}/bookings/{id}/stop`: captured end fix, vehicleId, raw gpsKilometers; records first end, retains InProgress for fare review.
- PUT `/api/driver/{mobileNo}/location`: latitude, longitude, accuracyMeters, observedAt (UTC ISO instant), simulated; optional active bookingId, vehicleId and gpsKilometers.
- GET `/api/driver/{mobileNo}/location`: last reported position with availability, age and assignment eligibility.

Responses include booking.tripDetails for actual endpoints/times and car.driverPosition
for its current driver's latest report. Planned route/schedule fields stay separate.
Stop retries preserve the first endpoint. Precise GPS is required for trip events;
permission-denied/no-fix errors keep the trip for retry. Real locations up to 15 minutes old prioritize drivers within 20 km of pickup.
Unended driver trips are excluded before assignment; cab category/upgrade/priority
rules order nearby and farther groups separately. Periodic reports are every 10
minutes and the last successful report time survives app restarts.
See backend `docs/driver-trip-tracking.md` for fields and full validation rules.
