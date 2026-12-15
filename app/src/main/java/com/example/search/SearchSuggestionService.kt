package com.example.search

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

data class SearchSuggestion(
    val text: String,
    val url: String? = null,
    val isHistoryOrBookmark: Boolean = false
)

class SearchSuggestionService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .build()

    suspend fun fetchSuggestions(query: String, engine: SearchEngine): List<String> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        return withContext(Dispatchers.IO) {
            try {
                val encoded = Uri.encode(trimmed)
                val endpoint = when (engine) {
                    SearchEngine.GOOGLE ->
                        "https://suggestqueries.google.com/complete/search?client=firefox&q=$encoded"
                    else ->
                        "https://duckduckgo.com/ac/?q=$encoded&type=list"
                }
                val request = Request.Builder()
                    .url(endpoint)
                    .header("User-Agent", "KURDBrowser/1.0")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext emptyList()
                    val body = response.body?.string().orEmpty()
                    val root = JSONArray(body)
                    if (root.length() >= 2) {
                        val suggestions = root.optJSONArray(1) ?: return@withContext emptyList()
                        buildList {
                            for (i in 0 until minOf(suggestions.length(), 6)) {
                                val text = suggestions.optString(i)
                                if (text.isNotBlank()) add(text)
                            }
                        }
                    } else {
                        emptyList()
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
