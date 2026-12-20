package com.kharcha.tracker.util

import android.util.Log
import com.kharcha.tracker.BuildConfig
import java.security.MessageDigest

/** Logging that is a no-op in release builds, so SMS content never reaches logcat. */
object Logx {
    fun d(tag: String, msg: String) {
        if (BuildConfig.DEBUG) Log.d(tag, msg)
    }
}

object Hashing {
    fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

object SenderKey {
    /** Sender IDs compare case-insensitively, ignoring surrounding spaces. */
    fun of(sender: String) = sender.trim().lowercase()
}

object Mask {
    /** Keeps only the last 4 characters of an account number / IBAN. */
    fun account(s: String?): String? = s?.let { if (it.length <= 4) it else "•".repeat(minOf(it.length - 4, 8)) + it.takeLast(4) }
}

object Money {
    fun format(minor: Long, currency: String = "PKR"): String {
        val whole = minor / 100
        val frac = minor % 100
        val w = "%,d".format(whole)
        return if (frac == 0L) "$currency $w" else "$currency $w.%02d".format(frac)
    }
}
