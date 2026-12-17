package edu.kmu.campustaxi
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.core.view.WindowCompat
import android.view.View
import android.widget.TextView
import com.google.firebase.auth.FirebaseAuth
import edu.kmu.campustaxi.databinding.ActivityMainBinding
class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var listener: FirebaseAuth.AuthStateListener? = null
    private val services get() = application as TaxiApp
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (services.configError != null || services.auth.currentUser == null) { signOutScreen(); return 
  }
        val owner = services.auth.currentUser!!.uid
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root); binding.mainColumn.systemPadding()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        binding.toolbar.visibility = View.GONE
        binding.toolbar.title = "Campus Taxi"
        binding.toolbar.setNavigationIcon(android.R.drawable.ic_menu_sort_by_size)
        binding.toolbar.navigationContentDescription = "Open menu"
        binding.toolbar.setNavigationOnClickListener { binding.drawer.openDrawer(Gravity.START) }
        binding.nav.setOnItemSelectedListener {
            if (it.itemId == R.id.nav_book) binding.drawerMenu.setCheckedItem(R.id.drawer_book)
            else binding.drawerMenu.checkedItem?.isChecked = false
            show(when (it.itemId) { R.id.nav_history -> HistoryFragment(); R.id.nav_account -> 
  AccountFragment(); else -> HomeFragment() })
            true
        }
        binding.nav.setOnItemReselectedListener {
            if (it.itemId == R.id.nav_book) showHome()
        }
        binding.drawerMenu.setNavigationItemSelectedListener {
            binding.drawer.closeDrawers()
            binding.drawerMenu.setCheckedItem(it.itemId)
            when (it.itemId) {
                R.id.drawer_book -> showHome()
                R.id.drawer_saved_places -> showSavedPlaces()
                R.id.drawer_payment -> showPaymentMethods()
                R.id.drawer_help -> showHelpSupport()
                R.id.drawer_settings -> showSettings()
            }
            true
        }
        binding.drawerMenu.setCheckedItem(R.id.drawer_book)
        val header = binding.drawerMenu.getHeaderView(0)
        val user = services.auth.currentUser
        val name = user?.displayName?.takeIf { it.isNotBlank() }
            ?: user?.email?.substringBefore('@')?.takeIf { it.isNotBlank() }
            ?: "Campus Rider"
        header.findViewById<TextView>(R.id.drawerName).text = name
        header.findViewById<TextView>(R.id.drawerEmail).text = user?.email.orEmpty()
        header.findViewById<TextView>(R.id.drawerAvatar).text = name.split(' ')
            .filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
        binding.drawerSignOut.setOnClickListener {
            binding.drawer.closeDrawers()
            services.auth.signOut()
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.drawer.isDrawerOpen(Gravity.START)) binding.drawer.closeDrawers()
                else if (supportFragmentManager.findFragmentById(R.id.content) is ReviewBookingFragment) showBookingForm()
                else if (supportFragmentManager.findFragmentById(R.id.content) is RequestingRideFragment) showReviewBooking()
                else if (supportFragmentManager.findFragmentById(R.id.content) is BookFragment) showRideSelection()
                else if (supportFragmentManager.findFragmentById(R.id.content) is RideSelectionFragment) showDestination()
                else if (supportFragmentManager.findFragmentById(R.id.content) is ReceiptFragment) showHistory()
                else if (supportFragmentManager.findFragmentById(R.id.content) is RatingFragment) showReceipt()
                else if (supportFragmentManager.findFragmentById(R.id.content) is JourneyFragment) showHome()
                else if (supportFragmentManager.findFragmentById(R.id.content) is SavedPlacesFragment ||
                    supportFragmentManager.findFragmentById(R.id.content) is HelpSupportFragment) showHome()
                else if (supportFragmentManager.findFragmentById(R.id.content) is DestinationFragment ||
                    supportFragmentManager.findFragmentById(R.id.content) is ActiveTripFragment ||
                    supportFragmentManager.findFragmentById(R.id.content) is OpenMapFragment) showHome()
                else if (binding.nav.selectedItemId != R.id.nav_book) binding.nav.selectedItemId = 
  R.id.nav_book
                else finish()
            }
        })
        if (savedInstanceState == null) show(HomeFragment())
        else binding.nav.visibility = if (supportFragmentManager.findFragmentById(R.id.content)
            is RequestingRideFragment) View.GONE else View.VISIBLE
        listener = FirebaseAuth.AuthStateListener {
            if (it.currentUser?.uid != owner) signOutScreen()
        }.also { services.auth.addAuthStateListener(it) }
    }
    private fun show(fragment: Fragment) {
        binding.nav.visibility = if (fragment is RequestingRideFragment) View.GONE else View.VISIBLE
        supportFragmentManager.beginTransaction().replace(R.id.content, fragment).commit()
    }
    fun showBookingForm() = show(BookFragment())
    fun showDestination(fromDetails: Boolean = false, selectedPickup: Int? = null,
        selectedDestination: Int? = null) {
        binding.drawerMenu.setCheckedItem(R.id.drawer_book)
        show(DestinationFragment().apply {
        arguments = Bundle().apply {
            putBoolean("fromDetails", fromDetails)
            selectedPickup?.let { putInt("selectedPickup", it) }
            selectedDestination?.let { putInt("selectedDestination", it) }
        }
        })
    }
    fun showRideSelection() = show(RideSelectionFragment())
    fun showReviewBooking() = show(ReviewBookingFragment())
    fun showRequestingRide() = show(RequestingRideFragment())
    fun showActiveRide() = show(ActiveTripFragment())
    fun showJourney() = show(JourneyFragment())
    fun showReceipt() = show(ReceiptFragment())
    fun showRating() = show(RatingFragment())
    fun showHistory() {
        binding.nav.menu.findItem(R.id.nav_history).isChecked = true
        binding.drawerMenu.checkedItem?.isChecked = false
        show(HistoryFragment())
    }
    fun showOpenMap() = show(OpenMapFragment())
    fun showSavedPlaces() {
        binding.nav.menu.findItem(R.id.nav_book).isChecked = true
        binding.drawerMenu.setCheckedItem(R.id.drawer_saved_places)
        show(SavedPlacesFragment())
    }
    fun showHelpSupport() {
        binding.nav.menu.findItem(R.id.nav_book).isChecked = true
        binding.drawerMenu.setCheckedItem(R.id.drawer_help)
        show(HelpSupportFragment())
    }
    fun showSettings() {
        binding.nav.menu.findItem(R.id.nav_account).isChecked = true
        binding.drawerMenu.setCheckedItem(R.id.drawer_settings)
        show(AccountFragment().apply {
            arguments = Bundle().apply { putBoolean("showSettings", true); putBoolean("fromDrawer", true) }
        })
    }
    fun showPaymentMethods() {
        binding.nav.menu.findItem(R.id.nav_account).isChecked = true
        binding.drawerMenu.setCheckedItem(R.id.drawer_payment)
        show(AccountFragment().apply {
            arguments = Bundle().apply { putBoolean("showPayment", true); putBoolean("fromDrawer", true) }
        })
    }
    fun showHome() {
        binding.nav.menu.findItem(R.id.nav_book).isChecked = true
        binding.drawerMenu.setCheckedItem(R.id.drawer_book)
        show(HomeFragment())
    }
    fun openDrawer() = binding.drawer.openDrawer(Gravity.START)
    private fun signOutScreen() {
        startActivity(Intent(this, AuthActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or 
  Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }
    override fun onDestroy() {

        listener?.let { services.auth.removeAuthStateListener(it) }
        super.onDestroy()
    }
}
