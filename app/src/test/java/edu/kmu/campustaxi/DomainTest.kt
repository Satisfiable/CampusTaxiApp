package edu.kmu.campustaxi
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
class DomainTest {
    @Test fun kilometreBoundary() {
        assertEquals(4700L, fare(4000, 1000))
        assertEquals(5400L, fare(4000, 1001))
        assertEquals(6800L, fare(4000, 3200))
    }
    @Test fun demoFare() {
        assertEquals(5400L, fare(4000, 1250))
        assertEquals(7400L, fare(6000, 1250))
    }
    @Test fun invalidDistances() {
        for (n in listOf(-1, 0, 100001)) {
            try { fare(4000, n); fail("Accepted $n") }
            catch (_: IllegalArgumentException) {}
        }
    }
    @Test fun terminalStatesNeverAdvance() {
        for (from in terminalStatuses) for (to in statuses) assertFalse(canMove(from, to))
    }
    @Test fun cancellationWindow() {
        assertTrue(canCancel("SEARCHING"))
        assertTrue(canCancel("ARRIVING"))
        assertFalse(canCancel("IN_PROGRESS"))
        assertFalse(canCancel("COMPLETED"))
    }
    @Test fun recordedCancellationEndsAnUnstartedDemoRide() {
        assertNull(demoTripOutcome(null, cancellationRecorded = false))
        for (ride in listOf(null, Trip(status = "SEARCHING"), Trip(status = "ASSIGNED"), Trip(status = "ARRIVING"))) {
            assertEquals(ride, demoTripOutcome(ride, cancellationRecorded = false))
            val cancelled = requireNotNull(demoTripOutcome(ride, cancellationRecorded = true))
            assertEquals("CANCELLED", cancelled.status)
            assertEquals(0L, cancelled.fareWon)
        }
    }

    @Test fun recordedCancellationPreservesStartedAndTerminalTrips() {
        for (status in setOf("IN_PROGRESS") + terminalStatuses) {
            val trip = Trip(status = status, fareWon = 5400, note = "Existing update")
            assertEquals(trip, demoTripOutcome(trip, cancellationRecorded = true))
        }
    }

    @Test fun demoProgressionRequiresAConfirmedRideAndStopsForCancellation() {
        val confirmed = BookingState(id = "demo", submitted = true)
        assertTrue(confirmed.canAdvanceDemoRide)
        assertTrue(confirmed.showingDemoArrival)
        assertFalse(confirmed.showingDemoJourney)
        assertTrue(confirmed.copy(demoJourneyStarted = true).showingDemoJourney)
        assertFalse(confirmed.copy(submitted = false).canAdvanceDemoRide)
        assertFalse(confirmed.copy(busy = true).canAdvanceDemoRide)
        assertFalse(confirmed.copy(cancellationRequested = true).canAdvanceDemoRide)
        for (status in setOf("IN_PROGRESS") + terminalStatuses) {
            val updated = confirmed.copy(trip = Trip(status = status))
            assertFalse(updated.canAdvanceDemoRide)
            assertFalse(updated.showingDemoArrival)
            assertFalse(updated.copy(demoJourneyStarted = true).showingDemoJourney)
        }
    }
    @Test fun demoRoutes() = runBlocking {
        val routes = Routes()
        val a = Catalog.places[0]; val b = Catalog.places[1]
        assertNull(routes.preview(a,a))
        val preview = requireNotNull(routes.preview(a,b))
        assertEquals(1250,preview.metres)
        assertEquals(listOf(a,b),preview.points)
        assertNull(routes.preview(a,Place("unknown","Unknown",35.0,128.0)))
    }
}
