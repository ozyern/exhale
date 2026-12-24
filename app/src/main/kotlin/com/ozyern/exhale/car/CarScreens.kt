/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.car

import android.content.Context
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.media.model.MediaPlaybackTemplate
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridSection
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.Row
import androidx.car.app.model.RowSection
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Section
import androidx.car.app.model.SectionedItemTemplate
import androidx.car.app.model.Tab
import androidx.car.app.model.TabContents
import androidx.car.app.model.TabTemplate
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.ozyern.exhale.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

/** The browse tree's items as template rows and shelves. */
@OptIn(UnstableApi::class)
internal class CarItems(private val context: Context, private val onClick: (MediaItem) -> Unit) {

    /** One section for each run of items under the same heading, drawn the same way. */
    fun sections(items: List<MediaItem>): List<Section<*>> {
        val runs = ArrayList<MutableList<MediaItem>>()
        items.take(MAX_ITEMS).forEach { item ->
            val run = runs.lastOrNull()
            if (run != null && run.last().group == item.group && run.last().inGrid == item.inGrid) run += item
            else runs += mutableListOf(item)
        }
        return runs.map { run ->
            if (run.first().inGrid) {
                GridSection.Builder().setItemSize(GridSection.ITEM_SIZE_LARGE).apply {
                    run.first().group?.let { setTitle(it) }
                    run.forEach { addItem(card(it)) }
                }.build()
            } else {
                RowSection.Builder().apply {
                    run.first().group?.let { setTitle(it) }
                    run.forEach { addItem(row(it)) }
                }.build()
            }
        }
    }

    fun row(item: MediaItem): Row = Row.Builder().setTitle(item.title).apply {
        item.mediaMetadata.subtitle?.takeIf { it.isNotBlank() }?.let { addText(it) }
        icon(item.mediaMetadata.artworkUri)?.let { setImage(it, if (item.hasCover) Row.IMAGE_TYPE_LARGE else Row.IMAGE_TYPE_ICON) }
        if (item.isBrowsable) setBrowsable(true)
        if (item.isBrowsable || item.isPlayable) setOnClickListener { onClick(item) }
    }.build()

    private fun card(item: MediaItem): GridItem = GridItem.Builder().setTitle(item.title)
        .setImage(icon(item.mediaMetadata.artworkUri) ?: carIcon(context, R.drawable.car_mix_art), GridItem.IMAGE_TYPE_LARGE)
        .setOnClickListener { onClick(item) }
        .apply { item.mediaMetadata.subtitle?.takeIf { it.isNotBlank() }?.let { setText(it) } }
        .build()

    /** Hosts take pictures from content addresses only, so the app's own icons go as resources. */
    private fun icon(uri: Uri?): CarIcon? = when (uri?.scheme) {
        null -> null
        "content" -> CarIcon.Builder(IconCompat.createWithContentUri(uri)).build()
        else -> context.resources.getIdentifier(uri.lastPathSegment, "drawable", context.packageName)
            .takeIf { it != 0 }?.let { carIcon(context, it) }
    }

    private val MediaItem.title get() = mediaMetadata.title?.takeIf { it.isNotBlank() } ?: " "
    private val MediaItem.isBrowsable get() = mediaMetadata.isBrowsable == true
    private val MediaItem.isPlayable get() = mediaMetadata.isPlayable == true
    private val MediaItem.hasCover get() = mediaMetadata.artworkUri?.scheme == "content"
    private val MediaItem.group get() = mediaMetadata.extras?.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE)
    private val MediaItem.inGrid
        get() = mediaMetadata.extras?.getInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM) == CarLibrary.GRID

    private companion object {
        const val MAX_ITEMS = 200
    }
}

internal fun carIcon(context: Context, @DrawableRes id: Int): CarIcon =
    CarIcon.Builder(IconCompat.createWithResource(context, id)).build()

/** Hosts refuse a floating button without a colour of its own. */
internal fun searchButton(context: Context, onClick: () -> Unit): Action = Action.Builder()
    .setIcon(carIcon(context, R.drawable.car_search))
    .setBackgroundColor(CarColor.PRIMARY)
    .setOnClickListener(onClick)
    .build()

/** The host draws the player from the session: artwork, progress and the same buttons as the phone's controls. */
internal fun playerTemplate(context: Context, onQueue: () -> Unit): Template = MediaPlaybackTemplate.Builder().setHeader(
    Header.Builder().setStartHeaderAction(Action.BACK)
        .addEndHeaderAction(Action.Builder().setIcon(carIcon(context, R.drawable.car_queue)).setOnClickListener(onQueue).build())
        .build(),
).build()

/** A screen whose list is loaded off the main thread and drawn once it is there. */
internal abstract class CarListScreen(carContext: CarContext, protected val session: ExhaleCarSession) : Screen(carContext) {
    protected val items = CarItems(carContext, ::open)

