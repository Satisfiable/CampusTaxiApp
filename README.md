# Campus Taxi capstone

This project follows the file listings in the course PDF. The Android package is `edu.kmu.campustaxi`. The required route is a 1,250 metre, four minute **demo** between two approximate Keimyung University markers. The line is schematic, dispatch is entered manually in Firebase Console, and payment is simulated. The app does not request device location.

## Project structure

- `Models.kt`: places, rides, request/trip data, fare calculation, and status rules.
- `Routes.kt`: fixed demo preview plus the optional OSRM adapter.
- `LocalData.kt`: Room active bookings/history and the DataStore larger-text preference.
- `Cloud.kt`: owner-scoped Firebase request writes, trip observation, and cancellation requests.
- `BookingModel.kt`: route, booking, retry, trip, cancellation, history, and payment state.
- `AuthActivity.kt` and `MainActivity.kt`: authentication, navigation, and the PDF's Book, Activity, and Account fragments.
- `DomainTest.kt`: the six supplied JVM tests.

## Screen layouts

The booking flow now uses separate layouts for the Figma home (`fragment_home.xml`, 03), destination (`fragment_destination.xml`, 04), ride selection (`fragment_ride_selection.xml`, 05), booking details (`fragment_book.xml`, 21), and review (`fragment_review_booking.xml`, 06) screens. **Find a ride** on Home and **Plan a ride** on the open map both open destination selection. Continue leads through ride selection, booking details, and review before the request is sent. The existing map rendering and gestures remain intact.

Welcome, sign in, registration, and recovery each have their own activity layout. Activity, Account, Settings, Payment preference, Saved places, and Help and support have their own fragment layouts. The drawer routes Book a ride, Saved places, Payment methods, Help and support, and Settings to those screens; Sign out ends the Firebase session. Saved places opens destination selection with one of the two supported demo stops. The ride change bottom sheet, cancellation, receipt page and Activity receipt dialog, drawer header, and route preview have separate layouts too. The PDF's required demo backend supports two fixed places and two ride types, so the extra nearby places in Figma show an explanatory message rather than creating an invalid request. Pickup date/time, preference chips, and driver note are Learning Lab UI controls; the PDF request schema sends a demo ride immediately and does not contain scheduling or preference fields. Review states this when a date or time is chosen.

The Figma connector cannot access the linked file with the connected account, so exact layer measurements and Figma exports could not be retrieved. The included `taxi_mascot.png` from the course asset pack is used on welcome and booking home. The drawer follows the screenshot in the course PDF; Saved places and Help and support use basic screens because no corresponding design was available. The Android map remains interactive MapLibre/OpenStreetMap.

The map layouts use plain `FrameLayout` containers for Android Studio's XML Design preview. The fragments create MapLibre views at runtime, so the preview shows a mint map area while the emulator/device shows the live map. This avoids the layout renderer trying to instantiate a map view. The theme also leaves font selection to Android, avoiding the layout renderer's `assetStream is null` font exception.

Home's destination field and **Find a ride** button open destination selection. Confirming a new destination while a prior ride is active submits a cancellation request, saves the prior ride as cancelled in local Activity history, then continues to ride selection. A trip already in progress cannot be replaced. The dispatcher must still mark the previous trip cancelled in Firebase; the local history record reflects the passenger's choice. Review opens a separate **Requesting your ride** page while submission runs. A connection failure leaves the booking details on that page and offers a Retry snackbar, reusing the same request ID. Success stays on the requesting page for at least four seconds before opening the active ride screen. A saved active ride reopens after restart. The Room migration preserves existing active records while renaming the old Pending table. Activity lists completed and cancelled trip records without a Current ride control.

The active ride screen shows the finding state for two seconds, then the Figma preview's demo arrival details: Jin Kim, a white sedan, CT 2048, and a three-minute demo ETA. After two more seconds, **Enjoy the journey** opens automatically with the route map, trip estimate, driver card, trip help, and **Complete ride · demo** action. Driver message and call buttons explain that they are simulated. When Firebase reports an assigned or arriving driver, its name takes precedence and the journey opens two seconds after that state; an `IN_PROGRESS` trip also opens the journey screen. The demo controls do not write a driver or status to Firebase.

