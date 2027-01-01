package com.peterish8.luvlyrics.taste

import com.peterish8.luvlyrics.core.Verdict
import com.peterish8.luvlyrics.core.artistKey
import org.json.JSONObject

/** A feeling somebody can ask for, and what the catalog is asked in return. */
enum class Mood(val label: String, val ask: String, vararg val words: String) {
    Calm("Calm", "calm soothing", "calm", "relax", "relaxing", "peaceful", "peace", "chill", "soothing", "soft", "stress", "stressed", "tired", "amaidhi", "amaithi", "nimmadhi", "அமைதி", "நிம்மதி", "சோர்வா", "sukoon", "sukoon wale", "shaant", "shant", "thak gaya", "thaka", "सुकून", "शांत", "थक"),
    Happy("Happy", "happy feel good", "happy", "cheerful", "feel good", "good mood", "sandhosham", "santhosam", "santhosham", "jolly", "சந்தோஷம்", "சந்தோசம்", "மகிழ்ச்சி", "khush", "khushi", "खुश", "खुशी"),
    Low("Comfort", "comforting melody", "sad", "low", "down", "lonely", "crying", "sogam", "sogama", "kavalai", "kashtama", "சோகம்", "சோகமா", "கவலை", "கஷ்டமா", "udaas", "udas", "dukhi", "akela", "उदास", "दुखी", "अकेला"),
    Heartbreak("Heartbreak", "sad love", "heartbreak", "heartbroken", "breakup", "break up", "kadhal tholvi", "love failure", "காதல் தோல்வி", "dil toota", "dil tut", "bewafa", "दिल टूट", "बेवफा"),
    Romance("Romance", "romantic", "romantic", "romance", "love songs", "love song", "kadhal", "kaadhal", "காதல்", "pyaar", "pyar", "ishq", "प्यार", "इश्क"),
    Party("Party", "party dance hits", "party", "dance", "celebrate", "kuthu", "gana", "குத்து", "ஆட்டம்", "nachna", "naach", "पार्टी", "नाच"),
    Energy("Workout", "workout energetic", "workout", "gym", "energy", "energetic", "pump", "motivate", "motivation", "running", "vegam", "josh", "जोश", "வேகம்"),
    Focus("Focus", "lofi focus instrumental", "focus", "study", "studying", "work music", "concentrate", "padikka", "படிக்க", "padhai", "पढ़ाई"),
    Drive("Drive", "road trip", "drive", "driving", "road trip", "long drive", "travel", "payanam", "பயணம்", "safar", "सफर"),
    Sleep("Sleep", "sleep lullaby soft", "sleep", "sleepy", "lullaby", "bedtime", "thoongu", "thookam", "தூக்கம்", "தூங்க", "neend", "sona hai", "नींद"),
    Devotional("Devotional", "devotional", "devotional", "bhakti", "prayer", "bhajan", "பக்தி", "भक्ति", "भजन");
}

/**
 * Which artists worked for which mood. It keeps the mood and the music, never the sentence somebody said and never why.
 */
class MoodMemory(o: JSONObject? = null) {
    private val kept = HashMap<Mood, HashMap<String, Double>>()
    init { o?.keys()?.forEach { k -> Mood.entries.firstOrNull { it.name == k }?.let { m -> o.optJSONObject(k)?.let { a -> kept[m] = HashMap<String, Double>().also { x -> a.keys().forEach { n -> x[n] = a.optDouble(n, 0.0) } } } } } }
    /** How much listening this feeling has had. */
    fun weight(m: Mood) = kept[m]?.values?.sumOf { it.coerceAtLeast(0.0) } ?: 0.0
    val moods get() = kept.filterValues { it.values.any { v -> v > 0 } }.keys

    fun record(m: Mood, artist: String, v: Verdict) {
        val by = when (v) { Verdict.Finished -> 1.0; Verdict.Heard -> .2; Verdict.EarlySkip -> -.6; Verdict.InstantSkip -> -1.0; Verdict.Paused -> return }
        val a = kept.getOrPut(m) { HashMap() }; a.merge(artistKey(artist), by) { x, y -> (x + y).coerceIn(-5.0, 10.0) }
        if (a.size > 40) a.entries.sortedBy { kotlin.math.abs(it.value) }.take(a.size - 40).forEach { a.remove(it.key) }
    }
    fun worth(m: Mood, artist: String) = kept[m]?.get(artistKey(artist)) ?: 0.0
    fun best(m: Mood): String? = kept[m]?.entries?.filter { it.value >= 2 }?.maxByOrNull { it.value }?.key
    fun json() = JSONObject().also { o -> kept.forEach { (m, a) -> o.put(m.name, JSONObject().also { x -> a.forEach { (n, v) -> x.put(n, v) } }) } }
}
