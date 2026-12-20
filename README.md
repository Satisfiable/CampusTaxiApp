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

**Find a ride** opens destination selection. If a request is pending or a ride is already active, **Confirm destination** returns to that request. The app saves the request ID and payload before sending them. **Retry request** checks the same ID after an interruption and sends the request only if that ID is missing from Firebase. A new booking can start after the current ride reaches a terminal status.

After Firebase confirms the booking, the demo advances through **Your ride is on its way**, **Enjoy the journey**, and the receipt at three-second intervals. The simulated journey saves its receipt on the device. A Firebase trip that is already in progress or has ended takes precedence. Driver messaging and calling remain simulated. The driver note in Booking details belongs to the current rider’s draft and clears when the route changes or the request is saved.

A dispatcher update to `COMPLETED` saves the accepted fare to Activity and opens the receipt. For a demo ride that has not started, **Cancel ride** automatically closes the booking when Firebase records the cancellation. The arrival timer pauses while the cancellation dialog is open. The app saves the cancellation in Activity under **Other rides**, with no payment due, and offers **Plan a new ride**. **Refresh status** checks the existing trip and recovers a previously recorded cancellation after an interrupted connection.

The receipt also opens a Figma-style rating page with the driver card, five stars, an optional comment, Submit rating, and Skip. Submitting saves the rating and comment locally under the trip reference; Activity's receipt displays them. Submit and Skip both return to Activity.

Larger booking status text, payment preference, and the other demo settings are saved per signed-in rider on this device. A rider who signs in for the first time starts with the defaults.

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

After signing in and submitting a booking, tap the Account ID in Account and the trip reference in the active ride to copy their full values. In Realtime Database, create `trips/<UID>/<request ID>` with the five fields shown on PDF page 45. Start with `SEARCHING`, `fareWon: 5400` for Standard (or `7400` for Large), `driver: "Demo Driver"`, `updatedAt: 1`, and `note: "Waiting for dispatch"`. Advance the same record through `ASSIGNED`, `ARRIVING`, `IN_PROGRESS`, and `COMPLETED`. Increment `updatedAt` and update the note for each step. Activity shows the dispatcher-confirmed receipt and simulated payment actions. For a demo cancellation test, cancel before the trip starts. The app treats the saved record at `cancellationRequests/<UID>/<request ID>` as confirmation, even when there is no dispatcher trip record.

## Verification

`assembleDebug` and `testDebugUnitTest` passed with Gradle 8.9 and JDK 17, including the six supplied JVM tests. Emulator checks covered retry after a lost response, dispatcher-controlled journey and receipt transitions, and driver-note privacy. A Room version 2 fixture verified that the database upgrade preserves confirmed bookings and history. A Pixel 8 API 35 emulator with local Firebase verified automatic cancellation before a dispatcher trip exists. A Medium Phone API 37 emulator verified recovery of an existing pending cancellation.

The regression test covers Firebase's JSON `null` response when a request ID does not exist. Retrofit's direct nullable suspend return threw before the app could write the booking; `BookingApi.read` now returns a `Response` so the null body can be handled normally.
