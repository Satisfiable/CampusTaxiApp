package edu.kmu.campustaxi
import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.google.gson.Gson
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID

internal object BookingErrors {
    const val ROUTE = "Couldn’t load the route."
    const val REQUEST = "Ride request failed."
    const val UPDATES = "Ride updates unavailable."
    const val CANCEL = "Couldn’t cancel the ride. Try again."
    const val PAYMENT = "Demo payment failed. Retry from the receipt."
}

data class BookingState(val draft: Draft = Draft(), val route: Preview? = null,
    val busy: Boolean = false, val message: String = "Choose your pickup and destination.",
    val id: String? = null, val request: Request? = null, val trip: Trip? = null,
    val requestError: Boolean = false,
    val demoDriverFound: Boolean = false,
    val journeyStarted: Boolean = false,
    val demoReceiptReady: Boolean = false,
    val cancellationPending: Boolean = false,
    val cancellationError: Boolean = false)
class BookingModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val services = app as TaxiApp
    val uid = requireNotNull(services.auth.currentUser).uid
    private val dao = services.db.dao()
    private val gson = Gson()
    private val routes = Routes()
    private val _state = MutableStateFlow(BookingState(busy = true, draft =
        saved.get<String>("draft")?.let { gson.fromJson(it, Draft::class.java) } ?: Draft()))
    val state = _state.asStateFlow()
    val history = dao.history(uid).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 
  emptyList())
    val largeText = app.largeText().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    private var routeJob: Job? = null
    private var tripJob: Job? = null
    private var driverDemoJob: Job? = null
    private var journeyDemoJob: Job? = null
    private var demoStartedId: String? = null
    private var submission: Pair<String, Request>? = null
    private var revision = 0
    init {
        viewModelScope.launch {
            val active = dao.active(uid)
            if (active != null) {
                _state.update { it.copy(id=active.id, request=gson.fromJson(active.requestJson,
  Request::class.java), message="Finding your ride.") }
                watch(active.id)
            }
            _state.update { it.copy(busy=false) }
        }
    }
    fun change(draft: Draft) {
        if (_state.value.id != null || (_state.value.busy && routeJob?.isActive != true)) return
        routeJob?.cancel(); revision++
        submission = null
        saved["draft"] = gson.toJson(draft)
        _state.update { it.copy(draft=draft, busy=false, route=null, requestError=false, message="Check your updated ride details.") }
    }
    fun preview() {
        if (_state.value.id != null) return
        routeJob?.cancel(); val expected = ++revision

        val draft = _state.value.draft
        routeJob = viewModelScope.launch {
            _state.update { it.copy(busy=true, route=null, message="Loading route...") }
            try {
                val route = routes.preview(Catalog.places[draft.pickup], 
  Catalog.places[draft.destination])
                if (expected == revision) _state.update { it.copy(busy=false, route=route,
                    message=if (route == null) "Choose different stops." else "Your route is ready.") }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (expected == revision) _state.update { it.copy(busy=false, 
  message=BookingErrors.ROUTE) } }
        }
    }
    override fun onCleared() {
        routeJob?.cancel(); tripJob?.cancel(); driverDemoJob?.cancel(); journeyDemoJob?.cancel()
        super.onCleared()
    }
    fun book() {
        val current = _state.value
        if (current.busy || current.id != null || current.route == null) return
        viewModelScope.launch {
            _state.update { it.copy(busy=true, requestError=false,
                message="Sending your ride request...") }
            try {
                val d = current.draft
                val from = Catalog.places[d.pickup]; val to = Catalog.places[d.destination]
                val (id, req) = submission ?: (UUID.randomUUID().toString() to
                    Request(from.label, to.label, rides[d.ride].id, d.passengers,
                        from.lat, from.lon, to.lat, to.lon)).also { submission = it }
                services.cloud.submit(uid, id, req)
                dao.saveActive(ActiveBooking(uid, id, gson.toJson(req)))
                submission = null
                _state.update { it.copy(id=id, request=req, message="Finding your ride.") }
                watch(id)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                Log.e("CampusTaxi", "Booking submission failed", e)
                _state.update { it.copy(requestError=true, message=BookingErrors.REQUEST) }
            }
            finally { _state.update { it.copy(busy=false) } }
        }
    }
    fun ensureRideStatusStarted() {
        val current = _state.value
        val id = current.id ?: return
        if (demoStartedId == id || current.journeyStarted || current.trip?.status in terminalStatuses ||
            current.trip?.status == "IN_PROGRESS") return
        demoStartedId = id
        startDriverDemo(id)
        if (current.trip?.status in setOf("ASSIGNED", "ARRIVING")) scheduleJourney(id)
    }
    private fun startDriverDemo(id: String) {
        driverDemoJob?.cancel()
        driverDemoJob = viewModelScope.launch {
            delay(2_000)
            _state.update { state ->
                if (state.id == id && state.trip?.status !in terminalStatuses &&
                    state.trip?.status != "IN_PROGRESS") state.copy(demoDriverFound=true)
                else state
            }
            if (_state.value.demoDriverFound) scheduleJourney(id)
        }
    }
    private fun scheduleJourney(id: String) {
        if (journeyDemoJob?.isActive == true || _state.value.journeyStarted) return
        journeyDemoJob = viewModelScope.launch {
            delay(2_000)
            beginJourney(id)
        }
    }
    private fun beginJourney(id: String) {
        val current = _state.value
        if (current.id != id || current.busy || current.cancellationPending ||
            current.trip?.status in terminalStatuses ||
            (!current.demoDriverFound && current.trip?.status !in setOf("ASSIGNED", "ARRIVING", "IN_PROGRESS"))) return
        _state.update { it.copy(journeyStarted=true, message="Your journey is underway.") }
    }
    fun finishDemoRide() {
        val current = _state.value
        val id = current.id ?: return
        if (current.demoReceiptReady || (!current.journeyStarted && current.trip?.status != "IN_PROGRESS")) return
        viewModelScope.launch { completeDemoRide(id) }
    }
    private suspend fun completeDemoRide(id: String) {
        val current = _state.value
        if (current.id != id || current.busy || current.cancellationPending ||
            current.trip?.status in setOf("CANCELLED", "NO_DRIVERS")) return
        tripJob?.cancelAndJoin()
        val request = current.request ?: return
        val completed = current.trip?.takeIf { it.status == "COMPLETED" } ?: Trip(
            status="COMPLETED", fareWon=fare(rides[current.draft.ride].base, 1250),
            driver="Jin Kim", updatedAt=System.currentTimeMillis(),
            note="Demo ride complete.")
        val old = dao.find(uid, id)
        dao.save(HistoryRow(uid, id, gson.toJson(request), gson.toJson(completed),
            old?.paid ?: false, old?.savedAt ?: System.currentTimeMillis()))
        dao.clearActive(uid)
        journeyDemoJob?.cancel()
        _state.update { state ->
            if (state.id == id) state.copy(trip=completed, demoReceiptReady=true,
                message="Demo ride complete.") else state
        }
    }
    private fun watch(id: String) {
        tripJob?.cancel()
        tripJob = viewModelScope.launch {
            try {
                services.cloud.observe(uid, id).collect { trip ->
                    _state.update { it.copy(trip=trip,
                        cancellationPending=if (trip?.status == "IN_PROGRESS" || trip?.status in terminalStatuses) false else it.cancellationPending,
                        cancellationError=if (trip?.status == "IN_PROGRESS" || trip?.status in terminalStatuses) false else it.cancellationError) }
                    if (demoStartedId == id && trip?.status in setOf("ASSIGNED", "ARRIVING"))
                        scheduleJourney(id)
                    if (trip != null && trip.status in terminalStatuses) {
                        val req = requireNotNull(_state.value.request)
                        val old = dao.find(uid, id)
                        dao.save(HistoryRow(uid, id, gson.toJson(req), gson.toJson(trip),
                            old?.paid ?: false, old?.savedAt ?: System.currentTimeMillis()))
                        _state.update { it.copy(message="See trip details in Activity.") }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _state.update { it.copy(message=BookingErrors.UPDATES) } }
        }
    }
    fun cancel() {
        val s = _state.value
        val id = s.id ?: return
        if (s.busy || !canCancel(s.trip?.status ?: "SEARCHING")) return
        viewModelScope.launch {
            _state.update { it.copy(busy=true, cancellationError=false,
                message="Cancelling your ride...") }
            try {
                services.cloud.cancel(uid, id)
                val latest = _state.value
                if (latest.trip?.status == "IN_PROGRESS" || latest.trip?.status in terminalStatuses) {
                    _state.update { it.copy(message="Too late to cancel.") }
                    return@launch
                }
                tripJob?.cancelAndJoin()
                driverDemoJob?.cancel()
                journeyDemoJob?.cancel()
                val request = requireNotNull(latest.request)
                val cancelled = Trip(status="CANCELLED", updatedAt=System.currentTimeMillis(),
                    note="Cancelled by passenger")
                services.db.withTransaction {
                    val old = dao.find(uid, id)
                    dao.save(HistoryRow(uid, id, gson.toJson(request), gson.toJson(cancelled),
                        old?.paid ?: false, old?.savedAt ?: System.currentTimeMillis()))
                    dao.clearActive(uid)
                }
                demoStartedId = null
                _state.update { state ->
                    if (state.id == id) state.copy(trip=cancelled, demoDriverFound=false,
                        journeyStarted=false, cancellationPending=false, cancellationError=false,
                        message="Ride cancelled.") else state
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                Log.e("CampusTaxi", "Could not cancel ride", e)
                _state.update { it.copy(message=BookingErrors.CANCEL,
                    cancellationPending=false, cancellationError=true) }
                if (_state.value.id == id) {
                    watch(id)
                    startDriverDemo(id)
                }
            } finally {
                _state.update { it.copy(busy=false) }
                if (_state.value.cancellationError && _state.value.demoDriverFound) scheduleJourney(id)
            }
        }
    }
    suspend fun startNewRide(): Boolean {
        val current = _state.value
        if (current.busy) return false
        val id = current.id ?: return true
        if (current.trip?.status == "IN_PROGRESS") {
            _state.update { it.copy(message="Finish your current ride first.") }
            return false
        }
        _state.update { it.copy(busy=true) }
        return try {
            if (current.trip?.status !in terminalStatuses) {
                services.cloud.cancel(uid, id)
            }
            tripJob?.cancelAndJoin()
            driverDemoJob?.cancel(); journeyDemoJob?.cancel()
            if (current.trip?.status !in terminalStatuses) {
                val request = requireNotNull(current.request)
                val cancelled = Trip(status="CANCELLED", updatedAt=System.currentTimeMillis(),
                    note="Cancelled while planning another ride")
                dao.save(HistoryRow(uid, id, gson.toJson(request), gson.toJson(cancelled),
                    savedAt=System.currentTimeMillis()))
            }
            dao.clearActive(uid)
            submission = null
            demoStartedId = null
            _state.value = BookingState(draft=current.draft)
            true
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            Log.e("CampusTaxi", "Could not start a new ride", e)
            _state.update { it.copy(busy=false, message=BookingErrors.CANCEL) }
            false
        }
    }
    fun newBooking() {
        if (_state.value.trip?.status !in terminalStatuses || _state.value.busy) return
        viewModelScope.launch {
            dao.clearActive(uid); tripJob?.cancel(); driverDemoJob?.cancel(); journeyDemoJob?.cancel()
            demoStartedId = null
            _state.value = BookingState(draft=_state.value.draft)
        }
    }
    fun pay(row: HistoryRow, fail: Boolean) {
        if (gson.fromJson(row.tripJson, Trip::class.java).status != "COMPLETED" || row.paid) return
        viewModelScope.launch {
            if (fail) _state.update { it.copy(message=BookingErrors.PAYMENT) }
            else { dao.pay(uid, row.id); _state.update { it.copy(message="Marked as paid. You weren’t charged.") } }
        }
    }
    fun large(enabled: Boolean) { viewModelScope.launch { services.saveLargeText(enabled) } }
}
