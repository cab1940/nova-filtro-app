package com.example.novafiltro

import android.telecom.Call
import android.telecom.CallScreeningService
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class NovaCallScreeningService : CallScreeningService() {

    private val localApiUrl = "http://127.0.0.1:8080/v1/chat/completions"
    private val localApiKey = "nova1234"

    override fun onScreenCall(callDetails: Call.Details) {
        val number = callDetails.handle?.schemeSpecificPart ?: "Desconocido"

        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        thread {
            val isSpam = askNovaIfSpam(number)

            val response = CallResponse.Builder().apply {
                if (isSpam) {
                    setDisallowCall(true)
                    setRejectCall(true)
                    setSilenceCall(true)
                    setSkipCallLog(false)
                    setSkipNotification(false)
                } else {
                    setDisallowCall(false)
                    setSilenceCall(false)
                }
            }.build()

            respondToCall(callDetails, response)
        }
    }

    private fun askNovaIfSpam(number: String): Boolean {
        return try {
            val url = URL(localApiUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5000
                readTimeout = 10000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $localApiKey")
            }

            val systemPrompt = """
                Eres Nova, un filtro de llamadas en Android.
                Responde únicamente con una palabra: SPAM o PERMITIR.
                Si el número es desconocido o sospechoso de cobranza/marketing, responde SPAM.
                En cualquier otro caso, responde PERMITIR.
            """.trimIndent()

            val body = JSONObject().apply {
                put("model", "local")
                put("temperature", 0.1)
                put("max_tokens", 5)
                put("messages", JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                    put(JSONObject().put("role", "user").put("content", "Llamada entrante del número: $number"))
                })
            }

            OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }

            if (conn.responseCode in 200..299) {
                val text = conn.inputStream.bufferedReader().readText()
                val reply = JSONObject(text)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                    .uppercase()
                reply.contains("SPAM")
            } else {
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
