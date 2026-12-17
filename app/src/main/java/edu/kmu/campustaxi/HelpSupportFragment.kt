package edu.kmu.campustaxi

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import edu.kmu.campustaxi.databinding.FragmentHelpSupportBinding

class HelpSupportFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentHelpSupportBinding.inflate(inflater, container, false)
        val activity = requireActivity() as MainActivity
        b.back.setOnClickListener { activity.showHome() }
        b.paymentMethods.setOnClickListener { activity.showPaymentMethods() }
        return b.root
    }
}
