package edu.kmu.campustaxi

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import edu.kmu.campustaxi.databinding.FragmentDestinationBinding
import kotlinx.coroutines.launch

class DestinationFragment : Fragment() {
    private val model: BookingModel by activityViewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentDestinationBinding.inflate(inflater, container, false)
        val activity = requireActivity() as MainActivity
        var pickup = arguments?.getInt("selectedPickup", -1)?.takeIf { it in Catalog.places.indices }
            ?: model.state.value.draft.pickup
        var destination = arguments?.getInt("selectedDestination", -1)?.takeIf { it in Catalog.places.indices }
            ?: model.state.value.draft.destination
        fun render() {
            b.from.text = Catalog.places[pickup].displayLabel()
            b.to.text = Catalog.places[destination].displayLabel()
        }
        fun choices(anchor: View, selected: (Int) -> Unit) {
            PopupMenu(requireContext(), anchor).apply {
                Catalog.places.forEachIndexed { index, place -> menu.add(0, index, index, place.displayLabel()) }
                setOnMenuItemClickListener { selected(it.itemId); b.status.visibility = View.GONE; render(); true }
                show()
            }
        }
        b.from.setOnClickListener { choices(b.from) { pickup = it } }
        b.to.setOnClickListener { choices(b.to) { destination = it } }
        b.station.setOnClickListener { destination = 1; b.status.visibility = View.GONE; render() }
        val unavailable = View.OnClickListener {
            val otherStop = Catalog.places.first { it != Catalog.places[pickup] }
            b.status.text = getString(R.string.stop_unavailable, otherStop.displayLabel())
            b.status.visibility = View.VISIBLE
        }
        b.gangchang.setOnClickListener(unavailable)
        b.hospital.setOnClickListener(unavailable)
        b.back.setOnClickListener {
            if (arguments?.getBoolean("fromDetails") == true) activity.showBookingForm() else activity.showHome()
        }
        b.confirm.setOnClickListener {
            if (pickup == destination) {
                b.status.text = "Pick a different destination."
                b.status.visibility = View.VISIBLE
                return@setOnClickListener
            }
            b.confirm.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                val current = model.state.value
                if (!current.busy && current.id != null && current.trip?.status !in terminalStatuses) {
                    if (current.submitted) activity.showActiveRide() else activity.showRequestingRide()
                    return@launch
                }
                val ready = model.startNewRide()
                if (!ready) {
                    b.status.text = model.state.value.message
                    b.status.visibility = View.VISIBLE
                    b.confirm.isEnabled = true
                    return@launch
                }
                model.change(model.state.value.draft.copy(pickup = pickup, destination = destination))
                model.preferences.edit()
                    .putBoolean("destination_confirmed", true).apply()
                if (arguments?.getBoolean("fromDetails") == true) activity.showBookingForm()
                else activity.showRideSelection()
            }
        }
        render()
        return b.root
    }
}
