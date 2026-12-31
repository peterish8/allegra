package com.peterish8.luvlyrics.core

import org.json.JSONObject

/** A bug report: the same rules and the same `feedbacks:send` call as the old app. The server checks them again. */
object Feedback {
    /** The website's Convex deployment, where the reports are kept. A public address, not a secret. */
    const val URL = "https://charming-jaguar-140.convex.cloud/api/mutation"
    const val MAX = 2000

    /** Why it cannot be sent yet, or null when it can. */
    fun problem(message: String, contact: String): String? = when {
        message.trim().length < 5 -> "Tell me a little more about what happened."
        message.trim().length > MAX -> "Keep it under $MAX characters."
        contact.trim().length > 200 -> "That contact is too long."
        else -> null
    }

    fun body(message: String, contact: String, version: String, sdk: Int): JSONObject {
        val args = JSONObject().put("message", message.trim()).put("appVersion", version).put("platform", "android").put("osVersion", "$sdk")
        if (contact.isNotBlank()) args.put("contact", contact.trim())
        return JSONObject().put("path", "feedbacks:send").put("args", args).put("format", "json")
    }
}
