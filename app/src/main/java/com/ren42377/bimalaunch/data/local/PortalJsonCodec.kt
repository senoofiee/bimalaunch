package com.ren42377.bimalaunch.data.local

import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.security.UrlSanitizer
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID

/**
 * Serializes and deserializes [SchoolPortal] lists to and from JSON strings.
 */
object PortalJsonCodec {

    private const val KEY_ID = "id"
    private const val KEY_NAME = "name"
    private const val KEY_URL = "url"
    private const val KEY_USER_AGENT = "customUserAgent"
    private const val KEY_EXAM_KEY = "examKey"
    private const val KEY_APP_SIGNATURE = "customAppSignature"

    private val WRAPPER_ARRAY_KEYS = listOf("portals", "websites", "schools", "data")
    private val NAME_KEYS = listOf(KEY_NAME, "schoolName", "title")
    private val URL_KEYS = listOf(KEY_URL, "websiteUrl", "website")
    private val USER_AGENT_KEYS = listOf(KEY_USER_AGENT, "userAgent", "custom_user_agent")
    private val EXAM_KEY_KEYS = listOf(KEY_EXAM_KEY, "examkey", "exam_key")
    private val APP_SIGNATURE_KEYS = listOf(KEY_APP_SIGNATURE, "appSignature", "custom_app_signature")

    fun encode(portals: List<SchoolPortal>): String {
        val array = JSONArray()
        for (portal in portals) {
            val obj = JSONObject().apply {
                put(KEY_ID, portal.id)
                put(KEY_NAME, portal.name)
                put(KEY_URL, portal.url)
                put(KEY_USER_AGENT, portal.customUserAgent)
                put(KEY_EXAM_KEY, portal.examKey)
                put(KEY_APP_SIGNATURE, portal.customAppSignature)
            }
            array.put(obj)
        }
        return array.toString()
    }

    fun decode(rawJson: String?): List<SchoolPortal> {
        if (rawJson.isNullOrBlank()) {
            return emptyList()
        }
        return try {
            val array = JSONArray(rawJson)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString(KEY_ID).trim()
                    val name = obj.optString(KEY_NAME).trim()
                    val url = obj.optString(KEY_URL).trim()
                    if (id.isEmpty() || name.isEmpty() || url.isEmpty()) {
                        continue
                    }
                    add(
                        SchoolPortal(
                            id = id,
                            name = name,
                            url = url,
                            customUserAgent = obj.optString(KEY_USER_AGENT, ""),
                            examKey = obj.optString(KEY_EXAM_KEY, ""),
                            customAppSignature = obj.optString(KEY_APP_SIGNATURE, "")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Parses external JSON from a user-selected file into validated [SchoolPortal] entries.
     * Supports a JSON array of portal objects, a single portal object, or a wrapper object
     * containing a portals/websites/schools/data array.
     */
    fun decodeForImport(rawJson: String?): List<SchoolPortal> {
        if (rawJson.isNullOrBlank()) {
            return emptyList()
        }
        return try {
            val parsed = JSONTokener(rawJson.trim()).nextValue()
            val array = when (parsed) {
                is JSONArray -> parsed
                is JSONObject -> extractArrayFromObject(parsed) ?: JSONArray().put(parsed)
                else -> return emptyList()
            }
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val name = firstNonBlankString(obj, NAME_KEYS)
                    val rawUrl = firstNonBlankString(obj, URL_KEYS)
                    if (name.isEmpty() || !UrlSanitizer.isValidWebUrl(rawUrl)) {
                        continue
                    }
                    add(
                        SchoolPortal(
                            id = obj.optString(KEY_ID).trim().ifEmpty {
                                UUID.randomUUID().toString()
                            },
                            name = name,
                            url = UrlSanitizer.normalizeBaseUrl(rawUrl),
                            customUserAgent = firstNonBlankString(obj, USER_AGENT_KEYS),
                            examKey = firstNonBlankString(obj, EXAM_KEY_KEYS),
                            customAppSignature = firstNonBlankString(obj, APP_SIGNATURE_KEYS)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun extractArrayFromObject(obj: JSONObject): JSONArray? {
        for (key in WRAPPER_ARRAY_KEYS) {
            val candidate = obj.optJSONArray(key)
            if (candidate != null) {
                return candidate
            }
        }
        return null
    }

    private fun firstNonBlankString(obj: JSONObject, keys: List<String>): String {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val value = obj.optString(key, "").trim()
            if (value.isNotEmpty()) {
                return value
            }
        }
        return ""
    }
}
