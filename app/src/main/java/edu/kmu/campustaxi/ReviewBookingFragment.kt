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
import edu.kmu.campustaxi.databinding.FragmentReviewBookingBinding
import kotlinx.coroutines.launch

class ReviewBookingFragment : Fragment() {
    private val model: BookingModel by activityViewModels()
    private var render: ((BookingState) -> Unit)? = null
    private var leaving = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentReviewBookingBinding.inflate(inflater, container, false)
        b.back.setOnClickListener { (requireActivity() as MainActivity).showBookingForm() }
        b.requestRide.setOnClickListener {
            leaving = true
            model.book()
            (requireActivity() as MainActivity).showRequestingRide()
        }
        b.status.setOnClickListener {
            if (model.state.value.route == null && !model.state.value.busy) model.preview()
        }
        render = { state ->
            if (state.id != null && !leaving) {
                leaving = true
                (requireActivity() as MainActivity).showActiveRide()
            } else {
                b.pickup.text = Catalog.places[state.draft.pickup].displayLabel()
                b.destination.text = Catalog.places[state.draft.destination].displayLabel()
                b.ride.text = rides[state.draft.ride].label
                b.arrival.text = state.route?.let { "About ${it.seconds / 60} min" } ?: "Calculating"
                b.passengers.text = "${state.draft.passengers} passenger${if (state.draft.passengers == 1) "" else "s"}"
                val preferences = requireContext().getSharedPreferences("campus_ui", 0)
                b.payment.text = preferences.paymentMethod
                b.fare.text = state.route?.let { "KRW ${fare(rides[state.draft.ride].base, it.metres).formatWon()}" } ?: "—"
                val scheduled = requireContext().getSharedPreferences("campus_ui", 0).let {
                    it.getLong("pickup_date", 0L) != 0L || it.getInt("pickup_hour", -1) >= 0
                }
                b.status.text = when {
                    state.requestError -> BookingErrors.REQUEST
                    state.busy && state.message == "Sending your ride request..." -> state.message
                    state.message == BookingErrors.ROUTE -> "${state.message} Tap to retry."
                    state.route == null -> state.message
                    scheduled -> "You can’t book ahead in this demo. We’ll send your request right away."
                    else -> getString(R.string.demo_ride_notice)
                }
                b.progress.visibility = if (state.busy) View.VISIBLE else View.GONE
                b.requestRide.isEnabled = state.route != null && !state.busy
            }
        }
        return b.root
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (model.state.value.route == null && !model.state.value.busy) model.preview()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { render?.invoke(it) }
            }
        }
    }
    override fun onDestroyView() { render = null; leaving = false; super.onDestroyView() }
}
