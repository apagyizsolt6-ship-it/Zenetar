package hu.csalad.zenetar.data

import java.text.Normalizer
import java.util.Locale

/** Kisbetűs, ékezet nélküli alak, hogy a "retro" a "retró"-t is megtalálja. */
fun String.searchable(): String =
    Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }

fun Track.matches(query: String): Boolean {
    val text = "$title $artist $album".searchable()
    return query.searchable().split(' ').filter { it.isNotBlank() }.all { it in text }
}

private val hungarianWords = setOf(
    "az", "és", "egy", "nem", "hogy", "már", "még", "én", "kell", "volt", "minden",
    "csak", "vagy", "vagyok", "szeretlek", "szerelem", "nélkül", "nincs", "mert", "lesz", "ez"
)

private val hungarianArtists = setOf(
    "omega", "lgt", "locomotiv gt", "republic", "edda", "edda muvek", "illes", "metro",
    "neoton", "neoton familia", "hungaria", "fenyo miklos", "bikini", "kft", "skorpio",
    "piramis", "karthago", "v'moto-rock", "v-moto-rock", "r-go", "korda gyorgy", "zambo jimmy",
    "charlie", "demjen ferenc", "bergendy", "koncz zsuzsa", "zorn", "zoran", "kovacs kati",
    "cserhati zsuzsa", "presser gabor", "balazs fecó", "ákos", "akos", "bonanza banzai",
    "apostol", "generál", "general", "soltesz rezso", "szucs judith", "dolly roll", "first emotion",
    "back ii black", "ganxsta zolee", "animal cannibals", "v-tech", "happy gang", "hip hop boyz",
    "ufo", "tnt", "romantic", "groovehouse", "crystal", "nox", "unique", "zsedenyi adrienn",
    "rapulok", "kozmix", "soho party", "dj dominique", "quimby", "kispal es a borz", "tankcsapda",
    "hooligans", "magna cum laude", "beatrice", "p. mobil", "p. box", "azahriah", "halott penz",
    "wellhello", "punnany massif"
).mapTo(HashSet()) { it.searchable() }

/** Becslés a címből és az előadóból. Ha téved, a zene szerkesztésénél átállítható. */
fun looksHungarian(title: String, artist: String): Boolean {
    if (artist.searchable().trim() in hungarianArtists) return true
    val text = "$title $artist".lowercase(Locale.ROOT)
    if (text.any { it == 'ő' || it == 'ű' }) return true
    return text.split(Regex("[^\\p{L}]+")).any { it in hungarianWords }
}

fun Track.group(currentYear: Int): Group {
    manualGroup?.let { return it }
    val y = year ?: return Group.NONE
    return when {
        y >= currentYear - 2 -> Group.FRESH
        y < 2010 && looksHungarian(title, artist) -> Group.HU_RETRO
        y < 2010 -> Group.INT_RETRO
        else -> Group.NONE
    }
}

/** "03. Előadó - Cím.mp3" → (Előadó, Cím) */
fun namesFromFile(fileName: String): Pair<String, String> {
    val base = fileName.substringBeforeLast('.')
        .replace('_', ' ')
        .replace(Regex("""^\s*\d{1,3}\s*[.\-)]\s*"""), "")
        .trim()
    val parts = base.split(Regex("""\s+[-–]\s+"""), limit = 2)
    return if (parts.size == 2) parts[0].trim() to parts[1].trim() else "" to base
}

private val unknownNames = setOf("", "<unknown>", "unknown", "unknown artist", "ismeretlen előadó")

fun String?.realName(): String =
    this?.trim()?.takeIf { it.lowercase(Locale.ROOT) !in unknownNames }.orEmpty()

fun parseYear(text: String?): Int? =
    text?.let { Regex("""(19|20)\d{2}""").find(it)?.value?.toInt() }

private val audioTypes = mapOf(
    "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac", "flac" to "audio/flac",
    "ogg" to "audio/ogg", "opus" to "audio/ogg", "wav" to "audio/x-wav"
)

/** A fájlnév alapján a zene típusa, vagy null, ha nem zene. */
fun audioType(fileName: String): String? =
    audioTypes[fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)]

/** Mappa- és tiltott karakterek nélküli fájlnév. */
fun safeFileName(name: String): String =
    name.substringAfterLast('/').substringAfterLast('\\')
        .replace(Regex("""[\x00-\x1f:*?"<>|]"""), "_")
        .trim().trimStart('.').takeLast(120).ifBlank { "zene.mp3" }

fun formatTime(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = (seconds % 60).toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$s" else "$m:$s"
}

/** Az elemet a from helyről a to helyre teszi. */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices || from == to) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

private val entities = mapOf("amp" to "&", "quot" to "\"", "apos" to "'", "lt" to "<", "gt" to ">", "nbsp" to " ")

/** A netes listákban kódolva érkező jelek, például &amp; vagy &#039; */
fun String.unescaped(): String = Regex("&(#x?[0-9a-fA-F]{1,6}|[a-z]{2,5});").replace(this) { match ->
    val code = match.groupValues[1]
    val number = when {
        code.startsWith("#x") -> code.drop(2).toIntOrNull(16)
        code.startsWith("#") -> code.drop(1).toIntOrNull()
        else -> null
    }
    when {
        number != null && Character.isValidCodePoint(number) && number > 0 -> String(Character.toChars(number))
        else -> entities[code] ?: match.value
    }
}
