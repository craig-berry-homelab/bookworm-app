package net.craigonline.bookworm

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class AuthException(message: String) : IOException(message)

/**
 * Talks to the AuralArchive web app's JSON endpoints. AuralArchive uses Flask-Login cookie
 * sessions, so the app signs in through /auth/login like the browser does, keeps the cookies,
 * and signs in again with the saved credentials when the session runs out.
 */
object Api {
    const val DEFAULT_SERVER = "https://auralarchive.home.arpa"

    private lateinit var prefs: SharedPreferences
    private lateinit var cacheDir: File
    lateinit var client: OkHttpClient
        private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences("api", Context.MODE_PRIVATE)
        cacheDir = File(context.filesDir, "cache").apply { mkdirs() }
        client = OkHttpClient.Builder()
            .cookieJar(Jar)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()
    }

    var server: String
        get() = prefs.getString("server", DEFAULT_SERVER) ?: DEFAULT_SERVER
        set(v) = prefs.edit().putString("server", v.trim().trimEnd('/')).apply()
    val username: String? get() = prefs.getString("username", null)
    private val password: String? get() = prefs.getString("password", null)
    val signedIn: Boolean get() = username != null && password != null

    fun signOut() {
        prefs.edit().remove("password").remove("cookies").apply()
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    /** Absolute URL for a server-relative path (cover images are often "/cache/images/..."). */
    fun abs(path: String?): String? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        return server + (if (path.startsWith("/")) path else "/$path")
    }

    fun webUrl(path: String) = server + path

    /** Signs in; throws AuthException with the server's reason when refused. */
    suspend fun login(server: String, user: String, pass: String) = withContext(Dispatchers.IO) {
        val base = server.trim().trimEnd('/')
        val url = "$base/auth/login".toHttpUrlOrNull() ?: throw AuthException("Invalid server URL")
        val noRedirect = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
        val body = FormBody.Builder().add("username", user).add("password", pass).add("remember", "on").build()
        noRedirect.newCall(Request.Builder().url(url).post(body).build()).execute().use { r ->
            val location = r.header("Location") ?: ""
            when {
                r.isRedirect && "/auth/setup" in location -> throw AuthException("AuralArchive has no users yet — finish setup in the browser")
                r.isRedirect && "/auth/login" !in location -> Unit
                r.code == 429 -> throw AuthException("Too many failed attempts — try again later")
                r.isRedirect -> throw AuthException("Login refused")
                else -> {
                    val html = r.body?.string() ?: ""
                    val msg = Regex("Invalid username or password|Please provide both username and password|Too many failed attempts[^<]*")
                        .find(html)?.value
                    throw AuthException(msg ?: "Login failed (HTTP ${r.code}) — is this an AuralArchive server?")
                }
            }
        }
        prefs.edit().putString("server", base).putString("username", user).putString("password", pass).apply()
    }

    private fun relogin(): Boolean {
        val u = username ?: return false
        val p = password ?: return false
        return try {
            kotlinx.coroutines.runBlocking { login(server, u, p) }
            true
        } catch (e: AuthException) {
            prefs.edit().remove("password").apply()
            false
        }
    }

    private fun fetch(path: String): String {
        val req = Request.Builder().url(server + path)
            .header("Accept", "application/json")
            // Makes AuralArchive answer 401 JSON instead of redirecting to the login page
            .header("Sec-Fetch-Mode", "cors")
            .build()
        client.newCall(req).execute().use { r ->
            if (r.code == 401) throw AuthException("Signed out")
            val text = r.body?.string() ?: ""
            if (!r.isSuccessful) {
                val msg = runCatching { JSONObject(text).optString("error") }.getOrNull()
                throw IOException(if (msg.isNullOrBlank()) "HTTP ${r.code}" else msg)
            }
            return text
        }
    }

    /** GET a JSON endpoint, signing in again once if the session expired. */
    suspend fun get(path: String): JSONObject = withContext(Dispatchers.IO) {
        val text = try {
            fetch(path)
        } catch (e: AuthException) {
            if (!relogin()) throw AuthException("Please sign in again")
            fetch(path)
        }
        JSONObject(text)
    }

    /** Like [get] but remembers the answer on disk so lists show instantly next launch. */
    suspend fun getCached(path: String, key: String): JSONObject {
        val obj = get(path)
        withContext(Dispatchers.IO) { runCatching { File(cacheDir, "$key.json").writeText(obj.toString()) } }
        return obj
    }

    suspend fun cached(key: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching { JSONObject(File(cacheDir, "$key.json").readText()) }.getOrNull()
    }

    fun enc(segment: String): String = Uri.encode(segment)

    /** Cookies persisted in prefs (session + 30-day remember_token). */
    private object Jar : CookieJar {
        private val cookies = mutableMapOf<String, Cookie>()
        private var loaded = false

        private fun key(c: Cookie) = "${c.name}|${c.domain}|${c.path}"

        @Synchronized
        private fun load() {
            if (loaded) return
            loaded = true
            val arr = runCatching { JSONArray(prefs.getString("cookies", "[]")) }.getOrNull() ?: return
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val url = o.optString("url").toHttpUrlOrNull() ?: continue
                Cookie.parse(url, o.optString("header"))?.let { cookies[key(it)] = it }
            }
        }

        @Synchronized
        private fun save() {
            val arr = JSONArray()
            cookies.values.forEach { c ->
                val scheme = if (c.secure) "https" else "http"
                // Session cookies have no expiry; keep them anyway (Flask's session is what matters)
                arr.put(JSONObject().put("url", "$scheme://${c.domain}${c.path}").put("header", c.toString()))
            }
            prefs.edit().putString("cookies", arr.toString()).apply()
        }

        @Synchronized
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            load()
            cookies.forEach { c ->
                if (c.expiresAt < System.currentTimeMillis()) this.cookies.remove(key(c)) else this.cookies[key(c)] = c
            }
            save()
        }

        @Synchronized
        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            load()
            if (prefs.getString("cookies", null) == null) cookies.clear()
            val now = System.currentTimeMillis()
            cookies.values.removeAll { it.persistent && it.expiresAt < now }
            return cookies.values.filter { it.matches(url) }
        }
    }
}
