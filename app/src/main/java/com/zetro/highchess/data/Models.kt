package com.zetro.highchess.data

import org.json.JSONObject

data class Account(
    val id: String,
    val username: String,
    val title: String?,
    val ratings: Map<String, Int>,
    val patron: Boolean,
    val createdAt: Long = 0L,
    val seenAt: Long = 0L,
    val playTimeMinutes: Long = 0L,
    val gamesCount: Int = 0,
    val online: Boolean = false,
) {
    val displayName: String get() = if (title.isNullOrBlank()) username else "$title $username"

    fun ratingOf(key: String): Int? = ratings[key]
}

fun parseAccount(json: JSONObject): Account {
    val ratings = linkedMapOf<String, Int>()
    json.optJSONObject("perfs")?.let { perfs ->
        val keys = perfs.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val obj = perfs.optJSONObject(key) ?: continue
            if (obj.has("rating")) ratings[key] = obj.optInt("rating", 1500)
        }
    }
    val count = json.optJSONObject("count")
    val games = count?.optInt("game", 0) ?: 0
    return Account(
        id = json.optString("id"),
        username = json.optString("username"),
        title = json.optString("title").takeIf { it.isNotBlank() && it != "null" },
        ratings = ratings,
        patron = json.optBoolean("patron", false),
        createdAt = json.optLong("createdAt", 0L),
        seenAt = json.optLong("seenAt", 0L),
        playTimeMinutes = json.optLong("playTime", 0L).let { if (it > 0) it / 60 else 0L },
        gamesCount = games,
        online = json.optBoolean("online", false),
    )
}

data class ChallengeInfo(
    val id: String,
    val challenger: String,
    val challengerRating: Int?,
    val rated: Boolean,
    val speed: String,
    val timeLabel: String,
    val color: String,
) {
    companion object {
        fun parse(obj: JSONObject): ChallengeInfo? {
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
            val ch = obj.optJSONObject("challenger")
            val tc = obj.optJSONObject("timeControl")
            val timeLabel = when {
                tc == null -> ""
                tc.optString("type") == "clock" -> {
                    val limit = tc.optInt("limit", 0) / 60
                    val inc = tc.optInt("increment", 0)
                    if (inc > 0) "$limit+$inc" else "$limit+0"
                }
                else -> "${tc.optInt("daysPerTurn", 1)} дн."
            }
            return ChallengeInfo(
                id = id,
                challenger = ch?.optString("name")?.takeIf { it.isNotBlank() } ?: "Lichess",
                challengerRating = ch?.takeIf { it.has("rating") }?.optInt("rating"),
                rated = obj.optBoolean("rated", false),
                speed = obj.optString("speed"),
                timeLabel = timeLabel,
                color = obj.optString("color", "random"),
            )
        }
    }
}

data class PuzzleData(
    val id: String,
    val fen: String,
    val lastMove: String,
    val solution: List<String>,
    val rating: Int,
    val plays: Int,
    val themes: List<String>,
    val gameId: String,
    val whiteName: String,
    val whiteRating: Int,
    val blackName: String,
    val blackRating: Int,
    val clock: String,
) {
    companion object {
        fun parse(json: JSONObject): PuzzleData {
            val p = json.getJSONObject("puzzle")
            val g = json.optJSONObject("game") ?: JSONObject()
            val solArr = p.getJSONArray("solution")
            val solution = (0 until solArr.length()).map { solArr.getString(it) }
            val themesArr = p.optJSONArray("themes")
            val themes = if (themesArr != null) (0 until themesArr.length()).map { themesArr.getString(it) } else emptyList()
            var whiteName = "?"
            var whiteRating = 0
            var blackName = "?"
            var blackRating = 0
            g.optJSONArray("players")?.let { players ->
                for (i in 0 until players.length()) {
                    val pl = players.optJSONObject(i) ?: continue
                    if (pl.optString("color") == "white") {
                        whiteName = pl.optString("name", "?")
                        whiteRating = pl.optInt("rating")
                    } else {
                        blackName = pl.optString("name", "?")
                        blackRating = pl.optInt("rating")
                    }
                }
            }
            return PuzzleData(
                id = p.optString("id"),
                fen = p.optString("fen"),
                lastMove = p.optString("lastMove"),
                solution = solution,
                rating = p.optInt("rating"),
                plays = p.optInt("plays"),
                themes = themes,
                gameId = g.optString("id"),
                whiteName = whiteName,
                whiteRating = whiteRating,
                blackName = blackName,
                blackRating = blackRating,
                clock = g.optString("clock"),
            )
        }
    }
}
