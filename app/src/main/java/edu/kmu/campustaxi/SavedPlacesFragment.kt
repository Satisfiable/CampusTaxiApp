package edu.kmu.campustaxi

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import edu.kmu.campustaxi.databinding.FragmentSavedPlacesBinding

class SavedPlacesFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentSavedPlacesBinding.inflate(inflater, container, false)
        val activity = requireActivity() as MainActivity
        b.back.setOnClickListener { activity.showHome() }
        b.campusPlace.setOnClickListener { activity.showDestination(selectedPickup = 0) }
        b.stationPlace.setOnClickListener { activity.showDestination(selectedDestination = 1) }
        return b.root
    }
}
