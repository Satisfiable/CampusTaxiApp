package edu.kmu.campustaxi

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ArrayAdapter
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import edu.kmu.campustaxi.databinding.FragmentAccountBinding
import edu.kmu.campustaxi.databinding.FragmentPaymentBinding
import edu.kmu.campustaxi.databinding.FragmentSettingsBinding
import kotlinx.coroutines.launch

class AccountFragment : Fragment() {
    private val model: BookingModel by activityViewModels()
    private var host: FrameLayout? = null
    private var page = "account"
    private var settings: FragmentSettingsBinding? = null
    private var back: OnBackPressedCallback? = null
    private var paymentBackToSettings = true
    private val fromDrawer get() = arguments?.getBoolean("fromDrawer") == true

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val frame = FrameLayout(requireContext())
        host = frame
        when {
            arguments?.getBoolean("showPayment") == true -> showPayment(backToSettings = false)
            arguments?.getBoolean("showSettings") == true -> showSettings()
            else -> showAccount()
        }
        return frame
    }

    private fun showAccount() {
        val frame = host ?: return
        page = "account"
        settings = null
        back?.isEnabled = false
        val b = FragmentAccountBinding.inflate(layoutInflater, frame, false)
        val app = requireActivity().application as TaxiApp
        b.email.text = app.auth.currentUser?.email ?: "Signed out"
        b.uid.text = "Account ID: ${model.uid.take(8)} · tap to copy"
        b.uid.setOnClickListener {
            val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Account ID", model.uid))
            Toast.makeText(requireContext(), "Account ID copied", Toast.LENGTH_SHORT).show()
        }
        b.settings.setOnClickListener { showSettings() }
        frame.removeAllViews()
        frame.addView(b.root)
    }

    private fun showSettings() {
        val frame = host ?: return
        page = "settings"
        back?.isEnabled = true
        val b = FragmentSettingsBinding.inflate(layoutInflater, frame, false)
        settings = b
        if (fromDrawer) b.back.text = "‹  Ride home"
        b.back.setOnClickListener {
            if (fromDrawer) (requireActivity() as MainActivity).showHome() else showAccount()
        }
        // These demo controls store preferences on this device.
        val preferences = model.preferences
        b.rideNotifications.isChecked = preferences.getBoolean("ride_notifications", b.rideNotifications.isChecked)
        b.rideNotifications.setOnCheckedChangeListener { _, enabled ->
            preferences.edit().putBoolean("ride_notifications", enabled).apply()
        }
        fun radiusLabel(km: Float) = getString(R.string.search_radius_km, km.toInt())
        b.searchRadius.setLabelFormatter { radiusLabel(it) }
        b.searchRadius.value = preferences.getInt("search_radius_km", b.searchRadius.value.toInt())
            .coerceIn(b.searchRadius.valueFrom.toInt(), b.searchRadius.valueTo.toInt()).toFloat()
        b.searchRadiusValue.text = radiusLabel(b.searchRadius.value)
        b.searchRadius.addOnChangeListener { _, km, fromUser ->
            b.searchRadiusValue.text = radiusLabel(km)
            if (fromUser) preferences.edit().putInt("search_radius_km", km.toInt()).apply()
        }
        b.largeText.isChecked = model.largeText.value
        b.sample.textSize = if (b.largeText.isChecked) 22f else 16f
        b.largeText.setOnClickListener { model.large(b.largeText.isChecked) }
        b.paymentPreference.setOnClickListener { showPayment() }
        b.signOut.setOnClickListener {
            (requireActivity().application as TaxiApp).auth.signOut()
        }
        frame.removeAllViews()
        frame.addView(b.root)
    }

    private fun showPayment(backToSettings: Boolean = true) {
        val frame = host ?: return
        page = "payment"
        paymentBackToSettings = backToSettings
        back?.isEnabled = true
        settings = null
        val b = FragmentPaymentBinding.inflate(layoutInflater, frame, false)
        if (!backToSettings) b.back.text = "‹  Ride home"
        b.back.setOnClickListener {
            if (paymentBackToSettings) showSettings() else (requireActivity() as MainActivity).showHome()
        }
        val preferences = model.preferences
        b.method.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, paymentMethods))
        b.method.setText(preferences.paymentMethod, false)
        b.save.setOnClickListener {
            preferences.paymentMethod = b.method.text.toString()
            if (paymentBackToSettings) showSettings()
            else (requireActivity() as MainActivity).showHome()
        }
        frame.removeAllViews()
        frame.addView(b.root)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        back = object : OnBackPressedCallback(page != "account") {
            override fun handleOnBackPressed() {
                if (page == "payment") {
                    if (paymentBackToSettings) showSettings() else (requireActivity() as MainActivity).showHome()
                } else if (fromDrawer) (requireActivity() as MainActivity).showHome()
                else showAccount()
            }
        }.also { requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, it) }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.largeText.collect { on ->
                    settings?.let {
                        if (it.largeText.isChecked != on) it.largeText.isChecked = on
                        it.sample.textSize = if (on) 22f else 16f
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        settings = null
        back = null
        host = null
        super.onDestroyView()
    }
}
