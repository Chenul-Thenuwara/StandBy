package app.nightstand.i18n

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.util.Locale

/**
 * One language: a dictionary of whole strings, plus regex rules for the strings that carry a
 * number, a city or a song title, so that "Snoozing until 7:10" can become "贪睡至 7:10".
 *
 * Built-in Chinese lives in assets/lang/zh.json; every other language is the same JSON shape and
 * can be downloaded at runtime (see [LanguagePacks]).
 */
class LangPack(
    val code: String,
    val name: String,
    val exact: Map<String, String>,
    val rules: List<Rule>,
) {
    /**
     * One rewrite rule. [groups] lists the capture groups whose text is translated too before it is
     * put back, so a sentence built from smaller pieces ("Today · in 2 hr 5 min", "14h 30m of
     * daylight") can become Chinese in a single pass instead of leaving the pieces in English.
     */
    class Rule(val re: Regex, val replacement: String, val groups: Set<Int> = emptySet())

    fun translate(en: String): String? = translate(en, 0)

    private fun translate(en: String, depth: Int): String? {
        exact[en]?.let { return it }
        if (depth > MAX_NESTING) return null
        for (rule in rules) {
            // A pack is user-supplied JSON, so a rule can be malformed ("$9", trailing "\").
            // A crash here would take the whole screen down; fall through to English instead.
            if (!runCatching { rule.re.matches(en) }.getOrDefault(false)) continue
            val out = runCatching { expand(rule, en, depth) }.getOrNull()
            if (out != null) return out
        }
        return null
    }

    /** Applies [rule] to [en], translating the groups the rule marked as text of their own. */
    private fun expand(rule: Rule, en: String, depth: Int): String {
        if (rule.groups.isEmpty()) return rule.re.replaceFirst(en, rule.replacement)
        val m = rule.re.find(en) ?: return en
        val rep = rule.replacement
        val sb = StringBuilder(rep.length + 16)
        var i = 0
        while (i < rep.length) {
            val c = rep[i]
            when {
                c == '\\' -> {
                    if (i + 1 < rep.length) sb.append(rep[i + 1])
                    i += 2
                }
                c == '$' -> {
                    var j = i + 1
                    var num = 0
                    var end: Int
                    if (j < rep.length && rep[j] == '{') {
                        val close = rep.indexOf('}', j)
                        num = rep.substring(j + 1, close).toIntOrNull() ?: -1
                        end = close + 1
                    } else {
                        while (j < rep.length && rep[j].isDigit()) {
                            num = num * 10 + (rep[j] - '0')
                            j++
                        }
                        end = j
                    }
                    val text = if (num == 0) m.value else m.groupValues.getOrElse(num) { "" }
                    sb.append(if (num in rule.groups) translateDeeper(text, depth) else text)
                    i = end
                }
                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun translateDeeper(text: String, depth: Int): String {
        if (text.isEmpty() || depth >= MAX_NESTING) return text
        return translate(text, depth + 1) ?: text
    }

    companion object {
        /** How many times one label may be re-translated through a rule's own captures. */
        private const val MAX_NESTING = 3

        /** Longer patterns than this are rejected: they are never needed for a label. */
        private const val MAX_PATTERN_LEN = 200

        fun parse(json: String): LangPack {
            val o = JSONObject(json)
            val map = HashMap<String, String>()
            o.optJSONObject("exact")?.let { m ->
                val keys = m.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    map[k] = m.optString(k)
                }
            }
            val rules = ArrayList<Rule>()
            o.optJSONArray("rules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val pair = arr.optJSONArray(i) ?: continue
                    val pattern = pair.optString(0)
                    if (pattern.isEmpty()) continue
                    // Rules run synchronously on the UI thread for every label, so one pattern that
                    // can backtrack for minutes would freeze the screen. A downloaded pack must not
                    // be able to do that; the check lives here so [Lang.init] is covered too.
                    if (riskyPattern(pattern)) continue
                    val re = runCatching { Regex(pattern) }.getOrNull() ?: continue
                    val replacement = pair.optString(1)
                    // Skip rules whose replacement can never apply: better a missing translation
                    // than a rule that throws once the language is selected.
                    if (badReplacement(re, replacement)) continue
                    val groups = HashSet<Int>()
                    pair.optJSONArray(2)?.let { g ->
                        for (k in 0 until g.length()) groups += g.optInt(k)
                    }
                    rules += Rule(re, replacement, groups)
                }
            }
            return LangPack(
                code = o.optString("code", "en"),
                name = o.optString("name", o.optString("code", "en")),
                exact = map,
                rules = rules,
            )
        }

        /**
         * True when [replacement] would throw when applied to [re]: a `$n` pointing past the
         * pattern's group count, a bare `$`, or a trailing backslash.
         */
        fun badReplacement(re: Regex, replacement: String): Boolean {
            val groups = runCatching { re.toPattern().matcher("").groupCount() }.getOrDefault(0)
            var i = 0
            while (i < replacement.length) {
                when (replacement[i]) {
                    '\\' -> {
                        if (i + 1 >= replacement.length) return true
                        i += 2
                    }
                    '$' -> {
                        var j = i + 1
                        if (j >= replacement.length) return true
                        if (replacement[j] == '{') {
                            val end = replacement.indexOf('}', j)
                            if (end < 0) return true
                            val num = replacement.substring(j + 1, end).toIntOrNull()
                            if (num == null || num !in 0..groups) return true
                            i = end + 1
                        } else {
                            var num = 0
                            var any = false
                            while (j < replacement.length && replacement[j].isDigit()) {
                                num = num * 10 + (replacement[j] - '0')
                                j++
                                any = true
                            }
                            if (!any || num > groups) return true
                            i = j
                        }
                    }
                    else -> i++
                }
            }
            return false
        }

        /**
         * True for a pattern that a label could make backtrack catastrophically: over-long, a
         * quantified group that contains a quantifier of its own ("(a+)+", "(\\w*)*", "(\\d{2,}){3}"),
         * or unbalanced parentheses.
         */
        fun riskyPattern(pattern: String): Boolean {
            if (pattern.length > MAX_PATTERN_LEN) return true
            val open = ArrayList<Boolean>() // per open group: does its body contain a quantifier?
            var i = 0
            var inClass = false
            while (i < pattern.length) {
                val c = pattern[i]
                when {
                    c == '\\' -> i += 2 // the escaped character is an atom, never a metacharacter
                    inClass -> {
                        if (c == ']') inClass = false
                        i++
                    }
                    c == '[' -> {
                        inClass = true
                        i++
                    }
                    c == '(' -> {
                        open.add(false)
                        i++
                    }
                    c == ')' -> {
                        if (open.isEmpty()) return true
                        val inner = open.removeAt(open.size - 1)
                        i++
                        if (inner && quantificationEnd(pattern, i) >= 0) return true
                    }
                    c == '*' || c == '+' -> {
                        if (open.isNotEmpty()) open[open.size - 1] = true
                        i++
                    }
                    c == '{' -> {
                        val end = quantificationEnd(pattern, i)
                        if (end < 0) i++ else {
                            if (open.isNotEmpty()) open[open.size - 1] = true
                            i = end
                        }
                    }
                    else -> i++
                }
            }
            return open.isNotEmpty()
        }

        /** End index (exclusive) of a quantifier starting at [start], or -1 when there is none. */
        private fun quantificationEnd(pattern: String, start: Int): Int {
            if (start >= pattern.length) return -1
            return when (pattern[start]) {
                '*', '+' -> start + 1
                '{' -> {
                    val close = pattern.indexOf('}', start)
                    if (close < 0) -1 else {
                        val body = pattern.substring(start + 1, close)
                        if (body.matches(Regex("""\d+(,\d*)?"""))) close + 1 else -1
                    }
                }
                else -> -1
            }
        }

        fun toJson(pack: LangPack): String {
            val o = JSONObject()
            o.put("code", pack.code)
            o.put("name", pack.name)
            val m = JSONObject()
            pack.exact.forEach { (k, v) -> m.put(k, v) }
            o.put("exact", m)
            val arr = JSONArray()
            pack.rules.forEach { r ->
                val one = JSONArray().put(r.re.pattern).put(r.replacement)
                if (r.groups.isNotEmpty()) {
                    one.put(JSONArray().apply { r.groups.sorted().forEach { put(it) } })
                }
                arr.put(one)
            }
            o.put("rules", arr)
            return o.toString()
        }
    }
}

/**
 * The app's language. [code] is Compose state, so every screen that calls [T] redraws the moment
 * the language changes — no restart needed.
 */
object Lang {
    const val EN = "en"
    const val ZH = "zh"

    private const val PREFS = "language"
    private const val KEY_CODE = "code"

    var code by mutableStateOf(if (Locale.getDefault().language == "zh") ZH else EN)
        private set

    /** Every language the app can show right now: built in, plus whatever was downloaded. */
    var packs by mutableStateOf<Map<String, LangPack>>(emptyMap())
        private set

    private var appContext: Context? = null

    fun init(ctx: Context) {
        val app = ctx.applicationContext
        appContext = app
        val loaded = LinkedHashMap<String, LangPack>()
        loaded[EN] = LangPack(EN, "English", emptyMap(), emptyList())
        readAsset(app, ZH)?.let { loaded[ZH] = it }
        LanguagePacks.installed(app).forEach { loaded[it.code] = it }
        packs = loaded
        val saved = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CODE, null)
        code = when {
            saved != null && loaded.containsKey(saved) -> saved
            Locale.getDefault().language == "zh" -> ZH
            else -> EN
        }
    }

    fun set(ctx: Context, newCode: String) {
        if (newCode == code && packs.containsKey(newCode)) return
        code = newCode
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_CODE, newCode).apply()
    }

    /** Called after a language pack is downloaded, so it shows up in the list straight away. */
    fun refresh(ctx: Context, pack: LangPack) {
        packs = packs + (pack.code to pack)
    }

    fun name(of: String): String = packs[of]?.name ?: of

    /** The locale used for dates, numbers and the system's own pickers. */
    fun locale(): Locale = when {
        code == ZH -> Locale.SIMPLIFIED_CHINESE
        packs.containsKey(code) -> Locale.forLanguageTag(code)
        else -> Locale.getDefault()
    }

    fun isZh(): Boolean = code == ZH

    /** True while the chosen language is not English, i.e. when [T] has work to do. */
    fun translating(): Boolean = code != EN

    /**
     * Translates one English string. Unknown strings fall through unchanged, so wrapping a
     * string here is always safe: an untranslated label simply stays English.
     */
    fun T(en: String): String {
        val current = code
        if (current == EN) return en
        return packs[current]?.translate(en) ?: en
    }

    /** For the date patterns: Chinese wants the order M月d日, not d MMMM. */
    fun pattern(p: String): String = if (!isZh()) p else when (p) {
        "EEEE, d MMMM" -> "M月d日 EEEE"
        "EEEE, d MMM" -> "M月d日 EEEE"
        "EEE, d MMMM" -> "M月d日 EEE"
        "EEE d MMMM" -> "M月d日 EEE"
        "EEEE" -> "EEEE"
        "EEE" -> "EEE"
        "MMMM yyyy" -> "yyyy年M月"
        "MMMM" -> "M月"
        "MMM" -> "M月"
        "d MMMM" -> "M月d日"
        else -> p
    }

    private fun readAsset(ctx: Context, code: String): LangPack? = try {
        val text = ctx.assets.open("lang/$code.json").bufferedReader().use { it.readText() }
        LangPack.parse(text)
    } catch (_: Throwable) {
        null
    }
}

