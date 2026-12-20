package edu.kmu.campustaxi

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import edu.kmu.campustaxi.databinding.FragmentRatingBinding

class RatingFragment : Fragment() {
    private val model: BookingModel by activityViewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentRatingBinding.inflate(inflater, container, false)
        val activity = requireActivity() as MainActivity
        val state = model.state.value
        val tripId = state.id
        b.driverName.text = state.trip?.driver?.takeIf { it.isNotBlank() } ?: "Driver details unavailable"
        b.vehicle.text = "Vehicle details not provided"
        val prefs = requireContext().getSharedPreferences("campus_ui", 0)
        if (tripId != null) {
            b.rating.rating = prefs.getInt("rating_$tripId", 5).toFloat()
            b.feedback.setText(prefs.getString("rating_feedback_$tripId", ""))
        }
        b.back.setOnClickListener { activity.showReceipt() }
        b.skipRating.setOnClickListener { activity.showHistory() }
        b.submitRating.setOnClickListener {
            if (tripId != null) {
                prefs.edit()
                    .putInt("rating_$tripId", b.rating.rating.toInt().coerceIn(1, 5))
                    .putString("rating_feedback_$tripId", b.feedback.text.toString().trim())
                    .apply()
            }
            activity.showHistory()
        }
        if (tripId == null) b.root.post { if (isAdded) activity.showHistory() }
        return b.root
    }
}
