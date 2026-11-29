package com.secretshopcat

import android.content.Context

class Settings(context: Context) {
    private val p = context.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    fun itemOn(item: Item) = p.getBoolean("item_${item.key}", item.default)
    fun setItem(item: Item, on: Boolean) = p.edit().putBoolean("item_${item.key}", on).apply()

    var refreshes: Int
        get() = p.getInt("refreshes", 100)
        set(v) = p.edit().putInt("refreshes", v.coerceIn(1, 9999)).apply()

    /** True when the game UI is stretched over the whole screen instead of a centred 16:9 area. */
    var stretch: Boolean
        get() = p.getBoolean("stretch", false)
        set(v) = p.edit().putBoolean("stretch", v).apply()

    var slow: Boolean
        get() = p.getBoolean("slow", false)
        set(v) = p.edit().putBoolean("slow", v).apply()
}
