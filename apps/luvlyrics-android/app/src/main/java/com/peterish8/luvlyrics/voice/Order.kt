package com.peterish8.luvlyrics.voice

import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.taste.Mood

/** What somebody asked Allegra to do. */
sealed interface Order {
    data object Next : Order; data object Back : Order; data object Pause : Order; data object Resume : Order; data object Again : Order
    data object Shuffle : Order; data object RepeatOne : Order; data object Like : Order; data object Lyrics : Order; data object What : Order; data object Radio : Order
    data class Sleep(val minutes: Int) : Order
    data class Play(val query: String) : Order
    data class Queue(val query: String) : Order
    data class Download(val query: String) : Order
    data class Find(val query: String) : Order
    /** [query] is an artist or a kind of music named along with the mood, or empty. */
    data class Feel(val mood: Mood, val language: String?, val query: String = "") : Order
    data class Open(val place: String) : Order
    /** "I want this song", and no song was named. */
    data object Which : Order
    /** "Play some music": any will do. */
    data object Any : Order
    data object Nothing : Order
}

/**
 * Understands short requests in English, Tamil, Hindi, and Tamil or Hindi written with English letters. It runs on the phone with
 * plain rules, so it is quick, free and private. A command counts only when it is the whole sentence: "Don't stop me now" is a song.
 */
object Ears {
    private val NAME = Regex("^(?:hey |hi |ok |okay |ஹே |हे )?(?:allegra|alegra|allegro|அலெக்ரா|அலெக்ர|अलेग्रा|एलेग्रा)[,. ]*", RegexOption.IGNORE_CASE)
    private fun whole(vararg p: String) = Regex("^(?:${p.joinToString("|")})$")
    private val POLITE = "(?: please| da| di| pa| nga| ji| yaar| bro| டா| ப்ளீஸ்| प्लीज| यार)*"
    private val THING = "(?: song| track| music| paattu| pattu| paatu| gaana| gana| gaane| பாட்டு| பாட்டை| गाना| गाने)?"

