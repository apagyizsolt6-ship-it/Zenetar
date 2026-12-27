package hu.csalad.zenetar.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex

/** Lista elemeinek áthelyezése nyomva tartással. A move a két elem kulcsát kapja meg. */
class ListDrag(
    private val list: LazyListState,
    private val canMove: (Any) -> Boolean,
    private val move: (Any, Any) -> Unit,
    private val drop: () -> Unit
) {
    var key by mutableStateOf<Any?>(null)
        private set
    private var top by mutableFloatStateOf(0f)
    // A csere után megvárja, hogy a lista az új helyre rajzolja az elemet
    private var expectedIndex = -1

    val active get() = key != null

    private fun find(key: Any?) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    fun offsetOf(itemKey: Any): Float =
        if (itemKey != key) 0f else find(itemKey)?.let { top - it.offset } ?: 0f

    fun start(y: Float): Boolean {
        val position = (y + list.layoutInfo.viewportStartOffset).toInt()
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull {
            position in it.offset until it.offset + it.size && canMove(it.key)
        } ?: return false
        key = item.key
        top = item.offset.toFloat()
        expectedIndex = -1
        return true
    }

    fun drag(dy: Float) {
        if (!active) return
        top += dy
        settle()
    }

    fun settle() {
        val dragged = key ?: return
        val me = find(dragged) ?: return
        if (expectedIndex >= 0 && me.index != expectedIndex) return
        expectedIndex = -1
        val center = (top + me.size / 2f).toInt()
        val target = list.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key != dragged && canMove(it.key) && center in it.offset until it.offset + it.size
        } ?: return
        // Az első látható elem mozgatásakor se ugorjon el a lista
        if (minOf(me.index, target.index) <= list.firstVisibleItemIndex) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        expectedIndex = target.index
        move(dragged, target.key)
    }

    /** Mennyire lóg ki a húzott elem a lista szélén. */
    fun overflow(): Float {
        val size = find(key)?.size ?: return 0f
        val info = list.layoutInfo
        return when {
            top < info.viewportStartOffset -> top - info.viewportStartOffset
            top + size > info.viewportEndOffset -> top + size - info.viewportEndOffset
            else -> 0f
        }
    }

    fun end() {
        if (active) drop()
        key = null
    }
}

@Composable
fun rememberListDrag(
    list: LazyListState,
    canMove: (Any) -> Boolean,
    move: (Any, Any) -> Unit,
    drop: () -> Unit
): ListDrag {
    val currentCanMove by rememberUpdatedState(canMove)
    val currentMove by rememberUpdatedState(move)
    val currentDrop by rememberUpdatedState(drop)
    val drag = remember(list) {
        ListDrag(list, { currentCanMove(it) }, { a, b -> currentMove(a, b) }, { currentDrop() })
    }
    LaunchedEffect(drag.active) {
        while (drag.active) {
            withFrameNanos { }
            val over = drag.overflow()
            if (over != 0f) {
                list.scrollBy((over * 0.2f).coerceIn(-30f, 30f))
                drag.settle()
            }
        }
    }
    return drag
}

fun Modifier.dragArea(drag: ListDrag): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    pointerInput(drag) {
        detectDragGesturesAfterLongPress(
            onDragStart = { if (drag.start(it.y)) haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
            onDrag = { change, amount ->
                if (drag.active) {
                    change.consume()
                    drag.drag(amount.y)
                }
            },
            onDragEnd = drag::end,
            onDragCancel = drag::end
        )
    }
}

@Composable
fun LazyItemScope.dragItem(drag: ListDrag, key: Any): Modifier {
    val dragged = drag.key == key
    return if (dragged) Modifier.zIndex(1f).graphicsLayer {
        translationY = drag.offsetOf(key)
        scaleX = 1.03f
        scaleY = 1.03f
        rotationZ = -1f
    } else Modifier.animateItem()
}

/** Szabadon elhelyezett elemek (csempék, chipek) áthelyezése nyomva tartással. */
class BoardDrag(
    private val keys: () -> List<String>,
    private val move: (String, String) -> Unit,
    private val drop: () -> Unit
) {
    var key by mutableStateOf<String?>(null)
        private set
    var container: LayoutCoordinates? = null
    private val places = HashMap<String, LayoutCoordinates>()
    private val bounds = mutableStateMapOf<String, Rect>()
    private var pointer by mutableStateOf(Offset.Zero)
    private var grab = Offset.Zero
    // Eltérő méretű elemeknél ne cserélgesse őket oda-vissza
    private var blocked: String? = null

    val active get() = key != null

    fun place(itemKey: String, item: LayoutCoordinates) {
        places[itemKey] = item
        measure(itemKey, item)
    }

    private fun measure(itemKey: String, item: LayoutCoordinates) {
        val parent = container?.takeIf { it.isAttached } ?: return
        if (item.isAttached) bounds[itemKey] = parent.localBoundingBoxOf(item, clipBounds = false)
    }

    private fun at(position: Offset) = keys().firstOrNull { bounds[it]?.contains(position) == true }

    fun offsetOf(itemKey: String): Offset =
        if (itemKey != key) Offset.Zero else bounds[itemKey]?.let { pointer - grab - it.topLeft } ?: Offset.Zero

    fun start(position: Offset): Boolean {
        places.forEach { (itemKey, item) -> measure(itemKey, item) }
        val found = at(position) ?: return false
        pointer = position
        grab = position - (bounds[found]?.topLeft ?: return false)
        blocked = null
        key = found
        return true
    }

    fun drag(amount: Offset) {
        val dragged = key ?: return
        pointer += amount
        val target = keys().firstOrNull { it != dragged && bounds[it]?.contains(pointer) == true }
        if (target == null) {
            blocked = null
        } else if (target != blocked) {
            blocked = target
            move(dragged, target)
        }
    }

    fun end() {
        if (active) drop()
        key = null
    }
}

@Composable
fun rememberBoardDrag(keys: List<String>, move: (String, String) -> Unit, drop: () -> Unit): BoardDrag {
    val currentKeys by rememberUpdatedState(keys)
    val currentMove by rememberUpdatedState(move)
    val currentDrop by rememberUpdatedState(drop)
    return remember { BoardDrag({ currentKeys }, { a, b -> currentMove(a, b) }, { currentDrop() }) }
}

fun Modifier.dragBoard(drag: BoardDrag): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    onGloballyPositioned { drag.container = it }.pointerInput(drag) {
        detectDragGesturesAfterLongPress(
            onDragStart = { if (drag.start(it)) haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
            onDrag = { change, amount ->
                if (drag.active) {
                    change.consume()
                    drag.drag(amount)
                }
            },
            onDragEnd = drag::end,
            onDragCancel = drag::end
        )
    }
}

fun Modifier.boardItem(drag: BoardDrag, key: String): Modifier =
    zIndex(if (drag.key == key) 1f else 0f)
        .onGloballyPositioned { drag.place(key, it) }
        .graphicsLayer {
            val offset = drag.offsetOf(key)
            translationX = offset.x
            translationY = offset.y
            if (drag.key == key) {
                scaleX = 1.05f
                scaleY = 1.05f
                rotationZ = -2f
            }
        }
