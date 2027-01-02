package com.example.vasupod.network

import android.content.Context
import com.example.vasupod.BuildConfig
import io.socket.client.Ack
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.emitter.Emitter
import io.socket.engineio.client.transports.WebSocket
import org.json.JSONObject

enum class SignalingState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    FAILED
}

class SignalingSocket(
    context: Context,
    private val endpoint: String = BuildConfig.SIGNALING_ENDPOINT,
    private val callback: Callback
) {
    interface Callback {
        fun onStateChanged(state: SignalingState)
        fun onTextMessage(message: String)
        fun onAuthenticated() = Unit
    }

    val identity = DeviceIdentity.loadOrCreate(context.applicationContext)
    private val settings = context.getSharedPreferences("device_settings", Context.MODE_PRIVATE)
    @Volatile
    var displayName: String = settings.getString("name", null)
        ?: ("${listOf("Amber", "Coral", "Indigo", "Jade", "Saffron", "Teal").random()} Android")
            .also { settings.edit().putString("name", it).apply() }
        private set

    private var socket: Socket? = null

    fun rename(value: String) {
        val name = value.trim().take(40)
        if (name.isEmpty() || name == displayName) return
        settings.edit().putString("name", name).apply()
        displayName = name
        socket?.disconnect()?.connect()
    }

    fun connect() {
        if (socket?.connected() == true) return
        callback.onStateChanged(SignalingState.CONNECTING)

        val options = IO.Options().apply {
            path = "/api/socket"
            transports = arrayOf(WebSocket.NAME)
            reconnection = true
            reconnectionAttempts = 8
            reconnectionDelay = 500
            reconnectionDelayMax = 5_000
        }

        val client = IO.socket(java.net.URI.create(endpoint), options)
        socket = client
        client.on("challenge", Emitter.Listener { args ->
            val nonce = args.firstOrNull()?.toString() ?: return@Listener
            val hello = JSONObject()
                .put("pub", identity.publicKey)
                .put("sig", identity.signHello(nonce))
                .put("name", displayName)
                .put("kind", identity.kind)
            client.emit("hello", hello, object : Ack {
                override fun call(vararg ackArgs: Any?) {
                    val ack = ackArgs.firstOrNull() as? JSONObject
                    if (ack?.optString("id") == identity.deviceId) {
                        callback.onStateChanged(SignalingState.CONNECTED)
                        callback.onTextMessage(JSONObject().put("event", "authenticated").toString())
                        callback.onAuthenticated()
                    } else {
                        callback.onStateChanged(SignalingState.FAILED)
                    }
                }
            })
        })
        client.on(Socket.EVENT_DISCONNECT, Emitter.Listener {
            callback.onStateChanged(SignalingState.DISCONNECTED)
        })
        client.on(Socket.EVENT_CONNECT_ERROR, Emitter.Listener { args ->
            callback.onStateChanged(SignalingState.FAILED)
            args.firstOrNull()?.let {
                callback.onTextMessage(
                    JSONObject().put("event", "error").put("message", it.toString()).toString()
                )
            }
        })
        client.connect()
    }

    fun emit(event: String, payload: JSONObject, ack: ((JSONObject?) -> Unit)? = null): Boolean {
        val client = socket ?: return false
        if (!client.connected()) return false
        if (ack == null) {
            client.emit(event, payload)
        } else {
            client.emit(event, payload, object : Ack {
                override fun call(vararg args: Any?) {
                    ack(args.firstOrNull() as? JSONObject)
                }
            })
        }
        return true
    }

    fun createPairingCode(callback: (code: String, ttlMs: Long) -> Unit) {
        emit("code:create", JSONObject().put("req", java.util.UUID.randomUUID().toString())) { ack ->
            val code = ack?.optString("code").orEmpty()
            if (code.isNotEmpty()) callback(code, ack?.optLong("ttl", 300_000L) ?: 300_000L)
        }
    }

    fun joinPairingCode(code: String, callback: (host: JSONObject?, error: String?) -> Unit) {
        emit("code:join", JSONObject().put("code", code)) { ack ->
            val error = ack?.optString("error").orEmpty().ifEmpty { null }
            callback(ack?.optJSONObject("host"), error)
        }
    }

    fun listen(event: String, listener: (JSONObject) -> Unit) {
        val client = socket ?: return
        client.on(event, Emitter.Listener { args ->
            (args.firstOrNull() as? JSONObject)?.let(listener)
        })
    }

    fun listenNearby(listener: (org.json.JSONArray) -> Unit) {
        socket?.on("nearby", Emitter.Listener { args ->
            (args.firstOrNull() as? org.json.JSONArray)?.let(listener)
        })
    }

    fun isConnected(): Boolean = socket?.connected() == true

    fun disconnect() {
        socket?.off()
        socket?.disconnect()
        socket = null
        callback.onStateChanged(SignalingState.DISCONNECTED)
    }
}