    private val FIXED: List<Pair<Regex, Order>> = listOf(
        whole("(?:play )?(?:the )?next$THING", "skip(?: this| it)?$THING", "(?:adutha|aduthu|next)$THING(?: podu| vai| play pannu)?", "அடுத்த$THING(?: போடு)?", "அடுத்தது", "(?:agla|agle)$THING(?: chalao| bajao| lagao)?", "अगला$THING(?: चलाओ| बजाओ| लगाओ)?") to Order.Next,
        whole("(?:play )?(?:the )?previous$THING", "go back", "last$THING", "(?:munnadi|pazhaya|mundhina)$THING(?: podu)?", "முந்தைய$THING(?: போடு)?", "(?:pichla|pichle)$THING(?: chalao| bajao| lagao)?", "पिछला$THING(?: चलाओ| बजाओ)?") to Order.Back,
        whole("(?:pause|stop)(?: the| this| it)?$THING", "$THING ?(?:niruthu|nippatu|nippaattu|stop pannu|pause pannu)".trim(), "(?:paattu|pattu|paata) (?:niruthu|nippatu|stop pannu|pause pannu)", "(?:பாட்டை |பாட்டு )?நிறுத்து", "(?:gaana |gana )?(?:band karo|roko|ruko|rok do|band kar do)", "(?:गाना |गाने )?(?:बंद करो|रोको|रुको|रोक दो)") to Order.Pause,
        whole("play", "resume", "continue", "unpause", "keep playing", "(?:thirumba podu|continue pannu|play pannu)", "தொடரு", "மறுபடியும் போடு", "(?:chalu karo|chalao|phir se chalao|bajao)", "(?:चालू करो|चलाओ|बजाओ)") to Order.Resume,
        whole("(?:play )?(?:it|this|that)?$THING ?again", "from the (?:start|beginning)", "(?:marubadiyum|thirumba)$THING(?: podu)?", "(?:phir se|dobara)(?: bajao| chalao)?", "फिर से(?: बजाओ| चलाओ)?") to Order.Again,
        whole("shuffle(?: it| this| all| songs| the queue| my queue)?", "shuffle (?:pannu|karo)") to Order.Shuffle,
        whole("(?:repeat|loop)(?: this| it)?$THING", "repeat (?:pannu|karo)") to Order.RepeatOne,
        whole("(?:like|love|save)(?: this| it)$THING", "add (?:this|it) to (?:my )?(?:liked songs|favou?rites)", "(?:idhu |indha paattu )(?:pidichirukku|like pannu)", "எனக்கு (?:இது|இந்த பாட்டு) பிடிச்சிருக்கு", "(?:yeh |ye )(?:pasand hai|like karo)", "यह पसंद है") to Order.Like,
        whole("(?:show |open )?(?:me )?(?:the )?lyrics", "(?:varigal|paattu varigal)(?: kaattu)?", "வரிகள்(?: காட்டு)?", "(?:lyrics|bol) (?:dikhao|kaattu)", "बोल दिखाओ") to Order.Lyrics,
        whole("what(?:s| is)(?: this| playing| this song)+(?: called)?", "which song is this", "who(?:s| is) singing(?: this)?", "(?:idhu|indha) (?:enna|yaaru)(?: paattu| paadradhu)?", "இது என்ன பாட்டு", "(?:yeh|ye) (?:kaun ?sa|konsa) gaana hai", "यह कौन सा गाना है") to Order.What,
        whole("(?:play |start )?(?:more like this|similar songs|radio|a radio)", "idhe madhiri(?: podu| paattu podu)?", "இதே மாதிரி(?: போடு)?", "(?:aisa hi|aise hi) (?:aur )?(?:gaane )?(?:bajao|chalao)", "ऐसे ही गाने(?: बजाओ)?") to Order.Radio,
    )
    private val SLEEP = Regex("(?:stop|pause|sleep|niruthu|band karo|நிறுத்து|बंद करो).*?(\\d{1,3}) ?(?:minutes?|mins?|nimisham|nimishathula|minute|நிமிட\\p{M}*\\p{L}*|मिनट)|(\\d{1,3}) ?(?:minutes?|mins?|nimisham|நிமிட\\p{M}*\\p{L}*|मिनट).*?(?:stop|pause|sleep|niruthu|band|நிறுத்து|बंद)")
    private val QUEUE = listOf(Regex("^(?:add|queue|put) (.+?) (?:to|in) (?:the |my )?queue$"), Regex("^(?:play )(.+) (?:next|after this)$"), Regex("^(?:queue) (.+)$"), Regex("^(.+?) (?:aduthu podu|next podu|queue la podu)$"))
    private val DOWNLOAD = listOf(Regex("^(?:download|save) (.+)$"), Regex("^(.+?) download (?:pannu|karo)$"))
    private val FIND = listOf(Regex("^(?:search(?: for)?|find(?: me)?|look for|show me) (.+)$"), Regex("^(.+?) (?:thedu|தேடு|dhoondo|dhundo|ढूंढो|khojo|खोजो)$"))
    private val PLAY = listOf(Regex("^(?:play|put on|start|listen to|i want to (?:hear|listen to)|i wanna (?:hear|listen to)|can you play|could you play|let me hear) (.+)$"), Regex("^(.+?) (?:podu|podunga|poda|play pannu|play pannunga|ketkanum|kekanum|vai)$"),
        Regex("^(.+?) (?:போடு|போடுங்க|வை|கேக்கணும்|கேட்கணும்)$"), Regex("^(.+?) (?:bajao|baja do|chalao|chala do|lagao|laga do|sunao|suna do|sunna hai)$"), Regex("^(.+?) (?:बजाओ|बजा दो|चलाओ|चला दो|लगाओ|लगा दो|सुनाओ|सुना दो|सुनना है)$"))
    private val OPEN = listOf("library" to Regex("^(?:open|go to|show) (?:my )?(?:library|playlists)$"), "luvs" to Regex("^(?:open|go to|show) (?:the )?(?:luvs|loves)$"), "settings" to Regex("^(?:open|go to) (?:the )?settings$"), "search" to Regex("^(?:open|go to) search$"), "downloads" to Regex("^(?:open|show) (?:my )?downloads$"))
    private val LANGUAGE = mapOf("tamil" to "tamil", "தமிழ்" to "tamil", "तमिल" to "tamil", "hindi" to "hindi", "ஹிந்தி" to "hindi", "இந்தி" to "hindi", "हिंदी" to "hindi", "हिन्दी" to "hindi", "english" to "english", "இங்கிலீஷ்" to "english", "अंग्रेजी" to "english", "telugu" to "telugu", "malayalam" to "malayalam", "kannada" to "kannada", "punjabi" to "punjabi", "पंजाबी" to "punjabi")
    /** Words that say "some songs" and name none. */
    private val FILL = setOf("some", "something", "a", "an", "the", "any", "good", "me", "i", "im", "am", "feel", "feeling", "so", "very", "really", "today", "for", "to", "and", "my", "want", "need", "is", "songs", "song", "music", "track", "tracks", "mood", "vibes", "vibe", "please", "naan", "enakku", "romba", "konjam", "irukku", "iruken", "irukken", "paattu", "pattu", "paatu", "paatal", "podu", "la", "oru", "main", "mai", "hoon", "hu", "hun", "mujhe", "bahut", "kuch", "koi", "gaana", "gaane", "gana", "wala", "wale", "ka", "ke", "liye", "ho", "raha", "rahi", "hai", "play", "put", "on", "bajao", "chalao", "lagao", "sunao",
        "நான்", "எனக்கு", "ரொம்ப", "கொஞ்சம்", "இருக்கு", "இருக்கேன்", "பாட்டு", "பாடல்", "போடு", "ஒரு", "ஏதாவது", "मैं", "मुझे", "बहुत", "कुछ", "कोई", "गाना", "गाने", "हूं", "हूँ", "है", "हो", "वाला", "वाले", "के", "लिए", "बजाओ", "चलाओ", "लगाओ", "सुनाओ")

