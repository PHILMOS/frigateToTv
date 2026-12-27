package dev.philmos.frigatetotv.core

import okhttp3.OkHttpClient
import okhttp3.internal.tls.OkHostnameVerifier
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Le serveur présente un certificat que personne n'a encore accepté. */
class UntrustedCertificateException(val fingerprint: String) : CertificateException("Certificat non reconnu : $fingerprint")

/**
 * Accepte les certificats reconnus par Android, et le seul certificat dont l'empreinte est [accepted]. Frigate crée
 * lui-même le sien, sans nom ni autorité : c'est donc l'empreinte qui prouve qu'on parle toujours au même serveur.
 */
internal class CertificateTrust(private val accepted: String?) : X509TrustManager, HostnameVerifier {
    private val system = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        .apply { init(null as KeyStore?) }.trustManagers.filterIsInstance<X509TrustManager>().first()

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        val fingerprint = fingerprint(chain.first())
        if (fingerprint == accepted) return
        try {
            system.checkServerTrusted(chain, authType)
        } catch (_: CertificateException) {
            throw UntrustedCertificateException(fingerprint)
        }
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = system.checkClientTrusted(chain, authType)

    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers

    override fun verify(host: String, session: javax.net.ssl.SSLSession): Boolean {
        val leaf = runCatching { session.peerCertificates.first() as X509Certificate }.getOrNull() ?: return false
        return fingerprint(leaf) == accepted || OkHostnameVerifier.verify(host, session)
    }

    fun applyTo(builder: OkHttpClient.Builder): OkHttpClient.Builder {
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(this@CertificateTrust), null) }
        return builder.sslSocketFactory(context.socketFactory, this).hostnameVerifier(this)
    }

    /** « 3F:A2:… », comme l'affichent les navigateurs. */
    private fun fingerprint(certificate: X509Certificate) =
        MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString(":") { "%02X".format(it) }
}
