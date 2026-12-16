// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.office

import org.json.JSONObject

/** The few protocol messages the app reacts to; everything else is only for the front-end. */
internal sealed interface EngineEvent {
    data class Modified(val modified: Boolean) : EngineEvent
    data class SaveResult(val success: Boolean) : EngineEvent
    /** The document is open and showing. */
    data object Loaded : EngineEvent
    data class LoadFailed(val kind: String) : EngineEvent
    /** A find-all search matched [count] times. */
    data class SearchResults(val count: Int) : EngineEvent
    data object SearchNotFound : EngineEvent
    /** Writer's status-bar word count, e.g. "Selected: 3 of 1,204 words, 17 of 6,880 characters". */
    data class WordCount(val text: String) : EngineEvent
    /** Reply to a text-selection request: the selection as plain text. */
    data class TextSelection(val text: String) : EngineEvent
}

internal object EngineMessages {
    /** Only the start of a message is decoded: tile and image messages can be megabytes. */
    private const val PEEK = 512

    private const val SELECTION = "textselectioncontent:"
    private const val SEARCH_RESULTS = "searchresultselection:"

    fun parse(message: ByteArray): EngineEvent? {
        val head = String(message, 0, minOf(message.size, PEEK), Charsets.UTF_8)
        return when {
            head.startsWith("statechanged:") && (".uno:ModifiedStatus" in head ||
                ".uno:StateWordCount" in head || message.size > PEEK) ->
                stateChanged(if (message.size > PEEK) String(message, Charsets.UTF_8) else head)
            head.startsWith("unocommandresult:") -> {
                // Spacing, field order and the size of result metadata vary across filters.
                val result = runCatching { JSONObject(String(message, Charsets.UTF_8).removePrefix("unocommandresult:")) }
                    .getOrNull() ?: return null
                if (result.optString("commandName") != ".uno:Save") return null
                val unmodified = result.optJSONObject("result")?.optString("value") == "unmodified" ||
                    result.optString("result") == "unmodified"
                EngineEvent.SaveResult(result.optBoolean("success", false) || unmodified)
            }
            head.startsWith("error:") && head.split(' ').contains("cmd=save") -> EngineEvent.SaveResult(false)
            // A password prompt is handled by the front-end itself.
            head.startsWith("error:") && head.split(' ').contains("cmd=load") && "password" !in head ->
                EngineEvent.LoadFailed(Regex("""kind=(\S+)""").find(head)?.groupValues?.get(1) ?: "unknown")
            head.startsWith("status:") -> EngineEvent.Loaded
            head.startsWith(SEARCH_RESULTS) -> searchResults(String(message, Charsets.UTF_8))
            head.startsWith("searchnotfound:") -> EngineEvent.SearchNotFound
            head.startsWith(SELECTION) ->
                EngineEvent.TextSelection(String(message, Charsets.UTF_8).removePrefix(SELECTION).removePrefix(" "))
            else -> null
        }
    }

    // Unknown states must not clear a pending change. JSON field order varies by filter.
    private fun stateChanged(message: String): EngineEvent? {
        val body = message.removePrefix("statechanged:").trim()
        val (command, value) = if (body.startsWith("{")) {
            val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
            json.optString("commandName") to json.optString("state")
        } else {
            body.substringBefore('=').trim() to body.substringAfter('=', "")
        }
        return when (command) {
            ".uno:ModifiedStatus" -> value.trim().lowercase().toBooleanStrictOrNull()?.let { EngineEvent.Modified(it) }
            ".uno:StateWordCount" -> value.trim().takeIf { it.isNotEmpty() }?.let { EngineEvent.WordCount(it) }
            else -> null
        }
    }

    private fun searchResults(message: String): EngineEvent {
        val json = runCatching { JSONObject(message.removePrefix(SEARCH_RESULTS)) }.getOrNull()
        val count = json?.optJSONArray("searchResultSelection")?.length() ?: 0
        return if (count > 0) EngineEvent.SearchResults(count) else EngineEvent.SearchNotFound
    }
}
