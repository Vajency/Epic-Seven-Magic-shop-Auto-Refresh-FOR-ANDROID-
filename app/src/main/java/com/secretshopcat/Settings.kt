package com.secretshopcat

import android.content.Context

class Settings(context: Context) {
    private val p = context.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    fun itemOn(item: Item) = p.getBoolean("item_${item.key}", item.default)
    fun setItem(item: Item, on: Boolean) = p.edit().putBoolean("item_${item.key}", on).apply()

    /** Skystones to spend (3 per refresh). Older installs keep the number of refreshes they had. */
    var stones: Int
        get() = p.getInt("stones", p.getInt("refreshes", 100) * REFRESH_COST)
        set(v) = p.edit().putInt("stones", v.coerceIn(REFRESH_COST, 999_999)).apply()

    /** True when the game UI is stretched over the whole screen instead of a centred 16:9 area. */
    var stretch: Boolean
        get() = p.getBoolean("stretch", false)
        set(v) = p.edit().putBoolean("stretch", v).apply()

    /** Chosen language code; null until the person picks one on first launch. */
    var lang: String?
        get() = p.getString("lang", null)
        set(v) = p.edit().putString("lang", v).apply()

    /** Works out by itself whether the game is stretched over the whole screen. */
    var auto: Boolean
        get() = p.getBoolean("auto", true)
        set(v) = p.edit().putBoolean("auto", v).apply()

    /** Optional goals: stop after this many bookmarks / medals bought in a run (0 = no goal). */
    var goalBookmark: Int
        get() = p.getInt("goal_bookmark", 0)
        set(v) = p.edit().putInt("goal_bookmark", v.coerceIn(0, 999_999)).apply()
    var goalMedal: Int
        get() = p.getInt("goal_medal", 0)
        set(v) = p.edit().putInt("goal_medal", v.coerceIn(0, 999_999)).apply()

    /** Where the floating panel was left (-1 = never moved). */
    var panelX: Int
        get() = p.getInt("panel_x", -1)
        set(v) = p.edit().putInt("panel_x", v).apply()
    var panelY: Int
        get() = p.getInt("panel_y", -1)
        set(v) = p.edit().putInt("panel_y", v).apply()

    // totals over every run
    val lifeRefreshes: Long get() = p.getLong("life_refreshes", 0L)
    val lifeBookmarks: Long get() = p.getLong("life_bookmarks", 0L)
    val lifeMedals: Long get() = p.getLong("life_medals", 0L)
    val lifeGold: Long get() = p.getLong("life_gold", 0L)

    fun addLifetime(refreshes: Int, bookmarks: Int, medals: Int, gold: Int) {
        p.edit()
            .putLong("life_refreshes", lifeRefreshes + refreshes)
            .putLong("life_bookmarks", lifeBookmarks + bookmarks)
            .putLong("life_medals", lifeMedals + medals)
            .putLong("life_gold", lifeGold + gold)
            .apply()
    }

    fun resetLifetime() {
        p.edit().remove("life_refreshes").remove("life_bookmarks").remove("life_medals").remove("life_gold").apply()
    }

    var slow: Boolean
        get() = p.getBoolean("slow", false)
        set(v) = p.edit().putBoolean("slow", v).apply()
}
