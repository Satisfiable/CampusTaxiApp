package edu.kmu.campustaxi

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import edu.kmu.campustaxi.databinding.FragmentOpenMapBinding
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

class OpenMapFragment : Fragment() {
    private val model: BookingModel by activityViewModels()
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var render: ((BookingState) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        MapLibre.getInstance(requireContext())
        val b = FragmentOpenMapBinding.inflate(inflater, container, false)
        val liveMap = MapView(requireContext())
        b.mapContainer.addView(liveMap)
        mapView = liveMap.also { view ->
            view.onCreate(savedInstanceState)
            view.getMapAsync { loaded ->
                map = loaded
                val style = """{"version":8,"sources":{"osm":{"type":"raster","tiles":["${MapConfig.TILE}"],"tileSize":256,"attribution":"© OpenStreetMap contributors"}},"layers":[{"id":"base","type":"raster","source":"osm"}]}"""
                loaded.setStyle(Style.Builder().fromJson(style)) {
                    loaded.cameraPosition = CameraPosition.Builder()
                        .target(LatLng(35.853, 128.479)).zoom(15.0).build()
                    draw(model.state.value)
                }
            }
        }
        b.back.setOnClickListener { (requireActivity() as MainActivity).showHome() }
        b.planRide.setOnClickListener {
            (requireActivity() as MainActivity).showDestination()
        }
        render = { state ->
            b.route.text = "${Catalog.places[state.draft.pickup].displayLabel()}  →  ${Catalog.places[state.draft.destination].displayLabel()}"
            b.planRide.text = "Plan a ride"
            draw(state)
        }
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { render?.invoke(it) }
            }
        }
    }

    private fun draw(state: BookingState) {
        val loaded = map ?: return
        if (loaded.style == null) return
        loaded.clear()
        listOf("Pickup" to state.draft.pickup, "Destination" to state.draft.destination)
            .forEach { (label, index) ->
                val place = Catalog.places[index]
                loaded.addMarker(MarkerOptions().position(LatLng(place.lat, place.lon)).title(label))
            }
    }

    override fun onStart() { super.onStart(); mapView?.onStart() }
    override fun onResume() { super.onResume(); mapView?.onResume() }
    override fun onPause() { mapView?.onPause(); super.onPause() }
    override fun onStop() { mapView?.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); mapView?.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView?.onSaveInstanceState(outState)
    }
    override fun onDestroyView() {
        render = null
        map = null
        mapView?.onDestroy()
        mapView = null
        super.onDestroyView()
    }
}
