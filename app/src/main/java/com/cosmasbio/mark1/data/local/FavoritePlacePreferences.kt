package com.cosmasbio.mark1.data.local

import android.content.Context

/** '의사 찾기' 화면에서 즐겨찾기한 장소 목록을 로컬 기기에만 저장한다. */
object FavoritePlacePreferences {
    private const val PREFS_NAME = "favorite_place_prefs"
    private const val KEY_FAVORITES = "favorite_place_keys"

    fun getFavoriteKeys(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_FAVORITES, emptySet())
            ?: emptySet()

    /** [key]의 즐겨찾기 상태를 뒤집고, 토글 후의 상태(즐겨찾기면 true)를 돌려준다. */
    fun toggleFavorite(context: Context, key: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_FAVORITES, emptySet())?.toMutableSet() ?: mutableSetOf()
        val nowFavorite = !current.remove(key)
        if (nowFavorite) current.add(key)
        prefs.edit().putStringSet(KEY_FAVORITES, current).apply()
        return nowFavorite
    }
}