    protected fun open(item: MediaItem) {
        if (item.mediaMetadata.isBrowsable == true) {
            // Five screens deep is as far as a car goes, and the player needs the last one.
            if (screenManager.stackSize < MAX_BROWSE_DEPTH) {
                screenManager.push(CarBrowseScreen(carContext, session, item.mediaId, item.mediaMetadata.title?.toString().orEmpty()))
            }
        } else {
            session.play(item)
        }
    }

    protected fun load(work: suspend () -> List<MediaItem>, shown: (List<MediaItem>) -> Unit): Job = lifecycleScope.launch {
        val loaded = try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("ExhaleCar").w(e, "Could not load a list")
            emptyList()
        }
        shown(loaded)
        invalidate()
    }

    protected fun SectionedItemTemplate.Builder.show(list: List<MediaItem>?): SectionedItemTemplate.Builder = apply {
        when {
            list == null -> setLoading(true)
            list.isEmpty() -> addSection(RowSection.Builder().setNoItemsMessage(carContext.getString(R.string.car_list_empty)).build())
            else -> items.sections(list).forEach { addSection(it) }
        }
    }

    private companion object {
        const val MAX_BROWSE_DEPTH = 4
    }
}

internal class CarTabsScreen(carContext: CarContext, session: ExhaleCarSession) : CarListScreen(carContext, session) {
    private var active = CarNodes.HOME
    private val lists = HashMap<String, List<MediaItem>>()
    private var loading: Job? = null

    init {
        select(CarNodes.HOME)
    }

    private fun select(tab: String) {
        active = tab
        loading?.cancel()
        loading = load({ session.children(tab) }) { lists[tab] = it }
    }

    override fun onGetTemplate(): Template = TabTemplate.Builder(object : TabTemplate.TabCallback {
        override fun onTabSelected(tabContentId: String) {
            select(tabContentId)
            invalidate()
        }
    }).setHeaderAction(Action.APP_ICON)
        .addTab(tab(CarNodes.HOME, R.string.home, R.drawable.car_home))
        .addTab(tab(CarNodes.LIBRARY, R.string.filter_library, R.drawable.car_library))
        .addTab(tab(CarNodes.DOWNLOADS, R.string.car_downloads, R.drawable.car_download))
        .addTab(tab(CarNodes.QUEUE, R.string.queue, R.drawable.car_queue))
        .setActiveTabContentId(active)
        .setTabContents(
            TabContents.Builder(
                SectionedItemTemplate.Builder().show(lists[active])
                    .addAction(searchButton(carContext) { screenManager.push(CarSearchScreen(carContext, session)) })
                    .build(),
            ).build(),
        ).build()

    private fun tab(id: String, title: Int, icon: Int) =
        Tab.Builder().setContentId(id).setTitle(carContext.getString(title)).setIcon(carIcon(carContext, icon)).build()
}

internal class CarBrowseScreen(
    carContext: CarContext,
    session: ExhaleCarSession,
    parentId: String,
    private val title: String,
) : CarListScreen(carContext, session) {
    private var list: List<MediaItem>? = null

    init {
        load({ session.children(parentId) }) { list = it }
    }

    override fun onGetTemplate(): Template = SectionedItemTemplate.Builder()
        .setHeader(Header.Builder().setStartHeaderAction(Action.BACK).setTitle(title.ifBlank { carContext.getString(R.string.app_name) }).build())
        .show(list)
        .build()
}

internal class CarSearchScreen(carContext: CarContext, session: ExhaleCarSession) : CarListScreen(carContext, session) {
    private var found: List<MediaItem> = emptyList()
    private var searching = false
    private var typed = ""
    private var pending: Job? = null

    private fun ask(query: String, afterMs: Long) {
        val words = query.trim()
        if (words == typed) return
        typed = words
        pending?.cancel()
        if (words.length < MIN_QUERY) {
            searching = false
            found = emptyList()
            invalidate()
            return
        }
        searching = true
        invalidate()
        pending = load({
            delay(afterMs)
            session.search(words)
        }) {
            searching = false
            found = it
        }
    }

    override fun onGetTemplate(): Template {
        val template = SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) = ask(searchText, TYPING_PAUSE_MS)

            override fun onSearchSubmitted(searchText: String) = ask(searchText, 0L)
        }).setHeaderAction(Action.BACK).setShowKeyboardByDefault(true)
        if (searching) return template.setLoading(true).build()
        val limit = carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        val rows = ItemList.Builder()
        found.take(limit).forEach { rows.addItem(items.row(it)) }
        if (found.isEmpty() && typed.length >= MIN_QUERY) rows.setNoItemsMessage(carContext.getString(R.string.no_results_found))
        return template.setItemList(rows.build()).build()
    }

    private companion object {
        const val MIN_QUERY = 2
        const val TYPING_PAUSE_MS = 450L
    }
}

internal class CarPlayerScreen(carContext: CarContext, private val session: ExhaleCarSession) : Screen(carContext) {
    init {
        marker = MARKER
    }

    override fun onGetTemplate(): Template = playerTemplate(carContext) {
        screenManager.push(CarBrowseScreen(carContext, session, CarNodes.QUEUE, carContext.getString(R.string.queue)))
    }

    companion object {
        const val MARKER = "player"
    }
}