    fun hear(said: String): Order {
        val t = plainly(said); if (t.isEmpty()) return Order.Nothing
        val plain = t.replace(Regex("$POLITE$"), "").trim().replace(Regex("^(?:please|can you|could you) "), "").ifEmpty { t }
        FIXED.firstOrNull { it.first.matches(plain) }?.let { return it.second }
        SLEEP.find(plain)?.let { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull()?.takeIf { it in 1..300 }?.let { return Order.Sleep(it) } }
        OPEN.firstOrNull { it.second.matches(plain) }?.let { return Order.Open(it.first) }
        fun of(l: List<Regex>) = l.firstNotNullOfOrNull { it.find(plain)?.groupValues?.get(1)?.trim()?.ifEmpty { null } }
        of(QUEUE)?.let { return Order.Queue(title(it)) }; of(DOWNLOAD)?.let { return Order.Download(title(it)) }
        val named = Named.of(plain); val request = WANT.containsMatchIn(plain) || SONG.containsMatchIn(plain)
        // All of it is talk, so there is no name to look for.
        if (request && named.isEmpty()) { feel(plain, false)?.let { return it }; return if (ANY.containsMatchIn(plain)) Order.Any else Order.Which }
        // "The song called …" says itself that a title comes, whatever mood the title holds.
        if (named.isNotEmpty() && CALLED.containsMatchIn(plain)) return Order.Play(named)
        of(FIND)?.let { return Order.Find(it) }
        val asked = of(PLAY); feel(asked ?: plain, asked != null)?.let { return it }
        // Where the words before or after the name are known, only the rest is looked at.
        return Order.Play(clean(if (asked != null) Named.of(asked).ifEmpty { asked } else if (request && named.isNotEmpty()) named else plain))
    }
    /** What was said without the marks between the words and without her name. */
    private fun plainly(said: String) = Words.key(said).replace(NAME, "").replace(MARKS, " ").trim('.', ' ')
    private val MARKS = Regex("[,;:!?]+ *| {2,}")
    private fun title(q: String) = Named.of(q).ifEmpty { clean(q) }
    /** Other readings of the same words, for when the first finds nothing: a title may itself sound like a request. */
    fun readings(said: String): List<String> { val t = plainly(said); val asked = PLAY.firstNotNullOfOrNull { it.find(t)?.groupValues?.get(1)?.trim()?.ifEmpty { null } }
        // The model may take a word it has never met for talk. Talk everybody knows, taken off both ends, leaves such a word in.
        val bare = t.split(' ').dropWhile { it in TALK }.dropLastWhile { it in TALK }.joinToString(" ")
        return listOfNotNull((hear(said) as? Order.Play)?.query, bare.ifEmpty { null }, asked?.let(::clean), t.ifEmpty { null }).distinct() }
    private val TALK by lazy { FILL + setOf("this", "that", "called", "named", "can", "could", "you", "hear", "listen", "wanna", "give", "get", "find", "venum", "antha", "andha", "indha", "chahiye", "sunna", "வேணும்", "இந்த", "அந்த", "चाहिए") }
    private val WANT = Regex("(?:^| )(?:play|put|want|wanna|need|give|get|find|search|hear|listen|looking|let|like to|love to|podu|podunga|venum|kekanum|ketkanum|thedu|bajao|chalao|lagao|sunao|sunna|chahiye|dhoondo|dhundo|போடு|வேணும்|கேக்கணும்|கேட்கணும்|बजाओ|चलाओ|लगाओ|सुनाओ|सुनना|चाहिए)(?: |$)")
    private val SONG = Regex("(?:^| )(?:song|songs|track|music|paattu|pattu|paatu|gaana|gana|பாட்டு|गाना)(?: |$)")
    private val ANY = Regex("(?:^| )(?:some|something|any|anything|a|music|kuch|koi|ek|oru|ஒரு|ஏதாவது|एक|कोई|कुछ)(?: |$)")
    private val CALLED = Regex("(?:^| )(?:(?:this|that|the|a|one|antha|andha|indha|wo|woh) (?:one )?(?:song|track|paattu|pattu|gaana|gana)|called|named|titled|song name|nu oru|naam ka)(?: |$)")

