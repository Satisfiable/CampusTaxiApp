package edu.kmu.campustaxi

import android.os.Bundle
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

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentRequestingRideBinding.inflate(inflater, container, false)
        binding = b
        b.back.setOnClickListener { goBack() }
        b.requestRide.setOnClickListener { model.book() }
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                model.state.collect { state ->
                    if (state.submitted && !leaving) {
                        failureSnackbar?.dismiss()
                        binding?.requestStatus?.text = "Ride request received."
                        binding?.requestHint?.text = "Opening your ride…"
                        binding?.requestRide?.visibility = View.GONE
                        delay(DEMO_STAGE_DURATION_MS)
                        leaving = true
                        (requireActivity() as MainActivity).showActiveRide()
                    } else if (!leaving && !state.busy && state.id == null && state.route == null && !state.requestError) {
                        leaving = true
                        (requireActivity() as MainActivity).showReviewBooking()
                    } else binding?.let { b ->
                        b.pickup.text = Catalog.places[state.draft.pickup].displayLabel()
                        b.destination.text = Catalog.places[state.draft.destination].displayLabel()
                        val canRetry = !state.submitted && !state.busy && (state.requestError || state.id != null)
                        b.requestStatus.text = when {
                            state.submitted -> "Ride request received."
                            state.requestError -> BookingErrors.REQUEST
                            canRetry -> "Ride request confirmation is pending."
                            else -> getString(R.string.sending_request)
                        }
                        b.requestHint.text = state.id?.let {
                            "Request reference: ${it.take(8)}"
                        } ?: "Please wait for confirmation."
                        b.progress.isIndeterminate = state.busy && !state.submitted
                        b.requestRide.text = "Retry request"
                        b.requestRide.visibility = if (canRetry) View.VISIBLE else View.GONE
                        if (state.requestError) {
                            b.progress.setProgressCompat(43, false)
                            if (!failureShown) showFailure(b.root, state.id != null)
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

    private fun goBack() {
        val activity = requireActivity() as MainActivity
        if (model.state.value.id == null) activity.showReviewBooking() else activity.showHome()
    }

    private fun showFailure(root: View, savedRequest: Boolean) {
        failureShown = true
        val message = if (savedRequest) "Your request is saved for retry." else "Try sending your request again."
        failureSnackbar = Snackbar.make(root, message, Snackbar.LENGTH_LONG)
            .setBackgroundTint(ContextCompat.getColor(requireContext(), R.color.campus_dark))
            .setTextColor(ContextCompat.getColor(requireContext(), R.color.white))
            .setActionTextColor(ContextCompat.getColor(requireContext(), R.color.campus_yellow))
            .setAction("Retry") { model.book() }
            .also { it.show() }
    }

    override fun onDestroyView() {
        failureSnackbar?.dismiss()
        failureSnackbar = null
        failureShown = false
        leaving = false
        binding = null
        super.onDestroyView()
    }
}
