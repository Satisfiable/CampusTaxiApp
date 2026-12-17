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
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import java.util.Locale

class JourneyFragment : Fragment() {
    private val model: BookingModel by activityViewModels()
    private var binding: FragmentJourneyBinding? = null
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var leaving = false
    private var completionRequested = false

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
        b.completeRide.setOnClickListener {
            completionRequested = true
            b.completeRide.isEnabled = false
            model.finishDemoRide()
        }
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    val activity = requireActivity() as MainActivity
                    if (!leaving && (state.demoReceiptReady || state.trip?.status == "COMPLETED")) {
                        leaving = true
                        activity.showReceipt()
                    } else if (!leaving && state.trip?.status in setOf("CANCELLED", "NO_DRIVERS")) {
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
                        b.tripEta.text = "${((state.route?.seconds ?: 240) + 59) / 60} min · demo trip"
                        val realDriver = state.trip?.driver?.takeIf { it.isNotBlank() }
                        b.driverName.text = realDriver ?: "JK     Jin Kim"
                        b.vehicle.text = if (realDriver == null) "White sedan / CT 2048 · demo"
                            else "Vehicle details not provided"
                        b.completeRide.isEnabled = !state.busy && !completionRequested
                        draw(state)
                    }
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
        binding = null; map = null; mapView?.onDestroy(); mapView = null
        super.onDestroyView()
    }
}
