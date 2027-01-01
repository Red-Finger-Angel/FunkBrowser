package app.funkbrowser

import android.content.Context
import android.content.res.Configuration

/** 画面の配色。テーマ設定とアクセントカラーから決まります。 */
class Palette(val dark: Boolean, val accent: Int) {
    val bg: Int = if (dark) 0xFF121216.toInt() else 0xFFFFFFFF.toInt()
    val bar: Int = if (dark) 0xFF1E1E24.toInt() else 0xFFF3F3F7.toInt()
    val field: Int = if (dark) 0xFF2C2C35.toInt() else 0xFFE4E4EC.toInt()
    val fg: Int = if (dark) 0xFFEDEDF2.toInt() else 0xFF1B1B20.toInt()
    val sub: Int = if (dark) 0xFF9A9AA6.toInt() else 0xFF6B6B78.toInt()
    val divider: Int = if (dark) 0xFF33333C.toInt() else 0xFFD8D8E0.toInt()

    companion object {
        fun from(ctx: Context, prefs: Prefs): Palette {
            val dark = when (prefs.theme) {
                1 -> false
                2 -> true
                else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            }
            return Palette(dark, prefs.accent)
        }
    }
}

val ACCENTS: List<Pair<String, Int>> = listOf(
    "パープル" to 0xFF7C4DFF.toInt(),
    "ブルー" to 0xFF1A73E8.toInt(),
    "ティール" to 0xFF00A99D.toInt(),
    "グリーン" to 0xFF2E9E5B.toInt(),
    "オレンジ" to 0xFFF57C00.toInt(),
    "レッド" to 0xFFE53935.toInt(),
    "ピンク" to 0xFFE91E8C.toInt(),
    "グレー" to 0xFF78788A.toInt()
)
