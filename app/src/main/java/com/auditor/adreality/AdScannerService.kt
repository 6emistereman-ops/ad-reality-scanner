package com.auditor.adreality

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

class AdScannerService : AccessibilityService() {

    private val client = OkHttpClient()
    private val scope = CoroutineScope(Dispatchers.IO)
    private var lastProcessedHash = ""

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val rootNode = rootInActiveWindow ?: return
        val screenTexts = mutableListOf<String>()
        collectText(rootNode, screenTexts)

        val fullText = screenTexts.joinToString(" | ")
        val isAd = fullText.contains("Sponsored", ignoreCase = true) ||
                   fullText.contains("Install now", ignoreCase = true) ||
                   fullText.contains("Advertisement", ignoreCase = true)

        if (!isAd || fullText.length < 25) return

        val hash = sha256(fullText)
        if (hash == lastProcessedHash) return
        lastProcessedHash = hash

        val sourceApp = event?.packageName?.toString() ?: "Unknown_App"
        val prefs = getSharedPreferences("AdAuditorPrefs", Context.MODE_PRIVATE)
        val geminiKey = prefs.getString("GEMINI_API_KEY", "") ?: ""
        val webhookUrl = prefs.getString("WEBHOOK_URL", "") ?: ""

        if (geminiKey.isEmpty() || webhookUrl.isEmpty()) return

        scope.launch {
            analyzeAndLog(fullText.take(1200), sourceApp, hash, geminiKey, webhookUrl)
        }
    }

    private fun collectText(node: AccessibilityNodeInfo?, list: MutableList<String>) {
        if (node == null) return
        node.text?.toString()?.trim()?.let { if (it.isNotEmpty()) list.add(it) }
        for (i in 0 until node.childCount) {
            collectText(node.getChild(i), list)
        }
    }

    private fun analyzeAndLog(
        adText: String,
        sourceApp: String,
        hash: String,
        geminiKey: String,
        webhookUrl: String
    ) {
        try {
            val prompt = """
                Analyze this mobile ad screen text and strip any personal user info.
                Return ONLY valid JSON with these exact keys:
                {"advertiser_entity":"brand or app name","ad_claim_summary":"core promise","reality_verdict":"VERIFIED or MISLEADING_PAYOUT or FAKE_SCARCITY or DECEPTIVE_CLAIM","discrepancy_score":1-100,"destination_url":"url if present else none"}
                Ad Text: $adText
            """.trimIndent()

            val geminiBody = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                }))
            }

            val geminiReq = Request.Builder()
                .url("https://googleapis.com")
                .post(geminiBody.toString().toByteArray().toRequestBody("application/json".toMediaType()))
                .build()

            val geminiResp = client.newCall(geminiReq).execute().body?.string() ?: return
            val rawReply = JSONObject(geminiResp)
                .getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                .getString("text")
                .replace("```json", "").replace("```", "").trim()

            val parsed = JSONObject(rawReply)
            val score = parsed.optInt("discrepancy_score", 0)
            if (score < 40) return

            val payload = JSONObject().apply {
                put("audit_id", UUID.randomUUID().toString())
                put("timestamp_utc", Instant.now().toString())
                put("platform_source", sourceApp)
                put("advertiser_entity", parsed.optString("advertiser_entity", "Unknown"))
                put("ad_claim_summary", parsed.optString("ad_claim_summary", ""))
                put("reality_verdict", parsed.optString("reality_verdict", "DECEPTIVE_CLAIM"))
                put("discrepancy_score", score)
                put("evidence_hash", hash)
                put("destination_url", parsed.optString("destination_url", "none"))
            }

            val sheetReq = Request.Builder()
                .url(webhookUrl)
                .post(payload.toString().toByteArray().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(sheetReq).execute().close()
        } catch (_: Exception) {
        }
    }

    private fun sha256(input: String): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    override fun onInterrupt() {}
}
