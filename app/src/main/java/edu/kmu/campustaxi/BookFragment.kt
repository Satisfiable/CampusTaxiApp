package edu.kmu.campustaxi

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.bottomsheet.BottomSheetDialog
import edu.kmu.campustaxi.databinding.FragmentBookBinding
import edu.kmu.campustaxi.databinding.SheetRideBinding
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class BookFragment : Fragment() {
    private val model: BookingModel by activityViewModels()
    private var binding: FragmentBookBinding? = null
    private val prefs by lazy { requireContext().getSharedPreferences("campus_ui", 0) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentBookBinding.inflate(inflater, container, false)
        binding = b
        val activity = requireActivity() as MainActivity
        b.back.setOnClickListener { activity.showRideSelection() }
        b.routeCard.setOnClickListener { activity.showDestination(fromDetails = true) }
        b.minus.setOnClickListener { changePassengers(-1) }
        b.plus.setOnClickListener { changePassengers(1) }
        b.ride.setOnClickListener { showRideSheet() }
        b.review.setOnClickListener {
            prefs.edit().putString("driver_note", b.note.text?.toString().orEmpty()).apply()
            activity.showReviewBooking()
        }
        b.dateRow.setOnClickListener { showDatePicker() }
        b.timeRow.setOnClickListener { showTimePicker() }
        b.payment.setOnClickListener { view ->
            PopupMenu(requireContext(), view).apply {
                paymentMethods.forEachIndexed { index, label ->
                    menu.add(0, index, index, label)
                }
                setOnMenuItemClickListener {
                    val label = it.title.toString()
                    prefs.paymentMethod = label
                    b.payment.text = "$label  ›"
                    true
                }
                show()
            }
        }
        b.note.setText(prefs.getString("driver_note", ""))
        listOf(b.quiet, b.bags, b.accessible).forEach { chip ->
            chip.isChecked = prefs.getBoolean("preference_${chip.id}", chip.id == R.id.quiet)
            chip.setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("preference_${chip.id}", checked).apply()
            }
        }
        renderSchedule()
        b.payment.text = "${prefs.paymentMethod}  ›"
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    val b = binding ?: return@collect
                    b.pickup.text = Catalog.places[state.draft.pickup].displayLabel()
                    b.destination.text = Catalog.places[state.draft.destination].displayLabel()
                    b.count.text = state.draft.passengers.toString()
                    b.ride.text = "Change ride · ${rides[state.draft.ride].label}  ›"
                    b.review.isEnabled = !state.busy
                    b.status.visibility = if (state.message == BookingErrors.ROUTE) View.VISIBLE else View.GONE
                    b.status.text = state.message
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.largeText.collect { enabled -> binding?.status?.textSize = if (enabled) 22f else 13f }
            }
        }
    }

    private fun changePassengers(delta: Int) {
        val current = model.state.value.draft
        model.change(current.copy(passengers = (current.passengers + delta).coerceIn(1, 4)))
    }

    private fun showRideSheet() {
        val sheet = SheetRideBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(requireContext())
        dialog.setContentView(sheet.root)
        val selected = model.state.value.draft.ride
        sheet.standard.text = "Standard   ·   KRW ${fare(rides[0].base, 1250).formatWon()}"
        sheet.large.text = "Large   ·   KRW ${fare(rides[1].base, 1250).formatWon()}"
        sheet.rideGroup.check(if (selected == 0) sheet.standard.id else sheet.large.id)
        sheet.confirmRide.setOnClickListener {
            val ride = if (sheet.rideGroup.checkedRadioButtonId == sheet.large.id) 1 else 0
            model.change(model.state.value.draft.copy(ride = ride))
            dialog.dismiss()
        }
        sheet.keepRide.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun showDatePicker() {
        val now = Calendar.getInstance()
        DatePickerDialog(requireContext(), { _, year, month, day ->
            val chosen = Calendar.getInstance().apply { set(year, month, day) }
            prefs.edit().putLong("pickup_date", chosen.timeInMillis).apply()
            renderSchedule()
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).apply {
            datePicker.minDate = now.timeInMillis - 1000
            show()
        }
    }

    private fun showTimePicker() {
        val now = Calendar.getInstance()
        TimePickerDialog(requireContext(), { _, hour, minute ->
            prefs.edit().putInt("pickup_hour", hour).putInt("pickup_minute", minute).apply()
            renderSchedule()
        }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), false).show()
    }

    private fun renderSchedule() {
        val b = binding ?: return
        val date = prefs.getLong("pickup_date", 0L)
        b.dateValue.text = if (date == 0L)
            "Today, ${SimpleDateFormat("d MMMM", Locale.US).format(Calendar.getInstance().time)}"
        else SimpleDateFormat("EEE, d MMM yyyy", Locale.US).format(date)
        val hour = prefs.getInt("pickup_hour", -1)
        val minute = prefs.getInt("pickup_minute", 0)
        b.timeValue.text = if (hour < 0)
            SimpleDateFormat("HH:mm", Locale.US).format(Calendar.getInstance().time)
        else String.format(Locale.US, "%02d:%02d", hour, minute)
    }

    override fun onPause() {
        binding?.let { prefs.edit().putString("driver_note", it.note.text?.toString().orEmpty()).apply() }
        super.onPause()
    }
    override fun onDestroyView() { binding = null; super.onDestroyView() }
}