Completing the demo journey saves a locally completed trip and opens a full receipt page with the route and fare. View trip history and Plan another ride continue from that page. Local completion does not change the Firebase dispatcher record or charge a payment. Confirming **Cancel ride** records the cancellation request in Firebase, stops local ride updates and demo timers, archives the ride as cancelled in Activity, and clears the active booking. If the Firebase write fails, the ride remains active and an error is shown. The dispatcher still has to update its Firebase trip record; passenger clients cannot write trip status under this project's database rules. A dispatcher-reported cancellation or no-drivers outcome stops the receipt transition.

The receipt also opens a Figma-style rating page with the driver card, five stars, an optional comment, Submit rating, and Skip. Submitting saves the rating and comment locally under the trip reference; Activity's receipt displays them. Submit and Skip both return to Activity.

## Firebase setup

Register an Android app with package `edu.kmu.campustaxi`. Enable Authentication → Email/Password. Create Realtime Database in locked mode. Copy `firebase.properties.example` to `firebase.properties` at the project root and set `API_KEY`, `APP_ID`, `PROJECT_ID`, and the exact HTTPS `DATABASE_URL` from the Realtime Database **Data** tab. The Storage bucket URL is not the database URL. The downloaded `google-services.json` supplies the first three values; this PDF project does not use the Google Services Gradle plugin or require that JSON under `app/`.

Publish the contents of `database.rules.json` in Realtime Database → Rules. Git ignores `firebase.properties`. Keep passwords and service account keys out of the repository. After changing the four values, sync, rebuild, and reinstall the app to pick up the new configuration.

## Build and run

Open this project root in Android Studio. Select JDK 17 as the Gradle JDK and install Android SDK Platform 35. Use an API 35 emulator or device. The pinned versions are Gradle 8.9, Android Gradle Plugin 8.7.2, and Kotlin 1.9.24. For command-line builds, set `JAVA_HOME` to your JDK 17 installation.

From PowerShell in the project root:

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest
```

Run the `app` configuration or install `app/build/outputs/apk/debug/app-debug.apk`. Test results are in `app/build/reports/tests/testDebugUnitTest/index.html`.

## Classroom dispatcher

After signing in and submitting a booking, tap the Account ID in Account and the trip reference in the active ride to copy their full values. In Realtime Database, create `trips/<UID>/<request ID>` with the five fields shown on PDF page 45. Start with `SEARCHING`, `fareWon: 5400` for Standard (or `7400` for Large), `driver: "Demo Driver"`, `updatedAt: 1`, and `note: "Waiting for dispatch"`. The arrival screen appears after two seconds, the journey screen opens two seconds later, and **Complete ride · demo** saves the local receipt. Firebase `ASSIGNED`, `ARRIVING`, `IN_PROGRESS`, and `COMPLETED` updates can be viewed before local completion. The Firebase trip is not changed by the local completion. Activity shows the local receipt and simulated payment actions. Cancellation requests are written under `cancellationRequests/<UID>/<request ID>`; the console dispatcher changes the trip to `CANCELLED` or rejects it by advancing to `IN_PROGRESS` with a note. `NO_DRIVERS` is another console-entered terminal result.

## Verification

The current drawer and page changes pass `assembleDebug testDebugUnitTest` on this machine with Gradle 8.9 and JDK 17. All six supplied JVM tests and one booking API regression test passed. On a Medium Phone API 37 emulator, a disposable account previously navigated through Home → destination → ride selection → booking details → review. The passenger stepper and date picker responded, and the open map's Plan a ride button opened destination selection. Activity's empty state, Account, Settings, and Payment preference opened. Earlier checks on a Pixel 8 API 35 emulator verified Firebase registration, the 1,250 metre demo route, an eight-field request, a console-entered trip update, and restoration of an active request after restart. The current drawer routes, Saved places, Help and support, and revised direct transition from Review to active ride have been compiled and unit tested, but not checked on an emulator.

The regression test covers Firebase's JSON `null` response when a request ID does not exist. Retrofit's direct nullable suspend return threw before the app could write the booking; `BookingApi.read` now returns a `Response` so the null body can be handled normally.
