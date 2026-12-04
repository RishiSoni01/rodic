package com.rodic.site

import android.content.Context
import java.net.URI

/** One backend per installation keeps retained offline evidence isolated across environments. */
object ConnectionConfig {
    @Volatile
    var baseUrl: String = BuildConfig.API_URL
        private set

    fun normalize(raw: String): String {
        val uri = URI(raw.trim())
        require(uri.scheme == "https" || (BuildConfig.DEBUG && uri.scheme == "http")) {
            "Use an HTTPS server address. Local HTTP is supported only in the demo build."
        }
        require(
            !uri.host.isNullOrBlank() &&
                uri.userInfo == null &&
                uri.query == null &&
                uri.fragment == null
        ) {
            "Enter a server address without credentials, query parameters or fragments."
        }
        require(uri.path.isNullOrBlank() || uri.path == "/") {
            "Enter the server address without /api or another path."
        }
        require(uri.port == -1 || uri.port in 1..65535) { "The server port is invalid." }
        return uri.toString().trimEnd('/')
    }

    fun isLocked(c: Context) = c.getSharedPreferences("connection", 0).getBoolean("locked", false)

    fun load(c: Context) {
        val prefs = c.getSharedPreferences("connection", 0)
        baseUrl = prefs.getString("url", BuildConfig.API_URL)!!
        // Existing installations already have data tied to the original build endpoint.
        if (!isLocked(c) && Vault(c).owner().isNotBlank()) save(c, baseUrl)
    }

    fun save(c: Context, raw: String) {
        val address = normalize(raw)
        require(!isLocked(c) || address == baseUrl) {
            "This installation already contains data for a different server."
        }
        check(
            c.getSharedPreferences("connection", 0)
                .edit()
                .putString("url", address)
                .putBoolean("locked", true)
                .commit()
        ) {
            "The connection could not be saved. Please retry."
        }
        baseUrl = address
    }
}
