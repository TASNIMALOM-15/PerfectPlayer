package dev.anilbeesetti.nextplayer.core.ui.identity

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import dev.anilbeesetti.nextplayer.core.ui.R

/** Launcher icon (via activity-alias) and the user's own name for the app. */
object AppIdentity {
    data class Choice(val id: String, val background: Int, val foreground: Int, val icon: Int)

    val choices = listOf(
        Choice("midnight", R.drawable.ic_alt_midnight_bg, R.drawable.ic_alt_midnight_fg, R.drawable.ic_alt_midnight),
        Choice("sunset", R.drawable.ic_alt_sunset_bg, R.drawable.ic_alt_sunset_fg, R.drawable.ic_alt_sunset),
        Choice("ocean", R.drawable.ic_alt_ocean_bg, R.drawable.ic_alt_ocean_fg, R.drawable.ic_alt_ocean),
        Choice("violet", R.drawable.ic_alt_violet_bg, R.drawable.ic_alt_violet_fg, R.drawable.ic_alt_violet),
        Choice("mono", R.drawable.ic_alt_mono_bg, R.drawable.ic_alt_mono_fg, R.drawable.ic_alt_mono),
        Choice("emerald", R.drawable.ic_alt_emerald_bg, R.drawable.ic_alt_emerald_fg, R.drawable.ic_alt_emerald),
    )

    private const val ALIAS = "dev.anilbeesetti.nextplayer.icon."
    private fun prefs(context: Context) = context.getSharedPreferences("app_identity", Context.MODE_PRIVATE)

    val names = listOf("PERFECT player", "PLAYit", "VidPlay")

    fun nameIndex(context: Context): Int = prefs(context).getInt("name_index", 0).coerceIn(names.indices)

    fun name(context: Context): String = names[nameIndex(context)]

    fun icon(context: Context): String = prefs(context).getString("icon", "original") ?: "original"

    /** Every name and icon pair is its own activity-alias; exactly one is enabled. */
    fun apply(context: Context, icon: String, nameIndex: Int) {
        val icons = listOf("original") + choices.map { it.id }
        val target = "n${nameIndex}_$icon"
        val all = names.indices.flatMap { index -> icons.map { "n${index}_$it" } }
        // Enable the new alias first so there is always one launcher entry.
        (listOf(target) + (all - target)).forEach {
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context.packageName, ALIAS + it),
                if (it == target) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                },
                PackageManager.DONT_KILL_APP,
            )
        }
        prefs(context).edit().putString("icon", icon).putInt("name_index", nameIndex).apply()
    }
}
