package com.music.bitchord.data

import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * System trust plus one pinned exception: the local CA that signs the
 * loopback addon bridge's certificate (`127.0.0.1` / `localhost` only).
 *
 * The extra CA is consulted only after system trust fails and only when the
 * leaf certificate's SANs name loopback. OkHttp still runs its normal
 * hostname verifier against the leaf, so no other host can ever ride this
 * trust anchor. Everything else in the app keeps system-only trust.
 */
internal object LoopbackTls {

    private const val CA_PEM = """-----BEGIN CERTIFICATE-----
MIIESDCCArCgAwIBAgIJAIOIVfdjo9XxMA0GCSqGSIb3DQEBCwUAMEMxGzAZBgNV
BAoTEkxvc3NsZXNzIENvbXBhbmlvbjEkMCIGA1UEAxMbTG9zc2xlc3MgQ29tcGFu
aW9uIExvY2FsIENBMB4XDTI2MTIyODA3MDk1OFoXDTQ2MTIyMzA3MDk1OFowQzEb
MBkGA1UEChMSTG9zc2xlc3MgQ29tcGFuaW9uMSQwIgYDVQQDExtMb3NzbGVzcyBD
b21wYW5pb24gTG9jYWwgQ0EwggGiMA0GCSqGSIb3DQEBAQUAA4IBjwAwggGKAoIB
gQDbggN7TGmlONF8R0XVh5K+SMF4fPVEB4FLV8HPsN2H/+U5PysBA9HIAGLqFMO6
MJnzIYBU6e2y44I1DEUrkdDXpA+yndoCTsMZRMEPE2bL7bS/H9Kq1mrBCykCR1Kk
6DpmkhE7SQWTzRYYy3TpQDg78g2A+vyxu0hhwDNCKBCvQSAzFYVil63LPR6k4aF6
sj6ruNfW12Tn8P+r2qwnkA5A0r7pehcgFM31Tdy2V1HueGXQR2+8MBxZcgKPoG3k
/NQFWDRCoLQWaYagFywZgYOVpkPxJndcKQ87DmqyspIhcSM8gKFR2MGucN5oxyYB
Ggnaxd+vXEf4tKc1WPHABEKppyPeOXj2atS/XgWFn46vQNoG08pRpKQgSxscT47d
fq2J15tPWBgdxjAFsZ2PpeTMfCMP8PDgDtzltj04qqMv8Wx35lRQ6Tf4GCJZVCqg
SgCvfvQlGsPgKKvOYHEWtIei6KGNWvscjyMn5juKp0G+RZ49yT1xhEnJsKLNR2p7
NUMCAwEAAaM/MD0wHQYDVR0OBBYEFJ7EN+oN6UAcacuYN3yBonDCSnkUMAsGA1Ud
DwQEAwIBBjAPBgNVHRMECDAGAQH/AgEAMA0GCSqGSIb3DQEBCwUAA4IBgQB/SdS0
fKS4xZRfBzZ+O2cWbAO3GqknCX+rkoKNqi9NrWulePRZBQTmcvi4Flp9L4n87Q7C
cD0cSGQQMzlze+oJCwE7mtag0Mof48bDlNZ+Bhil9WUglzX49LipeOBiQ2ClrGY1
o/Jy/a87q7Y62n3RLkv19b6j9JJj01FlnOwMVT9OpSYzs829wlYO4YwOTx66p9mB
VzyUE7JyhPiAxIWncddz3rgAyIv9ceWA/JpEywow44r21OmEe3qHnOknarQGkKoZ
/QIz9DQPsgagETr65V4kaqO479GTqhmbInw/S6ooxozxpEshRxqj727l5J+2cB5+
UzY6FI1QqX0RI0xEdJtmQej6uXpFJaDMpEGCNlQN9oIoTrtCOa90cndZeHsQpeXm
ckhkfN8ZlkZhn46yVBCMD1CKw2/ChgBPJC8Yw0rYrNQprceDnm2mMLxjzjqKxuFa
RyYGr+/J9/PiJQqfC6ycJPF3QBOlMkwU0CRrcL9O1YciH/FjwzTfs8w9nHs=
-----END CERTIFICATE-----"""

    private fun firstX509(factory: TrustManagerFactory): X509TrustManager =
        factory.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
            ?: throw IllegalStateException("no X509TrustManager")

    private val systemTrustManager: X509TrustManager by lazy {
        firstX509(
            TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(null as KeyStore?)
            },
        )
    }

    private val localTrustManager: X509TrustManager by lazy {
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(CA_PEM.toByteArray(Charsets.US_ASCII))) as X509Certificate
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        store.setCertificateEntry("lossless-companion-local-ca", cert)
        firstX509(
            TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(store)
            },
        )
    }

    val trustManager: X509TrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) {
            systemTrustManager.checkClientTrusted(chain, authType)
        }

        override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) {
            try {
                systemTrustManager.checkServerTrusted(chain, authType)
                return
            } catch (systemFailure: CertificateException) {
                if (chain.isNullOrEmpty() || !isLoopbackLeaf(chain[0])) throw systemFailure
                try {
                    localTrustManager.checkServerTrusted(chain, authType)
                } catch (localFailure: CertificateException) {
                    localFailure.addSuppressed(systemFailure)
                    throw localFailure
                }
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> =
            systemTrustManager.acceptedIssuers + localTrustManager.acceptedIssuers
    }

    private val sslContext: SSLContext = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(trustManager), null)
    }

    val socketFactory = sslContext.socketFactory

    private fun isLoopbackLeaf(cert: X509Certificate): Boolean {
        val names = runCatching { cert.subjectAlternativeNames }.getOrNull() ?: return false
        for (entry in names) {
            val type = entry.getOrNull(0) as? Int ?: continue
            val value = entry.getOrNull(1) ?: continue
            if (type == 2 && value is String && value.equals("localhost", ignoreCase = true)) {
                return true
            }
            if (type == 7) {
                val text = when (value) {
                    is String -> value
                    is ByteArray -> value.joinToString(".") { (it.toInt() and 0xFF).toString() }
                    else -> ""
                }
                if (text == "127.0.0.1") return true
            }
        }
        return false
    }
}