    /** A mood, when the words are about a mood and not a title that happens to hold one: "party songs" is, "Sad Eyes" by itself is not. */
    private fun feel(t: String, asked: Boolean): Order.Feel? {
        val padded = " $t "; val hit = Mood.entries.flatMap { m -> m.words.map { it to m } }.sortedByDescending { it.first.length }.firstOrNull { (w, _) -> padded.contains(" $w ") || (w.any { it.code > 0x900 } && t.contains(w)) } ?: return null
        val rest = padded.replace(" ${hit.first} ", " ").let { if (hit.first.any { c -> c.code > 0x900 }) it.replace(Regex("${Regex.escape(hit.first)}\\p{M}*\\p{L}*"), " ") else it }
        val words = rest.split(' ').filter { it.isNotEmpty() }; val language = words.firstNotNullOfOrNull { LANGUAGE[it] }; val other = words.filter { it !in FILL && it !in LANGUAGE }
        // "Play sad eyes": a named thing is left over, so it is a title. With "songs" or a feeling around it, it is a mood by somebody.
        val general = words.any { it in FILL } && (words.any { it in PLURAL } || !asked)
        return if (other.isEmpty()) Order.Feel(hit.second, language) else if (general && other.size <= 3) Order.Feel(hit.second, language, other.joinToString(" ")) else null
    }
    private val PLURAL = setOf("songs", "music", "mood", "vibes", "vibe", "gaane", "गाने", "paattu", "பாட்டு", "பாடல்")
    private fun clean(q: String) = q.replace(Regex("^(?:me )?(?:the )?(?:song |track )?(?:called )?"), "").replace(Regex("(?: song| track| paattu| pattu| gaana| பாட்டு| गाना)$"), "").replace(" by ", " ").trim().ifEmpty { q }
}
