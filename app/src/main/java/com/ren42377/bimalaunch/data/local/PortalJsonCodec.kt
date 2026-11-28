package com.ren42377.bimalaunch.data.local

import com.ren42377.bimalaunch.data.model.SchoolPortal
import org.json.JSONArray
import org.json.JSONObject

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
}
