package app.funkbrowser

/** ジェスチャーなどに割り当てられる操作。 */
enum class Act(val id: String, val label: String) {
    NONE("NONE", "なし"),
    PREV_TAB("PREV_TAB", "前のタブ"),
    NEXT_TAB("NEXT_TAB", "次のタブ"),
    TAB_LIST("TAB_LIST", "タブ一覧"),
    NEW_TAB("NEW_TAB", "新しいタブ"),
    CLOSE_TAB("CLOSE_TAB", "このタブを閉じる"),
    RELOAD("RELOAD", "更新"),
    BACK("BACK", "戻る"),
    FORWARD("FORWARD", "進む"),
    HOME("HOME", "ホーム"),
    TOP("TOP", "ページの先頭へ"),
    BOTTOM("BOTTOM", "ページの末尾へ"),
    FIND("FIND", "ページ内検索"),
    SHARE("SHARE", "共有"),
    BOOKMARK("BOOKMARK", "ブックマーク切替"),
    DESKTOP("DESKTOP", "PC版サイト切替"),
    MENU("MENU", "メニュー"),
    PASTE_GO("PASTE_GO", "貼り付けて移動"),
    FULLSCREEN("FULLSCREEN", "全画面（バーを隠す）"),
    AREA_BLOCK("AREA_BLOCK", "エリアをブロック");

    companion object {
        fun of(id: String): Act = values().firstOrNull { it.id == id } ?: NONE
    }
}

/** ツールバーに表示できるボタン。 */
val TOOLBAR_BUTTONS: List<Pair<String, String>> = listOf(
    "back" to "戻る",
    "forward" to "進む",
    "home" to "ホーム",
    "newtab" to "新しいタブ",
    "bookmark" to "ブックマーク（★）",
    "library" to "ブックマーク・履歴",
    "tabs" to "タブ一覧"
)
