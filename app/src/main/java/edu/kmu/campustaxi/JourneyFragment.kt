package edu.kmu.campustaxi

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import edu.kmu.campustaxi.databinding.FragmentJourneyBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class JourneyFragment : Fragment() {
    private val model: BookingModel by activityViewModels()
    private var binding: FragmentJourneyBinding? = null
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var leaving = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        MapLibre.getInstance(requireContext())
        val b = FragmentJourneyBinding.inflate(inflater, container, false)
        binding = b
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
        b.tripHelp.setOnClickListener {
            Toast.makeText(requireContext(), R.string.demo_ride_notice, Toast.LENGTH_LONG).show()
        }
        b.dispatchStatus.setOnClickListener {
            val state = model.state.value
            if (state.demoCompletionError && state.showingDemoJourney) {
                state.id?.let { model.completeDemoJourney(it) }
            } else model.retryUpdates()
        }
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val journeyShownAt = LocalTime.now()
        val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    val activity = requireActivity() as MainActivity
                    if (!leaving && state.trip?.status == "COMPLETED") {
                        leaving = true
                        activity.showReceipt()
                    } else if (!leaving && state.submitted && !state.busy &&
                        !state.showingDemoJourney && state.trip?.status != "IN_PROGRESS") {
                        leaving = true
                        activity.showActiveRide()
                    } else if (!leaving && state.id == null && !state.busy) {
                        leaving = true
                        activity.showHome()
                    } else binding?.let { b ->
                        val destination = displayPlace(state.request?.destination
                            ?: Catalog.places[state.draft.destination].label)
                        val metres = state.route?.metres ?: 1250
                        b.subtitle.text = "To $destination · ${String.format(Locale.US, "%.2f", metres / 1000.0)} km"
                        val minutes = ((state.route?.seconds ?: 240) + 59) / 60
                        b.tripEta.text = if (state.showingDemoJourney) {
                            val arrival = journeyShownAt.plusMinutes(minutes.toLong()).format(timeFormat)
                            val duration = if (minutes == 1) "1 minute" else "$minutes minutes"
                            "$arrival · $duration"
                        } else "$minutes min · demo trip"
                        b.driverName.text = state.trip?.driver?.takeIf { it.isNotBlank() }
                            ?: if (state.showingDemoJourney) "$DEMO_DRIVER_NAME · demo driver" else "Driver details unavailable"
                        b.vehicle.text = if (state.showingDemoJourney) "White sedan / CT 2048 · demo"
                            else "Vehicle details not provided"
                        b.dispatchStatus.isClickable = state.updatesUnavailable || state.demoCompletionError
                        b.dispatchStatus.text = when {
                            state.demoCompletionError && state.showingDemoJourney -> "Couldn’t save the demo receipt. Tap to retry."
                            state.showingDemoJourney -> "Your demo receipt will open shortly."
                            state.updatesUnavailable -> BookingErrors.UPDATES
                            !state.trip?.note.isNullOrBlank() -> state.trip?.note
                            state.cancellationRequested -> "This trip has already started."
                            else -> "Waiting for the dispatcher to complete this ride."
                        }
                        draw(state)
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                model.state
                    .map { state ->
                        state.id?.takeIf { state.showingDemoJourney && state.canAdvanceDemoRide && !state.demoCompletionError }
                    }
                    .distinctUntilChanged()
                    .collectLatest { id ->
                        if (id != null) {
                            delay(DEMO_STAGE_DURATION_MS)
                            model.completeDemoJourney(id)
                        }
                    }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.largeText.collect { enabled ->
                    binding?.dispatchStatus?.textSize = if (enabled) 22f else 14f
                }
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
        leaving = false
        binding = null; map = null; mapView?.onDestroy(); mapView = null
        super.onDestroyView()
    }
}
