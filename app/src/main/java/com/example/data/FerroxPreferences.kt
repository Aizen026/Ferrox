package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AccentPalette
import com.example.model.RowDensity
import com.example.model.SortField
import com.example.model.SortOrder
import com.example.model.ThemeMode
import com.example.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ferroxDataStore: DataStore<Preferences> by preferencesDataStore(name = "ferrox_prefs")

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentPalette: AccentPalette = AccentPalette.COPPER,
    val rowDensity: RowDensity = RowDensity.COMFORTABLE,
    val viewMode: ViewMode = ViewMode.LIST,
    val sortField: SortField = SortField.NAME,
    val sortOrder: SortOrder = SortOrder.ASC,
    val foldersFirst: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val confirmBeforeDelete: Boolean = true,
    val useTrashBin: Boolean = true,
    val bookmarks: Set<String> = emptySet(),
    val safTreeUris: Set<String> = emptySet()
)

class FerroxPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val ROW_DENSITY = stringPreferencesKey("row_density")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val FOLDERS_FIRST = booleanPreferencesKey("folders_first")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val CONFIRM_DELETE = booleanPreferencesKey("confirm_delete")
        val USE_TRASH_BIN = booleanPreferencesKey("use_trash_bin")
        val BOOKMARKS = stringSetPreferencesKey("bookmarks")
        val SAF_TREE_URIS = stringSetPreferencesKey("saf_tree_uris")
    }

    val preferencesFlow: Flow<UserPreferences> = context.ferroxDataStore.data.map { prefs ->
        UserPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            accentPalette = prefs[Keys.ACCENT_PALETTE]?.let { runCatching { AccentPalette.valueOf(it) }.getOrNull() }
                ?: AccentPalette.COPPER,
            rowDensity = prefs[Keys.ROW_DENSITY]?.let { runCatching { RowDensity.valueOf(it) }.getOrNull() }
                ?: RowDensity.COMFORTABLE,
            viewMode = prefs[Keys.VIEW_MODE]?.let { runCatching { ViewMode.valueOf(it) }.getOrNull() }
                ?: ViewMode.LIST,
            sortField = prefs[Keys.SORT_FIELD]?.let { runCatching { SortField.valueOf(it) }.getOrNull() }
                ?: SortField.NAME,
            sortOrder = prefs[Keys.SORT_ORDER]?.let { runCatching { SortOrder.valueOf(it) }.getOrNull() }
                ?: SortOrder.ASC,
            foldersFirst = prefs[Keys.FOLDERS_FIRST] ?: true,
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN] ?: false,
            confirmBeforeDelete = prefs[Keys.CONFIRM_DELETE] ?: true,
            useTrashBin = prefs[Keys.USE_TRASH_BIN] ?: true,
            bookmarks = prefs[Keys.BOOKMARKS] ?: emptySet(),
            safTreeUris = prefs[Keys.SAF_TREE_URIS] ?: emptySet()
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.ferroxDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentPalette(palette: AccentPalette) {
        context.ferroxDataStore.edit { it[Keys.ACCENT_PALETTE] = palette.name }
    }

    suspend fun setRowDensity(density: RowDensity) {
        context.ferroxDataStore.edit { it[Keys.ROW_DENSITY] = density.name }
    }

    suspend fun setViewMode(mode: ViewMode) {
        context.ferroxDataStore.edit { it[Keys.VIEW_MODE] = mode.name }
    }

    suspend fun setSort(field: SortField, order: SortOrder) {
        context.ferroxDataStore.edit {
            it[Keys.SORT_FIELD] = field.name
            it[Keys.SORT_ORDER] = order.name
        }
    }

    suspend fun setFoldersFirst(enabled: Boolean) {
        context.ferroxDataStore.edit { it[Keys.FOLDERS_FIRST] = enabled }
    }

    suspend fun setShowHidden(enabled: Boolean) {
        context.ferroxDataStore.edit { it[Keys.SHOW_HIDDEN] = enabled }
    }

    suspend fun setConfirmBeforeDelete(enabled: Boolean) {
        context.ferroxDataStore.edit { it[Keys.CONFIRM_DELETE] = enabled }
    }

    suspend fun setUseTrashBin(enabled: Boolean) {
        context.ferroxDataStore.edit { it[Keys.USE_TRASH_BIN] = enabled }
    }

    suspend fun toggleBookmark(path: String) {
        context.ferroxDataStore.edit { prefs ->
            val current = prefs[Keys.BOOKMARKS]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(path)) current.remove(path)
            prefs[Keys.BOOKMARKS] = current
        }
    }

    suspend fun addSafTreeUri(uriString: String) {
        context.ferroxDataStore.edit { prefs ->
            val current = prefs[Keys.SAF_TREE_URIS]?.toMutableSet() ?: mutableSetOf()
            current.add(uriString)
            prefs[Keys.SAF_TREE_URIS] = current
        }
    }

    suspend fun removeSafTreeUri(uriString: String) {
        context.ferroxDataStore.edit { prefs ->
            val current = prefs[Keys.SAF_TREE_URIS]?.toMutableSet() ?: mutableSetOf()
            current.remove(uriString)
            prefs[Keys.SAF_TREE_URIS] = current
        }
    }
}
