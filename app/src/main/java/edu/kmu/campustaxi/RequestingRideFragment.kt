package edu.kmu.campustaxi

import android.os.Bundle
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import edu.kmu.campustaxi.databinding.FragmentRequestingRideBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class RequestingRideFragment : Fragment() {
    private val model: BookingModel by activityViewModels()
    private var binding: FragmentRequestingRideBinding? = null
    private var failureSnackbar: Snackbar? = null
    private var failureShown = false
    private var leaving = false
    private var openedAt = 0L

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentRequestingRideBinding.inflate(inflater, container, false)
        binding = b
        openedAt = SystemClock.elapsedRealtime()
        b.back.setOnClickListener { (requireActivity() as MainActivity).showReviewBooking() }
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    if (state.id != null && !leaving) {
                        leaving = true
                        failureSnackbar?.dismiss()
                        viewLifecycleOwner.lifecycleScope.launch {
                            delay((4_000L - (SystemClock.elapsedRealtime() - openedAt)).coerceAtLeast(0L))
                            (requireActivity() as MainActivity).showActiveRide()
                        }
                    } else if (!leaving && !state.busy && state.route == null) {
                        leaving = true
                        (requireActivity() as MainActivity).showReviewBooking()
                    } else binding?.let { b ->
                        b.pickup.text = Catalog.places[state.draft.pickup].displayLabel()
                        b.destination.text = Catalog.places[state.draft.destination].displayLabel()
                        b.requestStatus.text = if (state.requestError) BookingErrors.REQUEST else getString(R.string.sending_request)
                        b.requestHint.visibility = if (state.requestError) View.GONE else View.VISIBLE
                        b.progress.isIndeterminate = !state.requestError
                        if (state.requestError) {
                            b.progress.setProgressCompat(43, false)
                            if (!failureShown) showFailure(b.root)
                        } else if (state.busy) {
                            failureShown = false
                            failureSnackbar?.dismiss()
                            failureSnackbar = null
                        }
                    }
                }
            }
        }
    }

    private fun showFailure(root: View) {
        failureShown = true
        failureSnackbar = Snackbar.make(root, "Your details are saved.", Snackbar.LENGTH_INDEFINITE)
            .setBackgroundTint(ContextCompat.getColor(requireContext(), R.color.campus_dark))
            .setTextColor(ContextCompat.getColor(requireContext(), R.color.white))
            .setActionTextColor(ContextCompat.getColor(requireContext(), R.color.campus_yellow))
            .setAction("Retry") { model.book() }
            .also { it.show() }
    }

    override fun onDestroyView() {
        failureSnackbar?.dismiss()
        failureSnackbar = null
        binding = null
        super.onDestroyView()
    }
}
