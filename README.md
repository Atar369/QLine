# QLine

QLine is a restaurant queue app built with Kotlin, Jetpack Compose, Firebase, Google Maps, and Places. Customers can browse nearby restaurants, view official partner queues, and share timestamped estimates of physical lines at any restaurant. Only QLine-approved staff accounts can operate official queues.

## Run the app

1. Open this project in Android Studio and sync Gradle (Android SDK 37 is required).
2. Keep `app/google-services.json` configured for your Firebase project.
3. In Firebase Console, enable **Email/Password** and **Anonymous** sign-in, and create Firestore.
4. In Google Cloud Console, enable **Maps SDK for Android** and **Places API (New)**. Create an Android-restricted API key for this app's application ID and signing certificate.
5. Add `MAPS_API_KEY=your-key` to the root `local.properties` file. Do not commit the key; `local.properties` is ignored by Git.
   Optionally add `GEMINI_API_KEY=your-key` (from Google AI Studio) to enable AI restaurant recommendations; without it the app falls back to a local ranking. The key is compiled into the APK, so use a restricted key for demos only.
6. After selecting the correct Firebase project in the CLI, deploy Firestore rules and the report index with `firebase deploy --only firestore:rules,firestore:indexes` (new rules and the `serviceLogs` index are required for the features below).
7. Add partner restaurant documents and staff memberships as described below, then run the `app` configuration.

The map uses the device's location only after the customer taps **Use my location** and grants permission. Without permission, customers can move the map manually; the initial search area is Hong Kong.

## Restaurant demo account

The login screen includes a restaurant-console sign-in and a demo shortcut:

- Email: `demo-restaurant@qline.app`
- Password: `qline-demo-2026`

These are public demo credentials, not a production account. To enable them in a demo Firebase project:

1. Enable Email/Password sign-in in Firebase Authentication and create the demo user above.
2. In Firestore, create `partnerRestaurants/demo-harbour-noodle` with `name: "Harbour Noodle Demo"`, `cuisine: "Noodles"`, `address: "Demo restaurant · Central, Hong Kong"`, `latitude: 22.2975`, `longitude: 114.1725`, `active: true`, and `queueLines: ["A", "B", "C"]`.
3. Create `staffMemberships/{demo-user-uid}` with `restaurantIds: ["demo-harbour-noodle"]`, using the new Authentication user's UID.
4. Deploy the Firestore rules. The demo restaurant then appears to customers as an official partner; customers choose an independent A, B, or C queue line when taking a ticket. Staff can switch between those lines to call the next ticket, pause or open the queue, and reset it. The minutes-per-guest estimate is tuned automatically from how quickly staff call tickets. Queue and ticket changes are shared live with customer sessions.

For an always-open demo, also create `partnerRestaurants/demo-always-open` (`name: "QLine Live Demo (Always Open)"`, `cuisine: "Queue demo"`, `address: "Demo restaurant · no opening-hour limits"`, `latitude: 22.3100`, `longitude: 114.1750`, `active: true`, no `closingTime`) and add `"demo-always-open"` to the demo user's `restaurantIds`. It has no opening-hour limits, so tickets can be taken and called at any time.

Use a separate Firebase project for public demonstrations. Anyone with these credentials can operate the demo queue. Restaurant accounts cannot be registered in the app; QLine staff must create the Authentication account and grant its restaurant membership.

## Partner and staff provisioning

Only active restaurants in `partnerRestaurants` can use the official queue. Create a document whose ID is the restaurant's Google Place ID (the built-in demo uses `demo-harbour-noodle`) and whose fields include `name`, `cuisine`, `address`, `latitude`, `longitude`, and `active: true`. Optionally set `queueLines` to any supported subset of `["A", "B", "C"]`; it defaults to `["A"]` for regular partners, while the built-in demo partner defaults to all three lines. Staff accounts must first be created in Firebase Authentication. Then create `staffMemberships/{uid}` with a `restaurantIds` string array containing only approved partner document IDs. These documents can only be provisioned by trusted Firebase Console/Admin SDK access; the app cannot grant staff access. A staff account sees only its assigned partner restaurants and queue controls.

## Queue reports

