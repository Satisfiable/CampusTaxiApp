package edu.kmu.campustaxi

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import edu.kmu.campustaxi.databinding.FragmentRideSelectionBinding
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

class RideSelectionFragment : Fragment() {
    private val model: BookingModel by activityViewModels()
    private var mapView: MapView? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        MapLibre.getInstance(requireContext())
        val b = FragmentRideSelectionBinding.inflate(inflater, container, false)
        val draft = model.state.value.draft
        var selected = draft.ride
        val map = MapView(requireContext())
        b.mapContainer.addView(map)
        mapView = map.also { view ->
            view.onCreate(savedInstanceState)
            view.getMapAsync { loaded ->
                val style = """{"version":8,"sources":{"osm":{"type":"raster","tiles":["${MapConfig.TILE}"],"tileSize":256,"attribution":"© OpenStreetMap contributors"}},"layers":[{"id":"base","type":"raster","source":"osm"}]}"""
                loaded.setStyle(Style.Builder().fromJson(style)) {
                    loaded.cameraPosition = CameraPosition.Builder().target(LatLng(35.853, 128.479)).zoom(14.5).build()
                    listOf(draft.pickup, draft.destination).forEach { index ->
                        val place = Catalog.places[index]
                        loaded.addMarker(MarkerOptions().position(LatLng(place.lat, place.lon)).title(place.displayLabel()))
                    }
                }
            }
        }
        b.route.text = "${Catalog.places[draft.pickup].displayLabel()} → ${Catalog.places[draft.destination].displayLabel()}"
        b.standardFare.text = "KRW ${fare(rides[0].base, 1250).formatWon()}"
        b.largeFare.text = "KRW ${fare(rides[1].base, 1250).formatWon()}"
        fun render() {
            b.standard.strokeWidth = if (selected == 0) 4 else 0
            b.large.strokeWidth = if (selected == 1) 4 else 0
            b.standard.strokeColor = requireContext().getColor(R.color.campus_green)
            b.large.strokeColor = requireContext().getColor(R.color.campus_green)
            b.continueRide.text = "Continue · KRW ${fare(rides[selected].base, 1250).formatWon()}"
        }
        b.standard.setOnClickListener { selected = 0; render() }
        b.large.setOnClickListener { selected = 1; render() }
        b.back.setOnClickListener { (requireActivity() as MainActivity).showDestination() }
        b.continueRide.setOnClickListener {
            model.change(model.state.value.draft.copy(ride = selected))
            (requireActivity() as MainActivity).showBookingForm()
        }
        render()
        return b.root
    }
    override fun onStart() { super.onStart(); mapView?.onStart() }
    override fun onResume() { super.onResume(); mapView?.onResume() }
    override fun onPause() { mapView?.onPause(); super.onPause() }
    override fun onStop() { mapView?.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); mapView?.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); mapView?.onSaveInstanceState(outState) }
    override fun onDestroyView() { mapView?.onDestroy(); mapView = null; super.onDestroyView() }
}
