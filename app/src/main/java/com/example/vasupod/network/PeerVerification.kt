package com.example.vasupod.network

import android.util.Base64
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/** Implements the VayuDrop identity handshake for code and nearby pairing. */
internal class PeerVerification(
    private val identity: DeviceIdentity,
    private val session: String,
    private val peerId: String,
    private val initiator: Boolean,
    private val secret: String?,
    private val link: WebRtcPeerLink,
    private val onCompare: (String) -> Unit,
    private val onVerified: () -> Unit
) {
    private val nonce = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })
    private var commitment = ""
    private var transcript = ""
    private var peerPublicKey = ""
    private var step = if (initiator) "h2" else "h1"
    private var proven = false
    private var secretVerified = false
    private var localOk = false
    private var remoteOk = false

    fun start() {
        if (initiator) send(JSONObject().put("t", "h1")
            .put("commit", commit(nonce, identity.publicKey)))
    }

    fun receive(message: JSONObject) {
        val type = message.getString("t")
        if (type == "ok") {
            require(proven && !remoteOk)
            remoteOk = true
            finish()
            return
        }
        require(type == step && !proven)
        when (type) {
            "h1" -> {
                commitment = field(message, "commit")
                step = "h3"
                send(JSONObject().put("t", "h2").put("nonce", nonce).put("pub", identity.publicKey))
            }
            "h2" -> {
                prepare(message)
                step = "h4"
                send(proof("h3", "A").put("nonce", nonce).put("pub", identity.publicKey))
            }
            "h3" -> {
                require(commit(field(message, "nonce"), field(message, "pub")) == commitment)
                prepare(message)
                verify(message, "A")
                send(proof("h4", "B"))
                showCode()
            }
            "h4" -> {
                verify(message, "B")
                showCode()
            }
        }
    }

    fun confirm() {
        if (!proven || localOk) return
        send(JSONObject().put("t", "ok"))
        localOk = true
        finish()
    }

    private fun prepare(message: JSONObject) {
        peerPublicKey = field(message, "pub")
        val peerNonce = field(message, "nonce")
        require(encode(hash(decode(peerPublicKey))) == peerId)
        require(decode(peerNonce).size == 32)
        fun ordered(local: String, remote: String) =
            if (initiator) listOf(local, remote) else listOf(remote, local)
        val fields = listOf("vayudrop-auth-v1", session) +
            ordered(fingerprint(link.localSdp), fingerprint(link.remoteSdp)) +
            ordered(identity.publicKey, peerPublicKey) + ordered(nonce, peerNonce)
        transcript = digest(fields.joinToString("|"))
    }

    private fun proof(type: String, role: String) =
        JSONObject().put("t", type).put("sig", identity.sign(signedMessage(role)))
            .put("mac", secret?.let { mac(it, role) }.orEmpty())

    private fun verify(message: JSONObject, role: String) {
        val key = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(decode(peerPublicKey)))
        val raw = decode(field(message, "sig"))
        require(raw.size == 64)
        val r = java.math.BigInteger(1, raw.copyOfRange(0, 32)).toByteArray()
        val s = java.math.BigInteger(1, raw.copyOfRange(32, 64)).toByteArray()
        val der = byteArrayOf(0x30, (4 + r.size + s.size).toByte(), 2, r.size.toByte()) +
            r + byteArrayOf(2, s.size.toByte()) + s
        require(Signature.getInstance("SHA256withECDSA").apply {
            initVerify(key)
            update(signedMessage(role).toByteArray())
        }.verify(der))
        val remoteMac = message.optString("mac")
        secretVerified = secret != null && MessageDigest.isEqual(
            mac(secret, role).toByteArray(), remoteMac.toByteArray()
        )
        require(secretVerified || secret == null || (!initiator && remoteMac.isEmpty())) {
            "QR verification failed"
        }
    }

    private fun showCode() {
        proven = true
        val code = ((ByteBuffer.wrap(decode(transcript)).int.toLong() and 0xffffffffL) % 1_000_000)
            .toString().padStart(6, '0')
        if (secretVerified) confirm() else onCompare(code.take(3) + " " + code.takeLast(3))
    }

    private fun finish() {
        if (localOk && remoteOk) onVerified()
    }

    private fun mac(secret: String, role: String): String {
        val hmac = javax.crypto.Mac.getInstance("HmacSHA256")
        hmac.init(javax.crypto.spec.SecretKeySpec(decode(secret), "HmacSHA256"))
        return encode(hmac.doFinal("$role|$transcript".toByteArray()))
    }

    private fun send(message: JSONObject) = check(link.sendText(message.toString()))
    private fun signedMessage(role: String) = "vayudrop-auth-v1|$role|$transcript"
    private fun commit(nonce: String, key: String) = digest("vayudrop-commit-v1|$nonce|$key")
    private fun field(message: JSONObject, key: String) =
        (message.get(key) as String).also { require(it.length <= 300) }

    private fun fingerprint(sdp: String): String {
        val fingerprints = sdp.lineSequence().filter { it.startsWith("a=fingerprint:", true) }
            .map { it.substringAfter(':').trim().lowercase() }.toSet()
        return fingerprints.single().also {
            require(it.matches(Regex("sha-256 ([0-9a-f]{2}:){31}[0-9a-f]{2}")))
        }
    }

    private fun digest(value: String) = encode(hash(value.toByteArray()))
    private fun hash(value: ByteArray) = MessageDigest.getInstance("SHA-256").digest(value)
    private fun encode(value: ByteArray) = Base64.encodeToString(value, FLAGS)
    private fun decode(value: String) = Base64.decode(value, FLAGS)

    private companion object {
        const val FLAGS = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
    }
}
