package hu.csalad.zenetar.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.csalad.zenetar.ZenetarApp
import hu.csalad.zenetar.data.LibraryData
import hu.csalad.zenetar.data.SavedVideo
import hu.csalad.zenetar.data.Video
import hu.csalad.zenetar.data.YouTube
import hu.csalad.zenetar.data.moved
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun YouTubeScreen(app: ZenetarApp, data: LibraryData, nav: NavModel) {
    val query by nav.videoQuery.collectAsStateWithLifecycle()
    val videos by nav.videos.collectAsStateWithLifecycle()
    val selected by nav.video.collectAsStateWithLifecycle()
    val recent by app.recentSearches.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var job by remember { mutableStateOf<Job?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun search(text: String) {
        if (text.isBlank()) return
        focus.clearFocus()
        nav.videoQuery.value = text
        app.rememberSearch(text)
        job?.cancel()
        job = scope.launch {
            loading = true
            error = null
            try {
                nav.videos.value = app.youTube.search(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: java.net.UnknownHostException) {
                error = "Nincs internetkapcsolat."
            } catch (e: Exception) {
                error = e.message ?: "Nem sikerült a keresés."
            }
            loading = false
        }
    }

    BackHandler(selected != null) { nav.video.value = null }

    Column {
        val video = selected
        if (video == null) Header("YouTube") else VideoPanel(video)
        if (!YouTube.available) return@Column EmptyText("A YouTube-kereső ebben a verzióban még nincs bekapcsolva.")
        SearchField(query, "Előadó vagy dal címe", { search(query) }) { nav.videoQuery.value = it }
        if (recent.isNotEmpty() && video == null) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
                Arrangement.spacedBy(8.dp)
            ) { recent.forEach { text -> Chip(text, false) { search(text) } } }
        }
        val play = { item: Video ->
            app.player.pause()
            nav.video.value = item
        }
        if (query.isBlank()) {
            FavoriteVideos(app, data.videos, video?.id, play)
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            error?.let { message -> item { EmptyText(message) } }
            val shown = videos
            if (!loading && error == null) {
                if (shown == null) {
                    item { EmptyText("Nyomd meg a billentyűzeten a keresést.") }
                } else if (shown.isEmpty()) {
                    item { EmptyText("Nincs találat.") }
                }
            }
            items(shown.orEmpty()) { item ->
                VideoRow(app, item, item.id == video?.id, data.videos.any { it.video.id == item.id }) { play(item) }
            }
        }
    }
}

/** A megcsillagozott videók: keresés nélkül indulnak, és nyomva tartva áthelyezhetők. */
@Composable
private fun FavoriteVideos(app: ZenetarApp, saved: List<SavedVideo>, currentId: String?, onPlay: (Video) -> Unit) {
    var order by remember(saved) { mutableStateOf(saved) }
    val list = rememberLazyListState()
    val drag = rememberListDrag(
        list,
        canMove = { key -> order.any { it.video.id == key } },
        move = { from, to ->
            order = order.moved(order.indexOfFirst { it.video.id == from }, order.indexOfFirst { it.video.id == to })
        },
        drop = { if (order != saved) app.library.setVideos(order) }
    )
    LaunchedEffect(Unit) {
        try {
            val fresh = app.youTube.refresh(saved)
            if (fresh != saved && app.library.data.value.videos == saved) app.library.setVideos(fresh)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Majd a következő megnyitáskor
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().dragArea(drag),
        state = list,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        item(key = "cim:") {
            Column {
                Text("Kedvenc videóim", color = palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (order.isEmpty()) "Még nincs kedvenced. Keress rá egy dalra, és a találat melletti csillaggal mentsd el: legközelebb keresés nélkül indul. A videó csak bekapcsolt képernyőnél szól."
                    else "Koppintásra indul, keresés nélkül. Nyomva tartva áthelyezheted.",
                    color = palette.muted, fontSize = 15.sp, lineHeight = 21.sp
                )
            }
        }
        items(order, key = { it.video.id }) { item ->
            Box(dragItem(drag, item.video.id)) {
                VideoRow(app, item.video, item.video.id == currentId, true) { if (!drag.active) onPlay(item.video) }
            }
        }
    }
}

@Composable
private fun VideoRow(app: ZenetarApp, video: Video, current: Boolean, favorite: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.PlayCircle, null, Modifier.size(32.dp),
            tint = if (current) palette.accent else palette.muted
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                video.title, color = if (current) palette.accent else palette.text, fontSize = 16.sp,
                lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text(video.channel, color = palette.muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton({ app.library.toggleVideo(video) }) {
            Icon(
                if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                if (favorite) "Kedvenc, levétel" else "Kedvencnek jelölöm",
                tint = if (favorite) palette.accent else palette.muted
            )
        }
    }
}

/** A YouTube saját lejátszója. Semmi nem takarhatja, és a háttérben megáll: ezt a YouTube szabályai kérik. */
@Composable
private fun VideoPanel(video: Video) {
    val context = LocalContext.current
    key(video.id) { YouTubePlayer(video.id) }
    TextButton({ context.openLink("https://www.youtube.com/watch?v=${video.id}") }, Modifier.padding(horizontal = 12.dp)) {
        Text("Nem indul? Megnyitás a YouTube-ban", fontSize = 15.sp)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubePlayer(id: String) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val fullscreen = remember { Fullscreen(context) }
    val web = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            webChromeClient = fullscreen
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    // A lejátszóból nyíló oldalak a böngészőbe vagy a YouTube appba valók
                    if (request.hasGesture() && request.url.scheme == "https") view.context.openLink(request.url.toString())
                    return true
                }
            }
            // A YouTube az alapcímből tudja, melyik app játssza le a videót
            loadDataWithBaseURL("https://${context.packageName}", page(id), "text/html", "utf-8", null)
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) web.onPause()
            if (event == Lifecycle.Event.ON_RESUME) web.onResume()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            fullscreen.onHideCustomView()
            web.destroy()
        }
    }
    BackHandler(fullscreen.showing) { fullscreen.onHideCustomView() }
    AndroidView({ web }, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
}

private fun page(id: String) = """
    <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
    <meta name="referrer" content="strict-origin-when-cross-origin">
    <style>html,body{margin:0;height:100%;background:#000}iframe{border:0;width:100%;height:100%;display:block}</style></head>
    <body><iframe src="https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0&hl=hu"
    referrerpolicy="strict-origin-when-cross-origin" allow="autoplay; encrypted-media; fullscreen" allowfullscreen></iframe></body></html>
""".trimIndent()

/** A lejátszó teljes képernyős gombjához. */
private class Fullscreen(private val context: Context) : WebChromeClient() {
    private var view: View? = null
    private var callback: CustomViewCallback? = null
    var showing by mutableStateOf(false)
        private set

    override fun onShowCustomView(newView: View, newCallback: CustomViewCallback) {
        if (view != null) return newCallback.onCustomViewHidden()
        val root = context.activity()?.window?.decorView as? FrameLayout ?: return newCallback.onCustomViewHidden()
        newView.setBackgroundColor(android.graphics.Color.BLACK)
        root.addView(newView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        view = newView
        callback = newCallback
        showing = true
    }

    override fun onHideCustomView() {
        val shown = view ?: return
        (shown.parent as? ViewGroup)?.removeView(shown)
        view = null
        callback?.onCustomViewHidden()
        callback = null
        showing = false
    }
}

fun Context.openLink(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
