package edu.kmu.campustaxi

import android.graphics.Color
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import edu.kmu.campustaxi.databinding.DialogCancelBinding
import edu.kmu.campustaxi.databinding.FragmentActiveTripBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

class ActiveTripFragment : Fragment() {
    private val model: BookingModel by activityViewModels()
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var render: ((BookingState) -> Unit)? = null
    private var navigateWhenCleared = false
    private var leavingForReceipt = false
    private var leavingForJourney = false
    private var cancelDialog: Dialog? = null
    private val showingCancelDialog = MutableStateFlow(false)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        MapLibre.getInstance(requireContext())
        val b = FragmentActiveTripBinding.inflate(inflater, container, false)
        val liveMap = MapView(requireContext())
        b.mapContainer.addView(liveMap)
        mapView = liveMap.also { view ->
            view.onCreate(savedInstanceState)
            view.getMapAsync { loaded ->
                map = loaded
                val style = """{"version":8,"sources":{"osm":{"type":"raster","tiles":["${MapConfig.TILE}"],"tileSize":256,"attribution":"© OpenStreetMap contributors"}},"layers":[{"id":"base","type":"raster","source":"osm"}]}"""
                loaded.setStyle(Style.Builder().fromJson(style)) {
                    loaded.cameraPosition = CameraPosition.Builder()
                        .target(LatLng(35.853, 128.479)).zoom(14.5).build()
                    draw(model.state.value)
                }
            }
        }
        b.back.setOnClickListener { (requireActivity() as MainActivity).showHome() }
        b.messageDriver.setOnClickListener {
            Toast.makeText(requireContext(), "You can’t send messages in the demo.", Toast.LENGTH_SHORT).show()
        }
        b.callDriver.setOnClickListener {
            Toast.makeText(requireContext(), "You can’t make calls in the demo.", Toast.LENGTH_SHORT).show()
        }
        b.cancel.setOnClickListener {
            val content = DialogCancelBinding.inflate(layoutInflater)
            val dialog = MaterialAlertDialogBuilder(requireContext()).setView(content.root).create()
            content.keepRide.setOnClickListener { dialog.dismiss() }
            content.requestCancellation.setOnClickListener { dialog.dismiss(); model.cancel() }
            cancelDialog = dialog
            dialog.setOnDismissListener { showingCancelDialog.value = false }
            showingCancelDialog.value = true
            dialog.show()
        }
        b.newBooking.setOnClickListener {
            navigateWhenCleared = true
            model.newBooking()
        }
        b.refreshStatus.setOnClickListener { model.retryUpdates() }
        render = { state ->
            if (state.trip?.status == "COMPLETED" && !leavingForReceipt) {
                leavingForReceipt = true
                (requireActivity() as MainActivity).showReceipt()
            } else if ((state.showingDemoJourney || state.trip?.status == "IN_PROGRESS") && !leavingForJourney) {
                leavingForJourney = true
                (requireActivity() as MainActivity).showJourney()
            } else if (navigateWhenCleared && state.id == null) {
                navigateWhenCleared = false
                (requireActivity() as MainActivity).showDestination()
            } else {
                val tripStatus = state.trip?.status
                if (tripStatus in terminalStatuses) cancelDialog?.dismiss()
                val demoArrival = state.showingDemoArrival
                val arriving = demoArrival || tripStatus == "ASSIGNED" || tripStatus == "ARRIVING"
                b.findingPanel.visibility = if (!arriving && (tripStatus == null || tripStatus == "SEARCHING")) View.VISIBLE else View.GONE
                b.arrivalPanel.visibility = if (arriving || tripStatus == "IN_PROGRESS") View.VISIBLE else View.GONE
                b.title.text = when {
                    state.cancellationPending -> "Confirming cancellation"
                    demoArrival -> "Your ride is on its way"
                    tripStatus == null -> if (state.submitted) "Finding your ride" else "Loading booking…"
                    tripStatus == "ASSIGNED" -> "Driver assigned"
                    tripStatus == "ARRIVING" -> "Your ride is on its way"
                    tripStatus == "SEARCHING" -> "Finding your ride"
                    else -> when (tripStatus) {
                        "IN_PROGRESS" -> "Your trip is underway"
                        "COMPLETED" -> "You have arrived"
                        "CANCELLED" -> "Ride cancelled"
                        "NO_DRIVERS" -> "No drivers available"
                        else -> "Your ride"
                    }
                }
                b.subtitle.text = when {
                    state.cancellationPending -> "Checking the saved demo cancellation."
                    demoArrival -> "Your demo driver is heading to your pickup spot."
                    tripStatus == null -> if (MapConfig.DEMO) "Looking for a demo driver." else "Waiting for a driver assignment."
                    arriving -> "Meet your driver at your pickup spot."
                    tripStatus == "SEARCHING" -> "Searching near Keimyung University."
                    else -> when (tripStatus) {
                        "IN_PROGRESS" -> "You can plan a new ride after this trip ends."
                        in terminalStatuses -> "See trip details in Activity."
                        else -> "Keep this screen open for updates."
                    }
                }
                b.route.text = "${displayPlace(state.request?.pickup ?: Catalog.places[state.draft.pickup].label)}\n↓\n${displayPlace(state.request?.destination ?: Catalog.places[state.draft.destination].label)}"
                val realDriver = state.trip?.driver?.takeIf {
                    it.isNotBlank() && tripStatus in setOf("ASSIGNED", "ARRIVING", "IN_PROGRESS")
                }
                b.driver.text = realDriver ?: if (demoArrival) "$DEMO_DRIVER_NAME · demo driver" else "Driver details unavailable"
                b.vehicle.text = if (demoArrival) "White sedan / CT 2048 · demo" else "Vehicle details not provided"
                b.eta.text = when {
                    demoArrival -> "Demo · 3 min away"
                    tripStatus == "ASSIGNED" -> "Assigned · demo ride"
                    else -> "Arriving · demo ride"
                }
                val note = state.trip?.note?.takeIf { it.isNotBlank() }
                b.status.text = when {
                    state.refreshingTrip -> "Checking for an update…"
                    state.updatesUnavailable -> "Couldn’t check for updates. Try Refresh status again."
                    !state.submitted -> "Loading your request…"
                    state.cancellationError -> BookingErrors.CANCEL
                    state.cancellationPending -> "Finishing your cancellation…"
                    state.busy && tripStatus !in terminalStatuses && state.submitted -> state.message
                    demoArrival -> ""
                    note != null -> note
                    else -> when (tripStatus) {
                        null -> if (state.checkedTrip) "The dispatcher hasn’t created a trip yet."
                            else "Checking for dispatcher updates…"
                        "SEARCHING" -> "We’re looking for a driver."
                        "ASSIGNED", "ARRIVING" -> "Your driver is on the way."
                        "IN_PROGRESS" -> "Your trip is in progress."
                        else -> "This trip has ended."
                    }
                }
                b.status.visibility = if (b.status.text.isNullOrBlank()) View.GONE else View.VISIBLE
                b.reference.text = "Trip reference: ${state.id?.take(8) ?: "—"} · tap to copy"
                b.reference.setOnClickListener {
                    state.id?.let { id ->
                        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Trip reference", id))
                        Toast.makeText(requireContext(), "Trip reference copied", Toast.LENGTH_SHORT).show()
                    }
                }
                b.progress.visibility = if (state.busy || state.refreshingTrip) View.VISIBLE else View.GONE
                b.refreshStatus.visibility = if (state.submitted && tripStatus !in terminalStatuses) View.VISIBLE else View.GONE
                b.refreshStatus.isEnabled = !state.busy && !state.refreshingTrip
                b.cancel.visibility = if (state.submitted && !state.cancellationPending &&
                    (tripStatus == null || canCancel(tripStatus))) View.VISIBLE else View.GONE
                b.cancel.isEnabled = !state.busy && !state.refreshingTrip
                b.newBooking.visibility = if (tripStatus in terminalStatuses) View.VISIBLE else View.GONE
                b.newBooking.isEnabled = !state.busy
                draw(state)
            }
        }
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { render?.invoke(it) }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                model.state
                    .combine(showingCancelDialog) { state, dialogOpen ->
                        state.id?.takeIf { state.showingDemoArrival && state.canAdvanceDemoRide && !dialogOpen }
                    }
                    .distinctUntilChanged()
                    .collectLatest { id ->
                        if (id != null) {
                            delay(DEMO_STAGE_DURATION_MS)
                            model.startDemoJourney(id)
                        }
                    }
            }
        }
        val status = requireView().findViewById<android.widget.TextView>(R.id.status)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.largeText.collect { enabled -> status.textSize = if (enabled) 22f else 13f }
            }
        }
    }

    private fun draw(state: BookingState) {
        val loaded = map ?: return
        if (loaded.style == null) return
        loaded.clear()
        val start = Catalog.places[state.draft.pickup]
        val end = Catalog.places[state.draft.destination]
        loaded.addMarker(MarkerOptions().position(LatLng(start.lat, start.lon)).title("Pickup"))
        loaded.addMarker(MarkerOptions().position(LatLng(end.lat, end.lon)).title("Destination"))
        loaded.addPolyline(PolylineOptions()
            .add(LatLng(start.lat, start.lon), LatLng(end.lat, end.lon))
            .color(Color.rgb(12, 106, 96)).width(5f))
    }

    override fun onStart() { super.onStart(); mapView?.onStart() }
    override fun onResume() { super.onResume(); mapView?.onResume() }
    override fun onPause() { mapView?.onPause(); super.onPause() }
    override fun onStop() { mapView?.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); mapView?.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); mapView?.onSaveInstanceState(outState)
    }
    override fun onDestroyView() {
        cancelDialog?.dismiss()
        cancelDialog = null
        leavingForReceipt = false
        leavingForJourney = false
        render = null; map = null; mapView?.onDestroy(); mapView = null
        super.onDestroyView()
    }
}
