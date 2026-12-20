package edu.kmu.campustaxi

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import android.util.Patterns
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.UserProfileChangeRequest
import edu.kmu.campustaxi.databinding.ActivityAuthBinding
import edu.kmu.campustaxi.databinding.ActivityRegisterBinding
import edu.kmu.campustaxi.databinding.ActivityResetBinding
import edu.kmu.campustaxi.databinding.ActivityWelcomeBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class AuthActivity : AppCompatActivity() {
    private val services get() = application as TaxiApp
    private var screen = "welcome"
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (screen) {
                    "reset" -> signIn()
                    "signIn", "register" -> welcome()
                    else -> finish()
                }
            }
        })
        if (services.configError == null && services.auth.currentUser != null) enter()
        else welcome()
    }

    private fun enter() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun welcome() {
        screen = "welcome"
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        val b = ActivityWelcomeBinding.inflate(layoutInflater)
        b.signIn.setOnClickListener { signIn() }
        b.register.setOnClickListener { register() }
        b.configError.text = services.configError.orEmpty()
        setContentView(b.root)
        b.root.systemPadding()
    }

    private fun signIn() {
        screen = "signIn"
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        val b = ActivityAuthBinding.inflate(layoutInflater)
        b.welcome.setOnClickListener { if (!busy) welcome() }
        b.switchForm.setOnClickListener { if (!busy) register() }
        b.reset.setOnClickListener { if (!busy) reset(b.email.text.toString()) }
        val email = Field(b.emailBox, b.email)
        val password = Field(b.passwordBox, b.password)
        b.submit.setOnClickListener {
            submitCredentials(email, password, null, null, b.authStatus, b.submit, false)
        }
        setContentView(b.root)
        b.root.systemPadding()
    }

    private fun register() {
        screen = "register"
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        val b = ActivityRegisterBinding.inflate(layoutInflater)
        b.welcome.setOnClickListener { if (!busy) welcome() }
        b.switchForm.setOnClickListener { if (!busy) signIn() }
        val name = Field(b.fullNameBox, b.fullName)
        val email = Field(b.emailBox, b.email)
        val password = Field(b.passwordBox, b.password)
        val confirmation = Field(b.confirmationBox, b.confirmation)
        b.submit.setOnClickListener {
            submitCredentials(email, password, confirmation, name, b.authStatus, b.submit, true)
        }
        setContentView(b.root)
        b.root.systemPadding()
    }

    private fun submitCredentials(
        email: Field, password: Field, confirmation: Field?, name: Field?,
        status: TextView, submit: MaterialButton, create: Boolean
    ) {
        if (busy) return
        listOfNotNull(email.box, password.box, confirmation?.box, name?.box).forEach { it.error = null }
        if (!create) {
            status.isVisible = false
            status.setTextColor(getColor(R.color.campus_muted))
            status.text = null
        }
        val address = email.edit.text.toString().trim()
        val secret = password.edit.text.toString()
        val displayName = name?.edit?.text.toString().trim()
        when {
            name != null && displayName.isBlank() -> name.box.error = "Enter your name"
            !Patterns.EMAIL_ADDRESS.matcher(address).matches() -> email.box.error = "Enter a valid email"
            secret.isEmpty() -> password.box.error = "Enter your password"
            create && secret.length < 8 -> password.box.error = "At least 8 characters"
            create && secret != confirmation?.edit?.text.toString() ->
                confirmation?.box?.error = "Passwords don’t match"
            services.configError != null -> {
                if (!create) status.setTextColor(getColor(R.color.campus_error))
                status.text = services.configError
                status.isVisible = true
            }
            else -> lifecycleScope.launch {
                busy = true
                submit.isEnabled = false
                status.text = "Please wait..."
                status.isVisible = true
                try {
                    if (create) {
                        val user = services.auth.createUserWithEmailAndPassword(address, secret).await().user
                        if (user != null) {
                            val update = UserProfileChangeRequest.Builder()
                                .setDisplayName(displayName).build()
                            try { user.updateProfile(update).await() }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { /* Account still exists without a display name. */ }
                        }
                    } else services.auth.signInWithEmailAndPassword(address, secret).await()
                    enter()
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (e: Exception) {
                    if (!create) status.setTextColor(getColor(R.color.campus_error))
                    status.text = when {
                        e is FirebaseNetworkException -> "Check your connection."
                        create -> "Couldn’t create account. Try again."
                        e is FirebaseAuthInvalidCredentialsException -> "Check your email and password."
                        else -> "Sign-in failed. Try again."
                    }
                } finally {
                    busy = false
                    submit.isEnabled = true
                }
            }
        }
    }

    private fun reset(initialEmail: String = "") {
        screen = "reset"
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        val b = ActivityResetBinding.inflate(layoutInflater)
        b.email.setText(initialEmail)
        b.back.setOnClickListener { if (!busy) signIn() }
        b.submit.setOnClickListener {
            if (busy) return@setOnClickListener
            b.emailBox.error = null
            val address = b.email.text.toString().trim()
            when {
                !Patterns.EMAIL_ADDRESS.matcher(address).matches() -> b.emailBox.error = "Enter a valid email"
                services.configError != null -> b.resetStatus.text = services.configError
                else -> lifecycleScope.launch {
                    busy = true
                    b.submit.isEnabled = false
                    b.resetStatus.text = "Please wait..."
                    try { services.auth.sendPasswordResetEmail(address).await() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { /* Use neutral feedback for unknown addresses. */ }
                    finally {
                        b.resetStatus.text = "Check your inbox for a reset link."
                        busy = false
                        b.submit.isEnabled = true
                    }
                }
            }
        }
        setContentView(b.root)
        b.root.systemPadding()
    }
}
