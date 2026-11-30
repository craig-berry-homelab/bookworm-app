package net.craigonline.bookworm

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import net.craigonline.bookworm.databinding.ActivityLoginBinding
import javax.net.ssl.SSLException

class LoginActivity : AppCompatActivity() {
    private lateinit var b: ActivityLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.server.setText(Api.server)
        b.username.setText(Api.username.orEmpty())
        b.error.text = intent.getStringExtra("error").orEmpty()
        b.signIn.setOnClickListener { signIn() }
        b.password.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_DONE || id == EditorInfo.IME_ACTION_GO) { signIn(); true } else false
        }
    }

    private fun signIn() {
        var server = b.server.text.toString().trim()
        if (server.isNotEmpty() && !server.startsWith("http://") && !server.startsWith("https://")) server = "https://$server"
        val user = b.username.text.toString().trim()
        val pass = b.password.text.toString()
        if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) {
            b.error.text = "Enter the server, username and password"
            return
        }
        b.error.text = ""
        b.busy.visibility = View.VISIBLE
        b.signIn.isEnabled = false
        lifecycleScope.launch {
            try {
                Api.login(server, user, pass)
                startActivity(Intent(this@LoginActivity, MainActivity::class.java))
                finish()
            } catch (e: AuthException) {
                b.error.text = e.message
            } catch (e: SSLException) {
                b.error.text = "TLS error: ${e.message}\nInstall the Homelab CA as a user certificate, or use the http:// address."
            } catch (e: Exception) {
                b.error.text = "Can't reach $server: ${e.message}"
            } finally {
                b.busy.visibility = View.INVISIBLE
                b.signIn.isEnabled = true
            }
        }
    }
}
