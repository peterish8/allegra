package com.peterish8.luvlyrics.account

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.told
import com.peterish8.luvlyrics.data.Identity
import com.peterish8.luvlyrics.data.answer
import com.peterish8.luvlyrics.data.body
import com.peterish8.luvlyrics.data.http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The same Allegra account as the website and LuvLyrics: Google through Convex Auth, spoken over plain HTTP.
 * Google comes back to a one-use address on this phone (http://127.0.0.1:<port>/allegra-auth), which the
 * server already allows (convex/authRedirect.ts), so nothing there had to change and LuvLyrics keeps its own link.
 */
class Account(private val context: Context) : Identity {
    private val box = context.getSharedPreferences("account", Context.MODE_PRIVATE); private val lock = Mutex()
    private var opened = false; private var jwt: String? = null; private var refresh: String? = null
    /** The passes are unlocked the first time something needs them. */
    private suspend fun unlock() { if (!opened) lock.withLock { if (!opened) { withContext(Dispatchers.IO) { jwt = open("jwt"); refresh = open("refresh") }; opened = true } } }
    val signedIn get() = owner.isNotEmpty()
    var name by mutableStateOf(box.getString("name", null)); private set
    var busy by mutableStateOf(false); private set
    var problem by mutableStateOf<String?>(null); private set

    /** A pass that is still good, or null for a guest. */
    override suspend fun token(fresh: Boolean): String? {
        unlock(); val seen = jwt; if (refresh == null) return null
        if (!fresh && seen != null && expires(seen) > System.currentTimeMillis() + 60_000) return seen
        return lock.withLock {
            // Someone else renewed it while we waited; a refresh token works once.
            jwt?.let { if (it != seen && expires(it) > System.currentTimeMillis() + 60_000) return@withLock it }
            val r = refresh ?: return@withLock null
            val out = convex("auth:signIn", JSONObject().put("refreshToken", r)); val tokens = out?.optJSONObject("tokens")
            if (tokens == null) { forget(); null } else { keep(tokens); jwt }
        }
    }

    suspend fun signIn() {
        if (busy) return; busy = true; problem = null
        try {
            val door = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
            door.use {
                it.soTimeout = 1000
                val start = convex("auth:signIn", JSONObject().put("provider", "google").put("params", JSONObject().put("redirectTo", "http://127.0.0.1:${it.localPort}/allegra-auth"))) ?: throw ApiProblem(0, "Google sign-in is not answering. Try again.")
                val url = start.text("redirect") ?: throw ApiProblem(0, "Google sign-in is not answering. Try again."); val verifier = start.optString("verifier")
                CustomTabsIntent.Builder().setShowTitle(true).build().apply { intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) }.launchUrl(context, Uri.parse(url))
                val code = withTimeoutOrNull(300_000) { runInterruptible(Dispatchers.IO) { wait(it) } } ?: throw ApiProblem(0, "Sign-in was not finished.")
                val tokens = convex("auth:signIn", JSONObject().put("params", JSONObject().put("code", code)).put("verifier", verifier))?.optJSONObject("tokens") ?: throw ApiProblem(0, "Sign-in did not finish. Try again.")
                lock.withLock { keep(tokens) }
            }
            // Asked for on the page before this could start.
            val (code, text) = http.answer(Request.Builder().url("${BuildConfig.API_URL}/api/me/consent").header("Authorization", "Bearer $jwt").post(JSONObject().put("policyVersion", POLICY).body()).build())
            if (code in 200..299) JSONObject(text).optJSONObject("data")?.let { d -> name = d.text("displayName") ?: d.text("email"); box.edit().putString("name", name).apply() }
        } catch (e: CancellationException) { throw e } catch (e: ApiProblem) { problem = e.text } catch (e: Exception) { problem = "Sign-in could not open. Try again." } finally { busy = false }
    }
    /**
     * Revokes the server session with a valid pass (refreshed first when the old one has expired), then forgets this phone's
     * passes. Offline, the refresh pass is kept sealed as a pending revocation: [retryRevocation] uses it for that one purpose.
     */
    suspend fun signOut() {
        unlock(); val r = refresh
        val pass = if (r == null) null else runCatching { token() }.getOrNull()
        val revoked = pass != null && runCatching { convex("auth:signOut", JSONObject(), pass) }.isSuccess
        lock.withLock { forget() }
        if (r != null && !revoked) lock.withLock { seal(PENDING, r) }
    }
    /** Sends a revocation that was left pending when the phone was offline at sign-out. Safe to call at any time. */
    suspend fun retryRevocation() {
        val pending = open(PENDING) ?: return
        val answer = runCatching { convex("auth:signIn", JSONObject().put("refreshToken", pending)) }.getOrElse { return }
        // Refused: that session is already over, so there is nothing left to revoke.
        val tokens = answer?.optJSONObject("tokens") ?: return lock.withLock { box.edit().remove(PENDING).apply() }
        lock.withLock { seal(PENDING, tokens.getString("refreshToken")) }
        val pass = tokens.getString("token")
        if (runCatching { convex("auth:signOut", JSONObject(), pass) }.isSuccess) lock.withLock { box.edit().remove(PENDING).apply() }
    }
    /** The Allegra user id (the JWT subject before '|'), or null for a guest or a signed-out phone. */
    /** Read from a plain note, so the first screen never waits for the phone's key store. It names an account and opens nothing. */
    override var owner by mutableStateOf(box.getString("owner", "").orEmpty()); private set
    val userId: String? get() = jwt?.let { t -> runCatching { JSONObject(String(Base64.decode(t.split('.')[1], Base64.URL_SAFE))).getString("sub").substringBefore('|') }.getOrNull() }

    /** Waits for Google's answer, says "done" in the browser and brings the app back. */
    private fun wait(door: ServerSocket): String {
        while (true) {
            if (Thread.interrupted()) throw InterruptedException()
            val s = try { door.accept() } catch (_: SocketTimeoutException) { continue }
            s.use {
                it.soTimeout = 4000
                val line = runCatching { it.getInputStream().bufferedReader().readLine() }.getOrNull().orEmpty(); val path = line.split(' ').getOrNull(1).orEmpty()
                val code = if (path.startsWith("/allegra-auth?")) Uri.parse("http://127.0.0.1$path").getQueryParameter("code") else null
                val page = if (code != null) "<!doctype html><meta name=viewport content='width=device-width'><meta http-equiv=refresh content='0;url=${BuildConfig.LINK_SCHEME}://back'><body style='background:#07080A;color:#F4F4F5;font:18px sans-serif;display:grid;place-items:center;height:90vh'><a style='color:#fff' href='${BuildConfig.LINK_SCHEME}://back'>You are signed in. Go back to your music</a>" else ""
                runCatching { it.getOutputStream().write("HTTP/1.1 ${if (code != null) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Length: ${page.toByteArray().size}\r\nConnection: close\r\n\r\n$page".toByteArray()) }
                if (code != null) return code
            }
        }
    }

    /** Null when Convex says no; throws when it cannot be reached, so being offline never signs anyone out. */
    private suspend fun convex(path: String, args: JSONObject, token: String? = null): JSONObject? {
        val (code, text) = http.answer(Request.Builder().url("${BuildConfig.CONVEX_URL}/api/action").apply { if (token != null) header("Authorization", "Bearer $token") }.post(JSONObject().put("path", path).put("args", args).put("format", "json").body()).build())
        val o = runCatching { JSONObject(text) }.getOrNull(); if (code >= 500 && o == null || code == 429) throw ApiProblem(code, told(code, o))
        return if (o?.optString("status") == "success") o.optJSONObject("value") else null
    }
    private fun keep(t: JSONObject) { jwt = t.getString("token"); refresh = t.getString("refreshToken"); opened = true; seal("jwt", jwt!!); seal("refresh", refresh!!); userId?.let { owner = it; box.edit().putString("owner", it).apply() } }
    private fun forget() { jwt = null; refresh = null; name = null; owner = ""; box.edit().clear().apply() }
    private fun expires(t: String) = runCatching { JSONObject(String(Base64.decode(t.split('.')[1], Base64.URL_SAFE))).getLong("exp") * 1000 }.getOrDefault(0L)

    /* The passes are kept locked with a key that never leaves the phone's secure hardware. */
    private fun key(): SecretKey { val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey("account", null) as? SecretKey ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder("account", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()) }.generateKey() }
    private fun seal(k: String, v: String) { val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }; box.edit().putString(k, Base64.encodeToString(c.iv + c.doFinal(v.toByteArray()), Base64.NO_WRAP)).apply() }
    private fun open(k: String): String? = runCatching { val b = Base64.decode(box.getString(k, null) ?: return null, Base64.NO_WRAP)
        String(Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }.doFinal(b, 12, b.size - 12)) }.getOrNull()

    /** packages/shared/legal.ts in Allegra: move it on when that moves on. */
    companion object { const val POLICY = "2026-10-05"; private const val PENDING = "pending" }
}
