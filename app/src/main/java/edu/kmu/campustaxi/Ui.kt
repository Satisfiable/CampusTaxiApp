package edu.kmu.campustaxi
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
fun View.systemPadding() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or 
  WindowInsetsCompat.Type.ime())
        view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        insets
    }
    ViewCompat.requestApplyInsets(this)
}
data class Field(val box: TextInputLayout, val edit: TextInputEditText)

fun Place.displayLabel(): String = when (id) {
    "campus" -> "Seongseo campus"
    "station" -> "Keimyung Univ. Station"
    else -> label
}

fun displayPlace(label: String): String =
    Catalog.places.firstOrNull { it.label == label }?.displayLabel() ?: label

fun Long.formatWon(): String = java.text.NumberFormat.getNumberInstance(java.util.Locale.US).format(this)
