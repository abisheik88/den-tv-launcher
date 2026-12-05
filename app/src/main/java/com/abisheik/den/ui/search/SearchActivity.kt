package com.abisheik.den.ui.search

import android.app.Activity
import android.app.SearchManager
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.imageLoader
import com.abisheik.den.DenApp
import com.abisheik.den.R
import com.abisheik.den.apps.AppEntry
import com.abisheik.den.home.FocusRules
import com.abisheik.den.home.Recents
import com.abisheik.den.home.RowBuilder
import com.abisheik.den.media.ProgramItem
import com.abisheik.den.media.ResumeItem
import com.abisheik.den.search.SearchCatalog
import com.abisheik.den.search.SearchIndex
import com.abisheik.den.search.SearchInApps
import com.abisheik.den.search.CatalogItem
import com.abisheik.den.search.CinemetaClient
import com.abisheik.den.search.CinemetaParser
import com.abisheik.den.store.StoreData
import com.abisheik.den.system.Shortcuts
import com.abisheik.den.ui.home.HomeNav
import com.abisheik.den.ui.tiles.OpenApp
import com.abisheik.den.ui.tiles.Tile
import com.abisheik.den.ui.tiles.TileAdapter
import com.abisheik.den.ui.tiles.TileCallbacks
import com.abisheik.den.ui.tiles.TileGaps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Search: a query field with the on-screen keyboard up, and the results in rows below it (Apps, Continue watching,
 * From your apps). Everything it searches is read once, when it opens, and indexed off the main thread; each query
 * runs 150 ms after the last key, also off the main thread. Local data only.
 *
 * Remote: the keyboard's Search key, or Down from the field, goes into the results; Left/Right stop at the row ends;
 * Up/Down move between rows to the closest card; Up from the first row returns to the field. Back hides the keyboard
 * (the keyboard does that itself), then closes Search.
 */
class SearchActivity : Activity(), TileCallbacks {
    private val scope = MainScope()
    private lateinit var den: DenApp
    private lateinit var field: EditText
    private lateinit var scroller: SearchScrollView
    private lateinit var status: TextView
    private val rows = mutableListOf<ResultRow>()
    private lateinit var appsAdapter: TileAdapter
    private lateinit var searchInAdapter: TileAdapter
    private lateinit var resumeAdapter: SearchPosterAdapter
    /** Nuvio titles from Cinemeta, looked up online for the typed words (Nuvio has no search link of its own). */
    private lateinit var nuvioAdapter: SearchPosterAdapter
    private var nuvioInstalled = false
    private var nuvioJob: Job? = null
    private var nuvioShownFor: String? = null
    /** One results row per app with programmes, in channel order: package -> index in [rows]. */
    private val groupRows = LinkedHashMap<String, Int>()
    private var searchableApps: List<AppEntry> = emptyList()
    private var gap = 0

    private var catalog: SearchCatalog = SearchCatalog.EMPTY
    private var appsByPkg: Map<String, AppEntry> = emptyMap()
    private var loaded = false
    private var searchJob: Job? = null
    /** Show the results' first card once the running search lands (the keyboard's Search key while typing). */
    private var focusResultsWhenShown = false
    /** The card Up left from, so Down from the field goes back to it. */
    private var lastRow = -1
    private var lastKey: Long = RecyclerView.NO_ID
    private var alignedRow = -2
    private var keyboardShown = false

    /** One row of results: its section (title + list) and its list. */
    private class ResultRow(val section: View, val list: RecyclerView) {
        val count: Int get() = if (section.visibility == View.VISIBLE) list.adapter?.itemCount ?: 0 else 0
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.search_activity)
        den = application as DenApp
        field = findViewById(R.id.searchField)
        scroller = findViewById(R.id.searchResults)
        status = findViewById(R.id.searchStatus)