Signed-in customers can submit queue-line ticket updates for any restaurant while within 250 meters: the queue-line label (for example, A or B), the number currently being served, and their own ticket number. The serving number cannot be higher than the reporter's ticket. If either the serving number for a line or the same user's ticket number goes backwards, the reporter must confirm that the queue restarted; that report starts a fresh wait-time estimate baseline. A user can submit one report per restaurant every 15 minutes. Reports are stored in `queueReports`, labeled as customer-submitted, and include a relative timestamp. For restaurants with Google Places opening hours, reports and estimates clear when the restaurant closes and start fresh at the next opening; prior-day queue estimates are not carried forward. Stored Firestore reports are retained as history. Restaurants without opening-hours data keep the existing behavior. The app estimates tickets ahead from the latest report and estimates waiting time only when two recent reports for the same line show ticket progress. Location is checked on-device and is not stored with the report.

Official queue state is stored in `queues`, and tickets in `tickets`. The queue's `waitingNumbers` field lets customers see their position without reading other customers' ticket documents. A retains the existing queue document ID; B and C use separate queue documents, and tickets record their selected line. Existing single-line queues and tickets remain readable without migration.

When a Google Places result includes a photo, QLine loads it in the restaurant list and detail screen and displays the returned photo attribution. If Google provides no photo, QLine shows a bundled representative food photo selected by cuisine; it is not specific to the restaurant. Place Details requests can add billable Places usage. The bundled fallback images are from Unsplash under the [Unsplash License](https://unsplash.com/license). Configure the Maps/Places API key and enable Places API (New) to use Google photos.

## Demo content

When Maps configuration or live restaurant data is unavailable, the app displays built-in demo restaurants for demonstrations. Opening a demo restaurant shows timestamped sample community reports (and no official queue controls). Real Firestore reports replace the sample reports whenever they are available.

## Queue features

- **AI recommendations:** the "Picked for you" card takes cuisine, distance, budget, a short-wait toggle and free text, then asks Gemini to rank nearby restaurants using distance, rating, price and live queue length (official partners). Falls back to a local ranking when no `GEMINI_API_KEY` is set or the request fails.
- **AI abnormal-report screening:** before a queue report is saved, rules block impossible jumps in the serving number or implausibly long queues, and Gemini (when a key is set) cross-checks it against recent reports. It fails open if the AI is unavailable.
- **Settings & rules page:** a Settings button in the top bar (customers and staff) opens a menu of sections: account details (with reset password), my coupons (partner restaurants only), report rules and marks (reporting limits, reward tiers, flag/suspension rules), queue rules (staff) and partnership. Values come from the same constants the app enforces.
- **Google rating:** the restaurant detail page shows the Google Places star rating and review count (QLine has no in-app rating).
- **Sound, haptics and animation:** the "near" and "called" alerts play a chime and vibration; the ticket card shows an animated progress ring and confetti when called.
- **Party size and grace period:** customers choose a party size (1-10) when joining; staff see it for the next ticket. A called customer can still take their seat within 30 minutes of the call; after that the ticket expires and they must rejoin. Tickets reset when the restaurant closes and numbers go up to 999. Staff simply call the next ticket; there is no no-show button.
- **Notifications:** while a customer holds an active ticket a foreground service (`QueueWatchService`) keeps an ongoing "Your place in line" notification, reminds them when 10 places away, and alerts them when called. Android 13+ asks for notification permission. This works while the app process is alive; delivery after the system kills the app would need FCM and Cloud Functions.
- **Walk-in cutoff:** the app reads the current time (Hong Kong) and stops new tickets 60 minutes before closing. Set `closingTime` ("HH:mm") and optionally `queueStopMinutesBeforeClose` on a `partnerRestaurants` document; otherwise Google Places opening hours are used, and with neither the queue is unrestricted. The demo partner closes at 23:00, so walk-ins stop at 10:00 pm. This is enforced in the client only.
- **Staff dashboard:** the staff screen has a Dashboard tab (served today/7 days, average wait, party size, arrivals by hour, per-day totals) built from `serviceLogs`, which staff write when calling a ticket.
- **Food types and saved places:** restaurants are grouped into categories (sushi, hot pot, dim sum and more) shown in a wrapping filter. Customers can save favourites (`users/{uid}/favorites`) and see their ten most recent queued restaurants (`users/{uid}/history`).
- **Report trust:** a later report from another customer within two hours that shows the same or a later number marks an earlier report accurate (`reportVerdicts`). Reporter accuracy is shown beside reports. Customers can flag fake reports (`reportFlags`); three distinct flags suspend that account from reporting for 30 days (`userModeration`). Reporters with at least 70% accuracy unlock coupon codes at 10, 30 and 60 confirmed reports (HK$5, HK$10, HK$20); new reporters need 3 checked reports before an accuracy score applies. Coupon codes are display-only; redeeming them and stopping multi-account abuse needs a trusted backend.
