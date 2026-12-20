package com.teamrelay.android

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import androidx.compose.runtime.staticCompositionLocalOf
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType

val LocalHttp = staticCompositionLocalOf<OkHttpClient> { error("Missing HTTP client") }
val isDemo = BuildConfig.API_BASE_URL.isEmpty()
internal val wire = Json { ignoreUnknownKeys = true; encodeDefaults = true }

class RelayError(val reason: String, val expired: Boolean = false) : IOException(reason)

/** A session belongs to one server. Access tokens never go into saved UI state. */
private class Session(context: Context, private val base: String) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val alias = "relay.session"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun clear() { check(prefs.edit().clear().commit()) }
    fun write(token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(base.toByteArray())
        val sealed = cipher.iv + cipher.doFinal(token.toByteArray())
        check(prefs.edit().putString("token", Base64.encodeToString(sealed, Base64.NO_WRAP)).commit())
    }
    fun read(): String? {
        val encoded = prefs.getString("token", null) ?: return null
        return runCatching {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
            cipher.updateAAD(base.toByteArray())
            cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
        }.getOrElse { clear(); null }
    }
}

class Store(private val context: Context) {
    private val base = if (isDemo) "" else BuildConfig.API_BASE_URL.toHttpUrl().toString().trimEnd('/')
    private val session = Session(context, base)
    private val demoFile = AtomicFile(File(context.filesDir, "demo.json"))
    private val uploads = File(context.filesDir, "demo-uploads")
    private var offline: SocialState? = null
    @Volatile private var bearer: String? = null
    val http = OkHttpClient.Builder()
        // Discard idle sockets before the pilot proxy can close them mid-write.
        // Do not transparently replay a publish, verification or direct message.
        .connectionPool(ConnectionPool(5, 4, TimeUnit.SECONDS))
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS).followRedirects(false).retryOnConnectionFailure(false)
        .addInterceptor { chain ->
            val request = chain.request()
            if (isDemo || !request.url.toString().startsWith("$base/")) throw IOException("Unknown origin")
            val token = bearer
            chain.proceed(if (token == null) request else request.newBuilder()
                .header("Authorization", "Bearer $token").build())
        }.build()

    private fun call(path: String, body: RequestBody? = null): String {
        val req = Request.Builder().url(base + path).apply { if (body != null) post(body) }.build()
        return http.newCall(req).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val expired = response.code == 401 && !path.startsWith("/auth/")
                if (expired) forget()
                val msg = runCatching { wire.parseToJsonElement(payload).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
                throw RelayError(msg ?: "Request failed. Try again.", expired)
            }
            payload
        }
    }

    private fun String.jsonBody() = toRequestBody("application/json".toMediaType())
    fun requestCode(email: String) {
        call("/auth/request", wire.encodeToString(mapOf("email" to email)).jsonBody())
    }
    fun verify(email: String, code: String) {
        val payload = call("/auth/verify", wire.encodeToString(mapOf("email" to email, "code" to code)).jsonBody())
        val token = wire.parseToJsonElement(payload).jsonObject.getValue("token").jsonPrimitive.content
        session.write(token)
        bearer = token
    }
    fun resume(): Boolean {
        val cutoff = System.currentTimeMillis() - DAY_MS
        File(context.cacheDir, "camera").listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        return isDemo || session.read().also { bearer = it } != null
    }
    private fun forget() {
        bearer = null
        session.clear()
    }
    fun logout() {
        if (!isDemo) try { call("/auth/logout", "{}".jsonBody()) } finally { forget() }
    }

    fun fetch(): SocialState {
        val now = System.currentTimeMillis()
        if (isDemo) {
            val db = offline ?: if (demoFile.baseFile.exists()) wire.decodeFromString<SocialState>(demoFile.readFully().decodeToString())
                else demoState(now)
            if (offline == null || db.posts.any { it.kind == "story" && now - it.created >= DAY_MS }) {
                persist(db.copy(posts = db.posts.filter { it.kind != "story" || now - it.created < DAY_MS }))
            }
            return checkNotNull(offline).visible(now)
        }
        val live = wire.decodeFromString<SocialState>(call("/state"))
        fun String.absolute() = if (startsWith("/media/")) base + this else ""
        return live.copy(users = live.users.map { it.copy(avatar = it.avatar.absolute()) },
            messages = live.messages.map { m -> m.copy(media = m.media.map { it.copy(url = it.url.absolute()) }) },
            posts = live.posts.map { p -> p.copy(media = p.media.map { it.copy(url = it.url.absolute()) }) })
    }

    private fun persist(data: SocialState) {
        val stream = demoFile.startWrite()
        try {
            stream.write(wire.encodeToString(data).toByteArray())
            demoFile.finishWrite(stream)
        } catch (e: Exception) {
            demoFile.failWrite(stream)
            throw e
        }
        offline = data
        val used = (data.posts.flatMap { it.media } + data.messages.flatMap { it.media })
            .map { it.url }.toSet() + data.self.avatar
        uploads.listFiles()?.filter { Uri.fromFile(it).toString() !in used }?.forEach { it.delete() }
    }

    /** Stage once with a strict byte bound, including streams with unknown Content-Length. */
    private fun prepare(item: Media): Media {
        val resolver = context.contentResolver
        val uri = item.url.toUri()
        require(uri.scheme == "content")
        val mime = resolver.getType(uri) ?: if (item.video) "video/mp4" else "image/jpeg"
        require(mime.startsWith(if (item.video) "video/" else "image/"))
        val dir = if (isDemo) uploads.apply { mkdirs() } else context.cacheDir
        val file = File(dir, UUID.randomUUID().toString() + (if (item.video) ".mp4" else ".jpg"))
        var keep = false
        try {
            val input = resolver.openInputStream(uri) ?: throw RelayError("Choose this file again.")
            input.use { source ->
                file.outputStream().use { sink ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val size = source.read(buffer)
                        if (size < 0) break
                        total += size
                        if (total > 100 * 1024 * 1024) throw RelayError("Choose files up to 100 MiB each.")
                        sink.write(buffer, 0, size)
                    }
                    if (total == 0L) throw RelayError("This file is empty.")
                }
            }
            if (isDemo) {
                keep = true
                return item.copy(url = Uri.fromFile(file).toString())
            }
            return wire.decodeFromString(call("/media", file.asRequestBody(mime.toMediaType())))
        } finally {
            if (!keep) file.delete()
        }
    }

    fun mutate(action: Action) {
        val a = action.copy(media = action.media.map(::prepare),
            avatar = when {
                action.avatar.startsWith("content://") -> prepare(Media(action.avatar)).url
                isDemo -> action.avatar
                else -> action.avatar.removePrefix(base)
            })
        if (isDemo) persist(checkNotNull(offline).applyDemo(a, System.currentTimeMillis()))
        else call("/action", wire.encodeToString(a).jsonBody())
        action.media.forEach {
            val uri = it.url.toUri()
            if (uri.authority == context.packageName + ".camera") {
                runCatching { context.contentResolver.delete(uri, null, null) }
            }
        }
    }

    fun resetDemo() {
        check(isDemo)
        persist(demoState(System.currentTimeMillis()))
    }
}