        appsAdapter = TileAdapter(den.art, scope, this)
        searchInAdapter = TileAdapter(den.art, scope, object : TileCallbacks {
            override fun onApp(app: AppEntry) = searchIn(app)
            override fun onAppLongPress(app: AppEntry, view: View) = Unit
            override fun onAllApps() = Unit
        })
        resumeAdapter = SearchPosterAdapter(imageLoader, ::open)
        gap = resources.getDimensionPixelSize(R.dimen.den_tile_gap)
        rows += row(findViewById(R.id.searchApps), getString(R.string.search_row_apps), appsAdapter)
        rows += row(findViewById(R.id.searchInApps), getString(R.string.search_row_search_in), searchInAdapter)
        rows += row(findViewById(R.id.searchContinue), getString(R.string.search_row_continue), resumeAdapter)
        nuvioAdapter = SearchPosterAdapter(imageLoader, ::open)
        rows += row(findViewById(R.id.searchNuvio), getString(R.string.search_row_nuvio), nuvioAdapter)

        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = scheduleSearch(SEARCH_DEBOUNCE_MS)
        })
        field.setOnEditorActionListener { _, actionId, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE || enter) {
                hideKeyboard()
                if (searchJob?.isActive == true) focusResultsWhenShown = true else focusFirstResult()
                true
            } else {
                false
            }
        }

        scroller.viewTreeObserver.addOnGlobalFocusChangeListener { _, now -> onFocusMoved(now) }
        field.requestFocus()
        load()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The manifest asks for the keyboard (stateVisible); asking again once the window is up makes sure it shows.
        if (hasFocus && !keyboardShown && field.isFocused) {
            keyboardShown = true
            field.post { inputMethods().showSoftInput(field, InputMethodManager.SHOW_IMPLICIT) }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private fun row(section: View, title: String, adapter: RecyclerView.Adapter<*>): ResultRow {
        section.findViewById<TextView>(R.id.sectionTitle).text = title
        val list = section.findViewById<RecyclerView>(R.id.sectionList)
        list.layoutManager = RowLayout(this)
        list.itemAnimator = null
        list.addItemDecoration(TileGaps(gap))
        list.adapter = adapter
        return ResultRow(section, list)
    }

    // ---- Data ----

    /** Apps first (they're quick), so typing finds them at once; then Continue watching and every channel's programmes. */
    private fun load() {
        scope.launch {
            val (apps, data) = withContext(Dispatchers.IO) {
                val all = runCatching { den.apps.load() }.getOrDefault(emptyList())
                val data = runCatching { den.store.load() }.getOrDefault(StoreData())
                RowBuilder.grid(all, data) to data
            }
            val media = async(Dispatchers.IO) { loadMedia(withResume = data.showContinueWatching) }
            val searchable = withContext(Dispatchers.IO) {
                runCatching {
                    packageManager.queryIntentActivities(Intent(Intent.ACTION_SEARCH), 0).map { it.activityInfo.packageName }.toSet()
                }.getOrDefault(emptySet())
            }
            appsByPkg = apps.associateBy { it.packageName }
            nuvioInstalled = NUVIO in appsByPkg
            searchableApps = SearchInApps.pick(apps, searchable, data.dock)
                .map { it.copy(label = getString(R.string.search_in_app, it.label)) }
            catalog = withContext(Dispatchers.Default) { SearchCatalog.build(apps, data) }
            scheduleSearch(0)
            val (resume, programs) = media.await()
            createGroupRows(programs.map { it.packageName }.distinct().filter { it in appsByPkg })
            catalog = withContext(Dispatchers.Default) { SearchCatalog.build(apps, data, resume, programs) }
            loaded = true
            scheduleSearch(0)
        }
    }

    private suspend fun loadMedia(withResume: Boolean): Pair<List<ResumeItem>, List<ProgramItem>> = withContext(Dispatchers.IO) {
        val resume = async { if (withResume) runCatching { den.watchNext.load() }.getOrDefault(emptyList()) else emptyList() }
        // While Continue watching is off, apps' own continue-watching channels (Nuvio, Stremio) are left out too.
        val channels = runCatching { den.channels.channels() }.getOrDefault(emptyList())
            .filter { withResume || !com.abisheik.den.home.ChannelRules.isContinueWatching(it.name) }
        val programs = channels
            .map { c -> async { runCatching { den.channels.programs(c.id, PROGRAMS_PER_CHANNEL) }.getOrDefault(emptyList()) } }
            .awaitAll()
            .flatten()
        resume.await() to programs
    }

    /** One titled row per app that has programmes, below the fixed rows, in channel order. Created once. */
    private fun createGroupRows(packages: List<String>) {
        val container = findViewById<android.view.ViewGroup>(R.id.searchSections)
        for (pkg in packages) {
            if (pkg in groupRows) continue
            val section = layoutInflater.inflate(R.layout.search_section, container, false)
            container.addView(section)
            groupRows[pkg] = rows.size
            rows += row(section, appsByPkg[pkg]?.label ?: pkg, SearchPosterAdapter(imageLoader, ::open))
        }
    }

    // ---- Searching ----

    private fun scheduleSearch(delayMs: Long) {
        searchJob?.cancel()
        val query = field.text.toString()
        if (SearchIndex.normalize(query).isEmpty()) {
            searchJob = null
            show(Shown.EMPTY, query)
            return
        }
        scheduleNuvio(query)
        val index = catalog
        val searchIn = searchableApps.map { Tile.App(it) }
        searchJob = scope.launch {
            if (delayMs > 0) delay(delayMs)
            val shown = withContext(Dispatchers.Default) {
                val r = index.search(query)
                Shown(
                    r.apps.map { Tile.App(it) },
                    searchIn,
                    r.resume.map { SearchMedia.of(it) },
                    r.programsByApp.associate { (pkg, items) -> pkg to items.map { SearchMedia.of(it) } },
                )
            }
            show(shown, query)
        }
    }

    private class Shown(
        val apps: List<Tile>,
        /** "Search <app>" tiles: shown for any typed query, whether or not Den found anything. */
        val searchIn: List<Tile>,
        val resume: List<SearchMedia>,
        val groups: Map<String, List<SearchMedia>>,
    ) {
        /** Nothing found in Den itself (the Search-in tiles don't count). */
        val isEmpty: Boolean get() = apps.isEmpty() && resume.isEmpty() && groups.values.all { it.isEmpty() }

        companion object {
            val EMPTY = Shown(emptyList(), emptyList(), emptyList(), emptyMap())
        }
    }

    private fun show(shown: Shown, query: String) {
        var pending = 3 + groupRows.size
        val done = {
            if (--pending == 0) onResultsShown()
        }
        appsAdapter.submitList(shown.apps) { committed(0); done() }
        searchInAdapter.submitList(shown.searchIn) { committed(1); done() }
        resumeAdapter.submitList(shown.resume) { committed(2); done() }
        groupRows.forEach { (pkg, i) ->
            (rows[i].list.adapter as SearchPosterAdapter).submitList(shown.groups[pkg].orEmpty()) { committed(i); done() }
        }

        val blank = SearchIndex.normalize(query).isEmpty()
        when {
            blank -> status.setText(R.string.search_idle)
            shown.isEmpty && loaded -> status.text = getString(R.string.search_none, query.trim())
            // Still reading Continue watching and the channels: say nothing yet rather than "no results".
            shown.isEmpty -> status.text = ""
        }
        val nuvioHas = nuvioShownFor == query.trim() && nuvioAdapter.itemCount > 0
        status.visibility = if (shown.isEmpty && !nuvioHas) View.VISIBLE else View.GONE
    }

    /** A row's new list is on screen: show or hide its section, and start it at its first card. */
    private fun committed(index: Int) {
        val r = rows[index]
        val count = r.list.adapter?.itemCount ?: 0
        val visibility = if (count > 0) View.VISIBLE else View.GONE
        if (r.section.visibility != visibility) r.section.visibility = visibility
        if (count > 0 && !r.list.hasFocus()) r.list.scrollToPosition(0)
    }

    private fun onResultsShown() {
        if (focusResultsWhenShown) {
            focusResultsWhenShown = false
            focusFirstResult()
        }
        // A row that held focus may have emptied (new data while browsing): never leave focus nowhere.
        if (currentFocus == null || currentFocus is RecyclerView) field.requestFocus()
    }

    // ---- Nuvio (online, Cinemeta) ----

    /** Looks the typed words up in Cinemeta 0.5 s after the last key; a newer query cancels the older lookup. */
    private fun scheduleNuvio(query: String) {
        nuvioJob?.cancel()
        val q = query.trim()
        if (!nuvioInstalled || SearchIndex.normalize(q).length < 2) {
            nuvioShownFor = null
            if (nuvioAdapter.itemCount > 0) nuvioAdapter.submitList(emptyList()) { committed(NUVIO_ROW) }
            return
        }
        if (q == nuvioShownFor) return
        nuvioJob = scope.launch {
            delay(NUVIO_DEBOUNCE_MS)
            val items = withContext(Dispatchers.IO) {
                val movies = async { CinemetaClient.search("movie", q) }
                val series = async { CinemetaClient.search("series", q) }
                CinemetaParser.merge(movies.await(), series.await())
            }
            nuvioShownFor = q
            nuvioAdapter.submitList(items.map(::nuvioMedia)) {
                committed(NUVIO_ROW)
                if (items.isNotEmpty()) status.visibility = View.GONE
            }
        }
    }

    /** A Cinemeta title as a card that opens its details page in Nuvio (Nuvio's own intent extras, launchMode=detail). */
    private fun nuvioMedia(item: CatalogItem): SearchMedia {
        val open = Intent()
            .setComponent(ComponentName(NUVIO, "$NUVIO.MainActivity"))
            // Nuvio's main screen is singleTop and ignores a new title while it is open: start it fresh each time.
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("contentId", item.id)
            .putExtra("contentType", item.type)
            .putExtra("name", item.name)
            .putExtra("launchMode", "detail")
        item.poster?.let { open.putExtra("poster", it) }
        val title = if (item.year != null) "${item.name} (${item.year})" else item.name
        return SearchMedia("cm:" + item.id, NUVIO, title, item.poster, 2f / 3f, open.toUri(Intent.URI_INTENT_SCHEME), null)
    }

    // ---- Opening ----

    override fun onApp(app: AppEntry) = OpenApp.open(this, scope, app)

    override fun onAppLongPress(app: AppEntry, view: View) = Unit

    override fun onAllApps() = Unit

    /** A "Search <app>" tile: that app's own search for the typed text. YouTube takes a youtube.com search link;
     *  the others answer ACTION_SEARCH. If the app refuses, it simply opens. */
    private fun searchIn(app: AppEntry) {
        val query = field.text.toString().trim()
        val pkg = app.packageName
        val intent = if (pkg == SearchInApps.YOUTUBE) {
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query))).setPackage(pkg)
        } else {
            Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra(SearchManager.QUERY, query)
        }
        if (Shortcuts.tryStart(this, intent)) recordRecent(pkg) else OpenApp.open(this, scope, appsByPkg[pkg] ?: app)
    }

    /** A media result: its deep link, else its app; recorded in Recents like an app opened from Home. */
    private fun open(item: SearchMedia) {
        val deepLink = item.intentUri?.let { uri ->
            runCatching { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) }.getOrNull()
        }
        if (deepLink != null && Shortcuts.tryStart(this, deepLink)) {
            recordRecent(item.packageName)
            return
        }
        val app = appsByPkg[item.packageName]
        if (app != null) {
            OpenApp.open(this, scope, app)
            return
        }
        val launch = packageManager.getLeanbackLaunchIntentForPackage(item.packageName)
            ?: packageManager.getLaunchIntentForPackage(item.packageName)
        if (launch != null && Shortcuts.tryStart(this, launch)) {
            recordRecent(item.packageName)
        } else {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show()
        }
    }

    private fun recordRecent(pkg: String) {
        scope.launch(Dispatchers.IO) {
            runCatching { den.store.update { it.copy(recents = Recents.record(it.recents, pkg)) } }
        }
    }

    // ---- Remote ----

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // The remote's gear button opens the TV's Settings.
        if (com.abisheik.den.system.RemoteKeys.isSettingsKey(event.keyCode, event.scanCode)) {
            if (event.action == KeyEvent.ACTION_UP) com.abisheik.den.system.Shortcuts.settings(this)
            return true
        }
        val dir = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> HomeNav.Dir.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> HomeNav.Dir.RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> HomeNav.Dir.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> HomeNav.Dir.DOWN
            else -> return super.dispatchKeyEvent(event)
        }
        val focus = currentFocus
        if (focus === field) {
            // Left/Right move the text cursor; Up has nowhere to go; Down enters the results.
            return when (dir) {
                HomeNav.Dir.LEFT, HomeNav.Dir.RIGHT -> super.dispatchKeyEvent(event)
                HomeNav.Dir.UP -> true
                HomeNav.Dir.DOWN -> {
                    if (event.action == KeyEvent.ACTION_DOWN && hasResults()) {
                        // Normally the keyboard is already down (it keeps the D-pad while up); make sure it is.
                        hideKeyboard()
                        enterResults()
                    }
                    true
                }
            }
        }
        if (event.action != KeyEvent.ACTION_DOWN) return true
        val hit = hitOf(focus)
        if (hit == null) {
            field.requestFocus()
            return true
        }
        val counts = rows.map { it.count }
        when (val target = HomeNav.move(HomeNav.Focus.Tile(hit.row, hit.position, counts), dir)) {
            is HomeNav.Target.Column -> focusItem(hit.row, target.column, 0)
            is HomeNav.Target.Row -> focusClosest(target.row, screenCentreX(hit.view))
            HomeNav.Target.NearestPill -> {
                lastRow = hit.row
                lastKey = rows[hit.row].list.getChildItemId(hit.view)
                field.requestFocus()
            }
            else -> Unit
        }
        return true
    }

    /** Down from the field: back to the card Up came from, else the first row's first card on screen. */
    private fun enterResults() {
        val counts = rows.map { it.count }
        val back = lastRow.takeIf { it in rows.indices && counts[it] > 0 }
        if (back != null && lastKey != RecyclerView.NO_ID) {
            val holder = rows[back].list.findViewHolderForItemId(lastKey)
            if (holder != null && holder.itemView.isAttachedToWindow && holder.itemView.requestFocus()) return
        }
        focusFirstResult()
    }

    private fun hasResults(): Boolean = rows.any { it.count > 0 }

    private fun focusFirstResult() {
        val first = HomeNav.firstRow(rows.map { it.count }) ?: return
        val list = rows[first].list
        list.getLocationOnScreen(location)
        focusClosest(first, location[0] + list.paddingLeft)
    }

    private class Hit(val row: Int, val position: Int, val view: View)

    private fun hitOf(view: View?): Hit? {
        if (view == null) return null
        rows.forEachIndexed { i, r ->
            val item = r.list.findContainingItemView(view) ?: return@forEachIndexed
            val position = r.list.getChildAdapterPosition(item)
            if (position != RecyclerView.NO_POSITION) return Hit(i, position, item)
        }
        return null
    }

    /** Focuses card [position] of [row], scrolling it in first when it isn't laid out. */
    private fun focusItem(row: Int, position: Int, attempt: Int) {
        val list = rows[row].list
        val view = list.findViewHolderForAdapterPosition(position)?.itemView
        if (view != null) {
            view.requestFocus()
            return
        }
        if (attempt >= MAX_RETRIES) return
        list.scrollToPosition(position)
        list.post { focusItem(row, position, attempt + 1) }
    }

    /** Focuses the laid-out card of [row] whose centre is closest to [x] on screen. */
    private fun focusClosest(row: Int, x: Int) {
        val list = rows[row].list
        val children = (0 until list.childCount).map { list.getChildAt(it) }
            .filter { list.getChildAdapterPosition(it) != RecyclerView.NO_POSITION }
            .sortedBy { it.left }
        if (children.isEmpty()) {
            focusItem(row, 0, 0)
            return
        }
        val best = FocusRules.closest(children.map { screenCentreX(it) }, x)
        children[best.coerceAtLeast(0)].requestFocus()
    }

    private val location = IntArray(2)

    private fun screenCentreX(view: View): Int {
        view.getLocationOnScreen(location)
        return location[0] + view.width / 2
    }

    /** Each row's title sits at the top of the results when it gets focus; the field shows the results from the top. */
    private fun onFocusMoved(now: View?) {
        if (now == null || now is RecyclerView) {
            scroller.post { if (currentFocus == null || currentFocus is RecyclerView) field.requestFocus() }
            return
        }
        val row = if (now === field) -1 else hitOf(now)?.row ?: return
        if (row == alignedRow) return
        alignedRow = row
        val firstShown = HomeNav.firstRow(rows.map { it.count })
        val y = if (row < 0 || row == firstShown) 0 else rows[row].section.top
        scroller.smoothScrollTo(0, y)
    }

    private fun inputMethods() = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    private fun hideKeyboard() {
        inputMethods().hideSoftInputFromWindow(field.windowToken, 0)
    }

    /** Lays out a little beyond each end, so the next card is ready when Left/Right moves to it. */
    private class RowLayout(context: Context) : LinearLayoutManager(context, HORIZONTAL, false) {
        init {
            initialPrefetchItemCount = 6
        }

        override fun calculateExtraLayoutSpace(state: RecyclerView.State, extraLayoutSpace: IntArray) {
            val extra = width / 3
            extraLayoutSpace[0] = extra
            extraLayoutSpace[1] = extra
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 150L
        const val NUVIO_DEBOUNCE_MS = 500L
        const val NUVIO = "com.nuvio.tv"
        /** Index of the Nuvio row in [rows]: Apps, Search in your apps, Continue watching, Nuvio. */
        const val NUVIO_ROW = 3
        /** Enough for every programme a channel publishes here (9–27 each), to search them all. */
        const val PROGRAMS_PER_CHANNEL = 60
        const val MAX_RETRIES = 3
    }
}
