package io.github.burnout293.core.data

import androidx.annotation.DrawableRes
import io.github.burnout293.core.R

/** The apps of the family. */
enum class Member(val pkg: String, val repository: String, val what: String, @param:DrawableRes val icon: Int, /** Another file exists, without what some phones refuse. */ val light: Boolean = false) {
    LAUNCHER("io.github.burnout293.launcher", "burnout293/Sindry-Launcher", "L’écran d’accueil à ta façon.", R.drawable.m_launcher, light = true),
    WALLPAPERS("io.github.burnout293.wallpapers", "burnout293/Sindry-Wallpapers", "Vidéos, GIF et scènes animées en fond d’écran.", R.drawable.m_wallpapers),
    NEWS("io.github.burnout293.news", "burnout293/Sindry-News", "Les actualités que tu veux lire.", R.drawable.m_news),
    EXPLORER("io.github.burnout293.explorer", "burnout293/Sindry-Explorer", "Les fichiers du téléphone, du PC, du réseau et du cloud.", R.drawable.m_explorer),
    ICON_PACK("io.github.burnout293.iconpack", "burnout293/Sindry-Icon-Pack", "Des icônes en contour blanc pour l’écran d’accueil.", R.drawable.m_icon_pack),

    /** Always last: installing it closes this app, and what would come after. */
    CORE("io.github.burnout293.core", "burnout293/Sindry-Core", "Cette appli.", R.drawable.ic_launcher_foreground);

    /** In the names of its files and in the backups: never changes. */
    val id = name.lowercase().replace('_', '-')
    val short = name.split('_').joinToString(" ") { it.lowercase().replaceFirstChar(Char::uppercase) }
    val title = "Sindry $short"
}

const val LIGHT = "-legere"
