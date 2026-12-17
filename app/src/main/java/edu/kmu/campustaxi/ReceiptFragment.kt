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
import edu.kmu.campustaxi.databinding.FragmentReceiptBinding
import kotlinx.coroutines.launch

class ReceiptFragment : Fragment() {
    private val model: BookingModel by activityViewModels()
    private var binding: FragmentReceiptBinding? = null
    private var navigateWhenCleared = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentReceiptBinding.inflate(inflater, container, false)
        binding = b
        val activity = requireActivity() as MainActivity
        b.back.setOnClickListener { activity.showHistory() }
        b.rateRide.setOnClickListener { activity.showRating() }
        b.viewHistory.setOnClickListener { activity.showHistory() }
        b.planAnother.setOnClickListener {
            navigateWhenCleared = true
            model.newBooking()
        }
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    if (navigateWhenCleared && state.id == null) {
                        navigateWhenCleared = false
                        (requireActivity() as MainActivity).showDestination()
                    } else if (state.id == null) {
                        (requireActivity() as MainActivity).showHistory()
                    } else binding?.let { b ->
                        b.pickup.text = displayPlace(state.request?.pickup ?: Catalog.places[state.draft.pickup].label)
                        b.destination.text = displayPlace(state.request?.destination ?: Catalog.places[state.draft.destination].label)
                        val amount = state.trip?.fareWon?.takeIf { it > 0 }
                            ?: fare(rides[state.draft.ride].base, 1250)
                        b.fare.text = "KRW ${amount.formatWon()}"
                        b.rideFare.text = "Ride fare  ·  KRW ${amount.formatWon()}"
                    }
                }
            }
        }
    }

    override fun onDestroyView() { binding = null; super.onDestroyView() }
}