/** Languages that can be downloaded while the app is running. */
object LanguagePacks {

    /** Where the built-in "more languages" list lives. Point it at any JSON you like. */
    const val DEFAULT_CATALOG = "https://nightstand.dev/lang/index.json"

    private const val MAX_BYTES = 2 * 1024 * 1024

    data class Entry(val code: String, val name: String, val url: String)

    fun dir(ctx: Context): File = File(ctx.applicationContext.filesDir, "lang").apply { mkdirs() }

    fun installed(ctx: Context): List<LangPack> = try {
        dir(ctx).listFiles { f -> f.isFile && f.name.endsWith(".json") }
            .orEmpty()
            .sortedBy { it.name }
            .mapNotNull { f ->
                runCatching { LangPack.parse(f.readText()) }.getOrNull()
                    ?.takeIf {
                        validCode(it.code) && (it.exact.isNotEmpty() || it.rules.isNotEmpty())
                    }
            }
    } catch (_: Throwable) {
        emptyList()
    }

    /** A pack code is also a file name, so it has to be a plain BCP-47-ish tag: ja, zh-Hant. */
    fun validCode(code: String): Boolean =
        Regex("^[A-Za-z]{2,8}(-[A-Za-z0-9]{2,8}){0,2}$").matches(code)

    fun install(ctx: Context, json: String): LangPack {
        val pack = LangPack.parse(json)
        require(pack.code.isNotBlank()) { "missing code" }
        require(pack.code != Lang.EN) { "English is built in" }
        require(validCode(pack.code)) { "invalid language code" }
        if (pack.exact.isEmpty() && pack.rules.isEmpty()) error("empty language pack")
        val dir = dir(ctx)
        val file = File(dir, "${pack.code}.json")
        // Belt and braces: even a code that passes the regex must land inside files/lang.
        require(file.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
            "invalid language code"
        }
        file.writeText(json)
        return pack
    }

