package com.example.vasupod.network

import android.content.Context
import android.os.Build
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import android.util.Base64

data class DeviceIdentity(
    val publicKey: String,
    val deviceId: String,
    val deviceName: String = Build.MODEL ?: "Android device",
    val kind: String = "mobile"
) {
    fun signHello(nonce: String): String = sign("vayudrop-hello-v1|$nonce")

    fun sign(message: String): String {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val privateKey = keyStore.getKey(KEY_ALIAS, null)
        val signature = Signature.getInstance("SHA256withECDSA").apply {
            initSign(privateKey as java.security.PrivateKey)
            update(message.toByteArray(Charsets.UTF_8))
        }.sign()
        return derToRaw(signature, 32).toBase64Url()
    }

    companion object {
        private fun derToRaw(der: ByteArray, componentSize: Int): ByteArray {
            require(der.size > 2 && der[0] == 0x30.toByte())
            var index = 2
            if ((der[1].toInt() and 0x80) != 0) index += (der[1].toInt() and 0x7f)
            require(der[index] == 0x02.toByte())
            val rLength = der[index + 1].toInt()
            val rStart = index + 2
            val sTag = rStart + rLength
            require(der[sTag] == 0x02.toByte())
            val sLength = der[sTag + 1].toInt()
            val sStart = sTag + 2
            val raw = ByteArray(componentSize * 2)
            val r = der.copyOfRange(rStart, rStart + rLength).dropWhile { it == 0.toByte() }.toByteArray()
            val s = der.copyOfRange(sStart, sStart + sLength).dropWhile { it == 0.toByte() }.toByteArray()
            require(r.size <= componentSize && s.size <= componentSize)
            r.copyInto(raw, componentSize - r.size)
            s.copyInto(raw, componentSize * 2 - s.size)
            return raw
        }
        private const val KEY_ALIAS = "vaayu_drop_identity"

        fun loadOrCreate(context: Context): DeviceIdentity {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!keyStore.containsAlias(KEY_ALIAS)) {
                KeyPairGenerator.getInstance("EC", "AndroidKeyStore").apply {
                    initialize(android.security.keystore.KeyGenParameterSpec.Builder(
                        KEY_ALIAS, android.security.keystore.KeyProperties.PURPOSE_SIGN
                    ).setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1"))
                        .setDigests(android.security.keystore.KeyProperties.DIGEST_SHA256)
                        .build())
                    generateKeyPair()
                }
            }
            val publicKey = keyStore.getCertificate(KEY_ALIAS).publicKey.encoded.toBase64Url()
            val id = MessageDigest.getInstance("SHA-256")
                .digest(keyStore.getCertificate(KEY_ALIAS).publicKey.encoded)
                .toBase64Url()
            return DeviceIdentity(publicKey, id)
        }

        private fun ByteArray.toBase64Url(): String =
            Base64.encodeToString(this, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun ByteArray.toBase64Url(): String =
        Base64.encodeToString(this, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}
