package io.github.hexagon.kvick

import android.app.SearchManager
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.BaseColumns
import io.github.hexagon.kvick.core.Candidate
import io.github.hexagon.kvick.core.Target

/**
 * Kvick's results in the phone's own search (Android's global search: Samsung Finder lists apps that offer this).
 * The search app sends what the user types; Kvick answers with its best results, from the rules alone (no model).
 * A tap opens [LaunchActivity] with [ACTION], which runs the result, or opens the box with the text.
 *
 * Only apps with GLOBAL_SEARCH, a permission the system gives its own search apps, may read it (see the manifest):
 * other apps cannot ask Kvick what it knows. Nothing leaves the device.
 */
class SuggestionProvider : ContentProvider() {
    /**
     * Loads the rules in the background when the process starts, so the first answer to the search app is quick:
     * a slow answer may end up under "more results".
     */
    override fun onCreate(): Boolean {
        val c = context ?: return true
        Thread { runCatching { Store.get(c).engine() } }.start()
        return true
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val input = (args?.firstOrNull() ?: uri.lastPathSegment?.takeIf { it != SearchManager.SUGGEST_URI_PATH_QUERY })
            .orEmpty().trim()
        val cursor = MatrixCursor(COLUMNS)
        if (input.isEmpty()) return cursor
        val store = Store.get(context ?: return cursor)
        val icon = "android.resource://${context!!.packageName}/${R.mipmap.ic_launcher}"
        results(store.engine().suggest(input, System.currentTimeMillis())).forEachIndexed { i, c ->
            cursor.addRow(arrayOf<Any>(i, c.title, c.subtitle, icon, ACTION, store.token + c.title, input, SearchManager.SUGGEST_NEVER_MAKE_SHORTCUT))
        }
        return cursor
    }

    override fun getType(uri: Uri) = SearchManager.SUGGEST_MIME_TYPE
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        /**
         * A tap on a result: the input in SearchManager.QUERY, [Store.token] and the result's title in
         * SearchManager.EXTRA_DATA_KEY. Only those who may read this provider get the token.
         */
        const val ACTION = "io.github.hexagon.kvick.SUGGESTION"
        private const val LIMIT = 5

        private val COLUMNS = arrayOf(
            BaseColumns._ID,
            SearchManager.SUGGEST_COLUMN_TEXT_1,
            SearchManager.SUGGEST_COLUMN_TEXT_2,
            SearchManager.SUGGEST_COLUMN_ICON_1,
            SearchManager.SUGGEST_COLUMN_INTENT_ACTION,
            SearchManager.SUGGEST_COLUMN_INTENT_EXTRA_DATA,
            SearchManager.SUGGEST_COLUMN_QUERY,
            SearchManager.SUGGEST_COLUMN_SHORTCUT_ID,
        )

        /**
         * What to show there: not the web search (the search app has its own, and an earlier one can come back
         * through the history), not apps found by name (the search app lists them; a shortcut to one stays), nor what only the box does.
         */
        fun results(all: List<Candidate>): List<Candidate> {
            val web = all.lastOrNull { it.source == Candidate.Source.SEARCH }?.target
            return all.filter {
                it.source != Candidate.Source.SEARCH && it.source != Candidate.Source.APP && it.target != web &&
                    it.target !is Target.AddAlias && it.target !is Target.Notice
            }.take(LIMIT)
        }
    }
}