    fun remove(ctx: Context, code: String) {
        File(dir(ctx), "$code.json").delete()
    }

    /** index.json: {"packs":[{"code":"ja","name":"日本語","url":"https://…/ja.json"}]} */
    fun parseCatalog(json: String, base: String? = null): List<Entry> {
        val root = JSONObject(json)
        val arr = root.optJSONArray("packs") ?: JSONArray()
        val out = ArrayList<Entry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val code = o.optString("code")
            if (code.isBlank()) continue
            var url = o.optString("url")
            if (url.isBlank()) url = o.optString("file")
            if (url.isBlank()) continue
            if (base != null && !url.startsWith("http")) url = base + "/" + url
            out += Entry(code, o.optString("name", code), url)
        }
        return out
    }

    /** Small, dependency-free downloader: size-capped, UTF-8, with a timeout. */
    fun fetch(url: String): String {
        val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Nightstand-Android/1.0")
            setRequestProperty("Accept", "application/json, text/plain, */*")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            // Stream the body so an oversized response is rejected without being buffered whole.
            val bytes = conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    total += read
                    if (total > MAX_BYTES) error("too large")
                    out.write(chunk, 0, read)
                }
                out.toByteArray()
            }
            return String(bytes, Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }
}
/** Shorthand so screens can write "Settings" instead of Lang."Settings". */
fun T(en: String): String = Lang.T(en)
