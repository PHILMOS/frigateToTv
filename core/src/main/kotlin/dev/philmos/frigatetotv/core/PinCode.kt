package dev.philmos.frigatetotv.core

import java.security.MessageDigest
import java.security.SecureRandom

/** Un code PIN, gardé sous une forme qui ne permet pas de le lire directement. */
class PinCode private constructor(private val salt: String, private val hash: String) {
    fun matches(digits: String) = hash(salt, digits) == hash

    /** À enregistrer, et à relire avec [parse]. */
    override fun toString() = "$salt:$hash"

    companion object {
        const val LENGTH = 4

        fun of(digits: String): PinCode {
            val salt = hex(ByteArray(16).also(SecureRandom()::nextBytes))
            return PinCode(salt, hash(salt, digits))
        }

        fun parse(saved: String): PinCode? =
            saved.split(':').takeIf { it.size == 2 }?.let { (salt, hash) -> PinCode(salt, hash) }

        private fun hash(salt: String, digits: String) =
            hex(MessageDigest.getInstance("SHA-256").digest("$salt$digits".toByteArray()))

        private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    }
}

/** Fait patienter après plusieurs codes faux. Les heures sont en millisecondes. */
class PinGuard {
    private var failures = 0
    private var until = 0L

    /** Secondes à attendre avant un nouvel essai, ou 0. */
    fun wait(now: Long): Int = if (now >= until) 0 else ((until - now + 999) / 1000).toInt()

    fun failed(now: Long) {
        failures++
        if (failures % TRIES == 0) until = now + PAUSE_MS
    }

    fun succeeded() {
        failures = 0
        until = 0
    }

    private companion object {
        const val TRIES = 5
        const val PAUSE_MS = 30_000L
    }
}
