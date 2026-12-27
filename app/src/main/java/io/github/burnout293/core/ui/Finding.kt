package io.github.burnout293.core.ui

import androidx.annotation.DrawableRes
import io.github.burnout293.core.R
import java.text.Normalizer

/** The pages of the settings, in their order. [common]: the same in all the apps of the family. */
enum class Topic(val title: String, @param:DrawableRes val glyph: Int, val common: Boolean = true) {
    SETUP("Mise en route", R.drawable.g_check, common = false),
    DIAGNOSTIC("Diagnostic", R.drawable.g_activity, common = false),
    LOOK("Apparence", R.drawable.g_palette),
    TILE("Tuile rapide", R.drawable.g_layout_grid),
    UPDATES("Mises à jour", R.drawable.g_refresh_cw),
    BACKUP("Sauvegarde", R.drawable.g_upload),
    ABOUT("À propos", R.drawable.g_info),
}

/** The titles inside the pages: the search leads to them. */
object Part {
    const val COLOR = "Couleur"
    const val SHARED = "Toutes les applis"
    const val TILE_DOES = "Ce qu’elle fait"
    const val MODE = "Comportement"
    const val SEARCH = "Recherche"
    const val RELAY = "Les autres applis"
    const val NEWS = "Nouveautés de cette version"
    const val INSIDE = "Dans le fichier"
    const val PRIVACY = "Vie privée"
    const val PARTS = "Composants et licences"
}

/** A place the search can lead to: the names of the settings that are there, then the words of the explanations. */
private class Spot(val topic: Topic, val part: String, val names: List<String> = emptyList(), val words: String = "")

private val SPOTS = listOf(
    Spot(Topic.SETUP, Topic.SETUP.title, listOf("Installer des applis", "Notifications", "Ajouter la tuile rapide"), "accord autorisation annoncer les nouvelles versions volet"),
    Spot(Topic.DIAGNOSTIC, Topic.DIAGNOSTIC.title, listOf("Copier le rapport", "Effacer les plantages"), "état erreur bug version de chaque appli"),
    Spot(Topic.LOOK, Topic.LOOK.title, listOf("Verre flouté", "Encre", "Couleurs du fond"), "style thème fond d’écran flou bleu nuit"),
    Spot(Topic.LOOK, Part.COLOR, listOf("Couleur"), "bleu turquoise vert orange rose violet fond d’écran"),
    Spot(Topic.LOOK, Part.SHARED, listOf("Même apparence pour toutes les applis"), "style commun"),
    Spot(Topic.TILE, Topic.TILE.title, listOf("Ajouter la tuile"), "MàJ Sindry volet d’Android"),
    Spot(Topic.TILE, Part.TILE_DOES, words = "appui long installe cherche"),
    Spot(Topic.UPDATES, Part.MODE, listOf("Automatique", "Prévenir", "Ne rien faire", "Utiliser les données mobiles"), "wi-fi une fois par jour écran éteint confirmation"),
    Spot(Topic.UPDATES, Part.SEARCH, listOf("Vérifier maintenant"), "dernière recherche github"),
    Spot(Topic.UPDATES, Part.RELAY, words = "relais un seul réglage"),
    Spot(Topic.UPDATES, Part.NEWS, words = "notes version installée"),
    Spot(Topic.BACKUP, Topic.BACKUP.title, listOf("Exporter", "Restaurer"), "fichier autre téléphone réglages"),
    Spot(Topic.BACKUP, Part.INSIDE, words = "mot de passe clé jeton réglages"),
    Spot(Topic.ABOUT, Topic.ABOUT.title, listOf("Page sur GitHub"), "version code"),
    Spot(Topic.ABOUT, Part.PRIVACY, words = "github internet compte publicité"),
    Spot(Topic.ABOUT, Part.PARTS, words = "lucide archivo androidx kotlin"),
)

/** What the search shows: [name], in [part] of [topic]. */
data class Found(val topic: Topic, val part: String, val name: String)

/** Without accents, capitals nor hyphens: "wifi" finds "Wi-Fi". */
private fun flat(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().replace('’', '\'').replace(Regex("(\\w)-(?=\\w)"), "$1")

/** All that the search can show for a page. */
internal fun promised(topic: Topic) = SPOTS.filter { it.topic == topic }.flatMap { spot -> (spot.names + spot.part).map { Found(topic, spot.part, it) } }

/** Pages first, then the titles inside them, the settings, and last what is only explained. */
internal fun find(asked: String): List<Found> {
    val key = flat(asked.trim())
    if (key.isEmpty()) return Topic.entries.map { Found(it, it.title, it.title) }

    /** Lower is better; null when it is not there. The start of a word counts more than its middle. */
    fun rank(weight: Int, text: String): Int? {
        val flat = flat(text)
        val at = flat.indexOf(key)
        return if (at < 0) null else if (at == 0 || !flat[at - 1].isLetterOrDigit()) weight else weight + 1
    }

    val all = mutableListOf<Pair<Int, Found>>()
    Topic.entries.forEach { topic -> rank(0, topic.title)?.let { all += it to Found(topic, topic.title, topic.title) } }
    SPOTS.forEach { spot ->
        rank(2, spot.part)?.let { all += it to Found(spot.topic, spot.part, spot.part) }
        val names = spot.names.mapNotNull { name -> rank(4, name)?.let { it to Found(spot.topic, spot.part, name) } }
        all += names
        if (names.isEmpty()) rank(8, spot.words)?.let { all += it to Found(spot.topic, spot.part, spot.part) }
    }
    return all.sortedBy { it.first }.map { it.second }.distinctBy { it.topic to it.name }
}
