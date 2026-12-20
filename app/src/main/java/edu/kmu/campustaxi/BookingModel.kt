package edu.kmu.campustaxi

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.UUID

internal const val DEMO_STAGE_DURATION_MS = 3_000L
internal const val DEMO_DRIVER_NAME = "Jin Kim"

internal object BookingErrors {
    const val ROUTE = "Couldn’t load the route."
    const val REQUEST = "Ride request failed."
    const val UPDATES = "Ride updates unavailable. Tap to retry."
    const val CANCEL = "Couldn’t confirm cancellation. Please try again."
    const val PAYMENT = "Demo payment failed. Retry from the receipt."
}

data class BookingState(
    val draft: Draft = Draft(),
    val route: Preview? = null,
    val busy: Boolean = false,
    val message: String = "Choose your pickup and destination.",
    val id: String? = null,
    val request: Request? = null,
    val submitted: Boolean = false,
    val trip: Trip? = null,
    val demoJourneyStarted: Boolean = false,
    val demoCompletionError: Boolean = false,
    val requestError: Boolean = false,
    val checkedTrip: Boolean = false,
    val refreshingTrip: Boolean = false,
    val updatesUnavailable: Boolean = false,
    val cancellationRequested: Boolean = false,
    val cancellationError: Boolean = false
) {
    val cancellationPending: Boolean
        get() = cancellationRequested && canCancel(trip?.status ?: "SEARCHING")

    private val simulatingRide: Boolean
        get() = MapConfig.DEMO && submitted && !cancellationPending &&
            canCancel(trip?.status ?: "SEARCHING")

    val showingDemoArrival: Boolean get() = simulatingRide && !demoJourneyStarted
    val showingDemoJourney: Boolean get() = simulatingRide && demoJourneyStarted

    val canAdvanceDemoRide: Boolean
        get() = simulatingRide && !busy && !refreshingTrip && !cancellationError
}

class BookingModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val services = app as TaxiApp
    val uid = requireNotNull(services.auth.currentUser).uid
    val preferences = app.riderPreferences(uid)
    private val dao = services.db.dao()
    private val gson = Gson()
    private val routes = Routes()
    private val noteKey = "driver_note_draft_$uid"
    var driverNote: String
        get() = saved.get<String>(noteKey).orEmpty()
        set(value) { saved[noteKey] = value }

    private val _state = MutableStateFlow(BookingState(
        busy = true,
        draft = saved.get<String>("draft")?.let { gson.fromJson(it, Draft::class.java) } ?: Draft()
    ))
    val state = _state.asStateFlow()
    val history = dao.history(uid).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val largeText = app.largeText(uid).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    private var routeJob: Job? = null
    private var tripJob: Job? = null
    private val tripUpdates = Mutex()

    init {
        viewModelScope.launch {
            try {
                dao.active(uid)?.let { restoreBooking(it) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun restoreBooking(booking: ActiveBooking) {
        val request = gson.fromJson(booking.requestJson, Request::class.java)
        val archived = dao.find(uid, booking.id)?.let { gson.fromJson(it.tripJson, Trip::class.java) }
        val draft = Draft(
            pickup = Catalog.places.indexOfFirst { it.label == request.pickup }.takeIf { it >= 0 } ?: 0,
            destination = Catalog.places.indexOfFirst { it.label == request.destination }.takeIf { it >= 0 } ?: 1,
            ride = rides.indexOfFirst { it.id == request.rideId }.takeIf { it >= 0 } ?: 0,
            passengers = request.passengers
        )
        _state.update {
            it.copy(
                id = booking.id, request = request, draft = draft, route = null,
                submitted = booking.submitted, trip = archived,
                cancellationRequested = booking.cancellationRequested,
                message = if (booking.submitted) "Finding your ride." else "Ride request confirmation is pending."
            )
        }
        if (booking.submitted && archived == null) watch(booking.id, refreshFromServer = true)
    }

    fun change(draft: Draft) {
        val current = _state.value
        if (current.id != null || (current.busy && routeJob?.isActive != true)) return
        routeJob?.cancel()
        if (draft.pickup != current.draft.pickup || draft.destination != current.draft.destination) {
            saved.remove<String>(noteKey)
        }
        saved["draft"] = gson.toJson(draft)
        _state.update { it.copy(
            draft = draft, busy = false, route = null, requestError = false,
            message = "Check your updated ride details."
        ) }
    }

    fun preview() {
        val current = _state.value
        if (current.id != null || (current.busy && routeJob?.isActive != true)) return
        routeJob?.cancel()
        val draft = current.draft
        routeJob = viewModelScope.launch {
            _state.update { it.copy(busy = true, route = null, message = "Loading route…") }
            try {
                val route = routes.preview(Catalog.places[draft.pickup], Catalog.places[draft.destination])
                _state.update { it.copy(
                    busy = false, route = route,
                    message = if (route == null) "Choose different stops." else "Your route is ready."
                ) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, message = BookingErrors.ROUTE) }
            }
        }
    }

    fun book() {
        val current = _state.value
        if (current.busy || current.submitted || (current.id == null && current.route == null)) return
        _state.update { it.copy(busy = true, requestError = false, message = "Sending your ride request…") }
        viewModelScope.launch {
            try {
                val booking = dao.active(uid) ?: createPendingBooking(current.draft)
                if (booking.submitted || _state.value.id != booking.id) {
                    restoreBooking(booking)
                }
                if (!booking.submitted) {
                    val request = requireNotNull(_state.value.request)
                    services.cloud.submit(uid, booking.id, request)
                    dao.confirmBooking(uid, booking.id)
                    _state.update { it.copy(submitted = true, message = "Finding your ride.") }
                    watch(booking.id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("CampusTaxi", "Booking submission failed", e)
                _state.update { it.copy(requestError = true, message = BookingErrors.REQUEST) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun createPendingBooking(draft: Draft): ActiveBooking {
        val pickup = Catalog.places[draft.pickup]
        val destination = Catalog.places[draft.destination]
        val request = Request(
            pickup.label, destination.label, rides[draft.ride].id, draft.passengers,
            pickup.lat, pickup.lon, destination.lat, destination.lon
        )
        val booking = ActiveBooking(uid, UUID.randomUUID().toString(), gson.toJson(request), submitted = false)
        if (dao.insertActive(booking) == -1L) return requireNotNull(dao.active(uid))
        saved.remove<String>(noteKey)
        return booking
    }

    private fun watch(id: String, refreshFromServer: Boolean = false) {
        tripJob?.cancel()
        tripJob = viewModelScope.launch {
            try {
                if (refreshFromServer) {
                    if (refreshTrip(id)) return@launch
                }
                services.cloud.observe(uid, id).first { trip -> applyTripUpdate(id, trip) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("CampusTaxi", "Could not observe trip", e)
                markTripUpdatesUnavailable(id)
            }
        }
    }

    private suspend fun refreshTrip(id: String): Boolean {
        val trip = try {
            withTimeout(12_000L) {
                val latest = services.cloud.readTrip(uid, id)
                if (canCancel(latest?.status ?: "SEARCHING") &&
                    !_state.value.cancellationRequested && services.cloud.hasCancellationRequest(uid, id)) {
                    rememberCancellationRequest(id)
                }
                latest
            }
        } catch (e: TimeoutCancellationException) {
            markTripUpdatesUnavailable(id)
            return false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("CampusTaxi", "Could not refresh trip", e)
            markTripUpdatesUnavailable(id)
            return false
        }
        return applyTripUpdate(id, trip)
    }

    private suspend fun applyTripUpdate(id: String, trip: Trip?): Boolean = tripUpdates.withLock {
        val current = _state.value
        if (current.id != id || current.trip?.status in terminalStatuses) return@withLock true
        val previousRevision = current.trip?.updatedAt ?: 0
        val latest = trip?.takeUnless { it.updatedAt > 0 && it.updatedAt < previousRevision } ?: current.trip
        val outcome = demoTripOutcome(latest, current.cancellationRequested)
        if (outcome != null && outcome.status in terminalStatuses) {
            archiveTrip(id, outcome)
        }
        _state.update {
            it.copy(trip = outcome, checkedTrip = true, refreshingTrip = false, updatesUnavailable = false,
                cancellationError = if (outcome?.status in terminalStatuses || outcome?.status == "IN_PROGRESS") false
                    else it.cancellationError)
        }
        outcome?.status in terminalStatuses
    }

    private suspend fun archiveTrip(id: String, trip: Trip) {
        val request = requireNotNull(_state.value.request)
        services.db.withTransaction {
            if (dao.find(uid, id) == null) {
                dao.save(HistoryRow(uid, id, gson.toJson(request), gson.toJson(trip),
                    savedAt = System.currentTimeMillis()))
            }
        }
    }

    private fun markTripUpdatesUnavailable(id: String) {
        _state.update {
            if (it.id == id) it.copy(refreshingTrip = false, updatesUnavailable = true) else it
        }
    }

    fun retryUpdates() {
        val current = _state.value
        val id = current.id ?: return
        if (!current.submitted || current.busy || current.refreshingTrip ||
            current.trip?.status in terminalStatuses) return
        _state.update { it.copy(refreshingTrip = true) }
        watch(id, refreshFromServer = true)
    }

    fun startDemoJourney(id: String) {
        _state.update {
            if (it.id == id && it.showingDemoArrival && it.canAdvanceDemoRide) {
                it.copy(demoJourneyStarted = true)
            } else it
        }
    }

    fun completeDemoJourney(id: String) = viewModelScope.launch {
        try {
            val completed = tripUpdates.withLock {
                val current = _state.value
                if (current.id != id || !current.showingDemoJourney || !current.canAdvanceDemoRide) {
                    return@withLock false
                }
                val rideId = requireNotNull(current.request).rideId
                val ride = rides.firstOrNull { it.id == rideId } ?: rides.first()
                val trip = Trip(
                    status = "COMPLETED",
                    fareWon = fare(ride.base, current.route?.metres ?: 1250),
                    driver = current.trip?.driver?.takeIf { it.isNotBlank() } ?: DEMO_DRIVER_NAME,
                    note = "Simulated ride complete."
                )
                archiveTrip(id, trip)
                _state.update { it.copy(trip = trip, demoCompletionError = false) }
                true
            }
            if (completed) tripJob?.cancel()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("CampusTaxi", "Could not save the demo receipt", e)
            _state.update { if (it.id == id) it.copy(demoCompletionError = true) else it }
        }
    }

    fun cancel() {
        val current = _state.value
        val id = current.id ?: return
        if (!current.submitted || current.busy || current.refreshingTrip || current.cancellationPending ||
            current.showingDemoJourney ||
            !canCancel(current.trip?.status ?: "SEARCHING")) return

        _state.update { it.copy(busy = true, cancellationError = false, message = "Cancelling your ride…") }
        viewModelScope.launch {
            try {
                val serverTrip = withTimeout(12_000L) { services.cloud.readTrip(uid, id) }
                if (applyTripUpdate(id, serverTrip) ||
                    !canCancel(_state.value.trip?.status ?: "SEARCHING")) return@launch
                withTimeout(12_000L) { services.cloud.cancel(uid, id) }
                tripJob?.cancelAndJoin()
                rememberCancellationRequest(id)
                applyTripUpdate(id, null)
                if (_state.value.trip?.status !in terminalStatuses) watch(id)
            } catch (e: TimeoutCancellationException) {
                markCancellationUnconfirmed()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("CampusTaxi", "Could not confirm cancellation", e)
                markCancellationUnconfirmed()
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    private fun markCancellationUnconfirmed() {
        _state.update { it.copy(cancellationError = canCancel(it.trip?.status ?: "SEARCHING")) }
    }

    private suspend fun rememberCancellationRequest(id: String) {
        dao.recordCancellationRequest(uid, id)
        _state.update {
            if (it.id == id) it.copy(cancellationRequested = true, cancellationError = false) else it
        }
    }

    suspend fun startNewRide(): Boolean {
        val current = _state.value
        if (current.busy) return false
        val id = current.id ?: return true
        if (current.trip?.status !in terminalStatuses) {
            _state.update { it.copy(message = if (current.submitted) "Finish your current ride first."
                else "Resume your pending request first.") }
            return false
        }
        _state.update { it.copy(busy = true) }
        return try {
            tripJob?.cancelAndJoin()
            dao.clearActive(uid, id)
            saved.remove<String>(noteKey)
            _state.value = BookingState(draft = current.draft)
            true
        } finally {
            _state.update { it.copy(busy = false) }
        }
    }

    fun newBooking() {
        viewModelScope.launch { startNewRide() }
    }

    fun pay(row: HistoryRow, fail: Boolean) {
        if (row.owner != uid || gson.fromJson(row.tripJson, Trip::class.java).status != "COMPLETED" || row.paid) return
        viewModelScope.launch {
            if (fail) _state.update { it.copy(message = BookingErrors.PAYMENT) }
            else {
                dao.pay(uid, row.id)
                _state.update { it.copy(message = "Marked as paid. You weren’t charged.") }
            }
        }
    }

    fun large(enabled: Boolean) {
        viewModelScope.launch { services.saveLargeText(uid, enabled) }
    }
}
