package edu.kmu.campustaxi
import edu.kmu.campustaxi.databinding.FragmentHistoryBinding
import edu.kmu.campustaxi.databinding.DialogReceiptBinding
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.google.gson.Gson
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
class HistoryFragment : Fragment() {
    private val model: BookingModel by activityViewModels()
    private val gson = Gson()
    override fun onCreateView(i: LayoutInflater,c: ViewGroup?,s: Bundle?): View {
        val b = FragmentHistoryBinding.inflate(i,c,false)
        val root=b.root
        val tabs=b.tabs
        val info=b.info
        val list=b.historyList
        list.layoutManager=LinearLayoutManager(requireContext())
        val adapter=HistoryAdapter { row -> receipt(row) };list.adapter=adapter
        var all=emptyList<HistoryRow>()
        fun update() {
            val visible=all.filter {
                (gson.fromJson(it.tripJson,Trip::class.java).status=="COMPLETED") == 
  (tabs.selectedTabPosition==0)
            }
            adapter.rows=visible;adapter.notifyDataSetChanged()
            info.text=if(visible.isEmpty()) {
                if (tabs.selectedTabPosition == 0) "No completed rides yet."
                else "No other rides yet."
            } else "${visible.size} ride${if (visible.size == 1) "" else "s"}"
        }
        tabs.addOnTabSelectedListener(object:TabLayout.OnTabSelectedListener {
            override fun onTabSelected(t:TabLayout.Tab?) { update() }
            override fun onTabUnselected(t:TabLayout.Tab?) {}
            override fun onTabReselected(t:TabLayout.Tab?) {}
        })
        collectRows={all=it;update()}
        return root
    }
    private var collectRows:((List<HistoryRow>)->Unit)?=null
    override fun onViewCreated(v:View,s:Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.history.collect { collectRows?.invoke(it) }
            }
        }
    }
    override fun onDestroyView(){collectRows=null;super.onDestroyView()}
    private fun receipt(row:HistoryRow) {
        val request=gson.fromJson(row.requestJson,Request::class.java)
        val trip=gson.fromJson(row.tripJson,Trip::class.java)
        val b=DialogReceiptBinding.inflate(layoutInflater)
        val completed=trip.status=="COMPLETED"
        b.title.text=if(completed) "Your receipt" else "Trip details"
        b.fare.text=if(completed) "${trip.fareWon} KRW" else trip.statusLabel()
        b.payment.text=if(completed) "Demo payment: ${if(row.paid) "Paid" else "Pending"}" else "No payment due"
        b.route.text="${displayPlace(request.pickup)}\n↓\n${displayPlace(request.destination)}"
        b.details.text="Ride: ${request.rideId.replaceFirstChar { it.uppercase() }}\n${DateFormat.getDateTimeInstance().format(Date(row.savedAt))}\nReference: ${row.id.take(8)}"
        val prefs = requireContext().getSharedPreferences("campus_ui", 0)
        val rating = prefs.getInt("rating_${row.id}", 0)
        if (rating > 0) {
            val feedback = prefs.getString("rating_feedback_${row.id}", "").orEmpty()
            b.details.append("\nYour rating: $rating/5")
            if (feedback.isNotBlank()) b.details.append("\n$feedback")
        }
        val dialog=MaterialAlertDialogBuilder(requireContext()).setView(b.root).create()
        b.paid.visibility=if(completed&&!row.paid) View.VISIBLE else View.GONE
        b.failed.visibility=b.paid.visibility
        b.paid.setOnClickListener { model.pay(row,false);dialog.dismiss() }
        b.failed.setOnClickListener {
            model.pay(row,true)
            dialog.dismiss()
            Toast.makeText(requireContext(),BookingErrors.PAYMENT,Toast.LENGTH_LONG).show()
        }
        b.close.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }
}
private fun Trip.statusLabel() = when (status) {
    "NO_DRIVERS" -> "No drivers available"
    else -> status.lowercase().replace('_',' ').replaceFirstChar { it.uppercase() }
}

class HistoryAdapter(private val open:(HistoryRow)->Unit):RecyclerView.Adapter<HistoryAdapter.Holder>() {
    var rows=emptyList<HistoryRow>()
    class Holder(val text:TextView):RecyclerView.ViewHolder(text)
    override fun onCreateViewHolder(parent:ViewGroup,type:Int)=Holder(
        LayoutInflater.from(parent.context).inflate(R.layout.item_history,parent,false) as TextView
    )
    override fun getItemCount()=rows.size
    override fun onBindViewHolder(h:Holder,pos:Int) {
        val row=rows[pos];val trip=Gson().fromJson(row.tripJson,Trip::class.java)
        val request=Gson().fromJson(row.requestJson,Request::class.java)
        val outcome=trip.statusLabel()
        h.text.text="${displayPlace(request.pickup)} → ${displayPlace(request.destination)}\n$outcome · ${DateFormat.getDateInstance().format(Date(row.savedAt))}"
        h.text.setOnClickListener { open(row) }
    }
}
