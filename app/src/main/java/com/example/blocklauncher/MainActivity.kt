package com.example.blocklauncher

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val CH = 0   // cofre (todas las apps)
const val HO = 1   // inventario (inicio)
const val HB = 2   // hotbar
data class SlotId(val sec: Int, val i: Int)

data class Env(
    val byPkg: Map<String, AppInfo>, val store: Store, val bounds: HashMap<SlotId, Rect>,
    val edit: Boolean, val onTap: (String) -> Unit,
    val setTip: (String?, Offset?) -> Unit, val flash: (String, Offset) -> Unit
) {
    fun nameOf(c: String): String = when {
        c.startsWith("a:") -> byPkg[c.drop(2)]?.label ?: ""
        c.startsWith("f:") -> store.folders[c.drop(2)]?.name ?: ""
        else -> ""
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { LauncherRoot() }
    }
}

@Composable
fun LauncherRoot() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { Store(ctx) }
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var stats by remember { mutableStateOf(readStats(ctx)) }
    var gui by remember { mutableStateOf(0) }   // 0 cerrado, 1 abriendo, 2 abierto, 3 cerrando
    var openFolder by remember { mutableStateOf<String?>(null) }
    var folderClosing by remember { mutableStateOf(false) }
    var tip by remember { mutableStateOf<Pair<String, Offset>?>(null) }
    var tipToken by remember { mutableStateOf(0) }
    var askName by remember { mutableStateOf(false) }
    val byPkg = remember(apps) { apps.associateBy { it.pkg } }
    val bounds = remember { HashMap<SlotId, Rect>() }

    LaunchedEffect(Unit) {
        Sfx.init(ctx)
        withContext(Dispatchers.Default) { Tex.preload(ctx) }
        apps = loadApps(ctx)
        if (!store.seeded && apps.isNotEmpty()) {
            apps.take(9).forEachIndexed { i, a -> store.hot[i] = "a:" + a.pkg }
            store.seeded = true; store.save()
        }
    }
    LaunchedEffect(Unit) { while (true) { stats = readStats(ctx); delay(5000) } }
    BackHandler(gui == 2 || openFolder != null) { if (openFolder != null) folderClosing = true else gui = 3 }

    val e = Env(byPkg, store, bounds, false,
        onTap = { c ->
            if (c.startsWith("a:")) {
                ctx.packageManager.getLaunchIntentForPackage(c.drop(2))?.let { ctx.startActivity(it) }
                gui = 0; openFolder = null; folderClosing = false
            } else if (c.startsWith("f:")) { openFolder = c.drop(2); folderClosing = false }
        },
        setTip = { t, a -> tipToken++; tip = if (!t.isNullOrEmpty() && a != null) t to a else null },
        flash = { t, a ->
            val my = ++tipToken; tip = t to a
            scope.launch { delay(1300); if (tipToken == my) tip = null }
        }
    )

    fun createFolder(name: String) {
        val h = store.home.indexOf(""); val b = store.hot.indexOf("")
        if (h < 0 && b < 0) { Toast.makeText(ctx, "Inventario lleno", Toast.LENGTH_SHORT).show(); return }
        val id = System.currentTimeMillis().toString()
        store.folders[id] = Folder(name.ifBlank { "Carpeta" }, emptyList())
        if (h >= 0) store.home[h] = "f:$id" else store.hot[b] = "f:$id"
        store.save(); Sfx.play("folder_create")
    }
    fun deleteFolder(id: String) {
        for (i in store.home.indices) if (store.home[i] == "f:$id") store.home[i] = ""
        for (i in store.hot.indices) if (store.hot[i] == "f:$id") store.hot[i] = ""
        store.folders.remove(id); store.save(); Sfx.play("folder_delete")
        openFolder = null; folderClosing = false
    }

    Box(
        Modifier.fillMaxSize().pointerInput(gui) {
            if (gui == 0) {
                var acc = 0f
                detectVerticalDragGestures(
                    onDragStart = { acc = 0f },
                    onVerticalDrag = { _, d -> acc += d; if (acc < -140f) { acc = 0f; gui = 1 } }
                )
            }
        }
    ) {
        if (gui == 0) HomeScreen(e, store, stats)
        if (gui == 1) ChestAnim(CHEST_OPEN, "chest_open") { gui = 2 }
        if (gui == 2) ChestGui(e, apps, onClose = { gui = 3 }, onNewFolder = { askName = true })
        if (gui == 3) ChestAnim(CHEST_CLOSE, "chest_close") { gui = 0 }
        openFolder?.let { id ->
            FolderGui(e, id, folderClosing, onRequestClose = { folderClosing = true },
                onDismiss = { openFolder = null; folderClosing = false }, onDelete = { deleteFolder(id) })
        }
        tip?.let { (text, a) -> Tooltip(text, a) }
    }

    if (askName) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text("Nueva carpeta (shulker)") },
            text = { TextField(name, { name = it }, singleLine = true, placeholder = { Text("Nombre") }) },
            confirmButton = { TextButton({ createFolder(name); askName = false }) { Text("Crear") } },
            dismissButton = { TextButton({ askName = false }) { Text("Cancelar") } }
        )
    }
}

/** Inicio: solo iconos, carpetas (shulker) y la hotbar con corazones / hambre / xp. Sin cuadritos. */
@Composable
fun HomeScreen(e: Env, store: Store, stats: Stats) {
    val cfg = LocalConfiguration.current
    val w = minOf(cfg.screenWidthDp - 12, 440).dp
    val cell = w / 9
    var sel by remember { mutableStateOf(0) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        for (r in 0..2) Row {
            for (c in 0..8) Slot(e, SlotId(11, r * 9 + c), store.home[r * 9 + c], cell, cell * 0.85f, hl = false)
        }
        Spacer(Modifier.height(10.dp))
        Hud(e, store, stats, w, sel) { sel = it }
    }
}

/** Todo con tus texturas. Coordenadas en pixeles de la imagen original (366 x 78). */
@Composable
fun Hud(e: Env, store: Store, stats: Stats, w: Dp, sel: Int, onSel: (Int) -> Unit) {
    val ctx = LocalContext.current
    val u = w / 366f
    Box(Modifier.size(w, u * 78f)) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.width / 366f
            fun im(n: String, x: Float, y: Float, cw: Int? = null) {
                val b = Tex.get(ctx, n); val c = cw ?: b.width
                drawImage(b, IntOffset.Zero, IntSize(c, b.height),
                    IntOffset(Math.round(x * s), Math.round(y * s)),
                    IntSize(Math.round(c * s).coerceAtLeast(1), Math.round(b.height * s)),
                    filterQuality = FilterQuality.None)
            }
            fun kind(v: Float, i: Int) = (v - i).let { if (it >= 1f) "full" else if (it >= 0.5f) "half" else "empty" }
            val hv = Math.round(stats.battery / 10f * 2) / 2f           // corazones = bateria
            val fv = Math.round(stats.freeFrac * 10f * 2) / 2f           // hambre = almacenamiento libre
            for (i in 0 until 10) {
                im("heart_" + kind(hv, i), 2f + 16f * i, 0f)
                im("food_" + kind(fv, i), 348f - 16f * i, 0f)
            }
            im("xp_empty", 2f, 20f)
            if (stats.wifi > 0) im("xp_full", 2f, 20f, 364 * stats.wifi / 4)  // xp = wifi
            im("xp_digit_${stats.wifi}", 176f, 5f)
            im("hotbar_bg", 0f, 32f)
            im("hotbar_sel", 2f + 40f * sel, 34f)
        }
        for (i in 0..8) Box(Modifier.offset(u * (2f + 40f * i), u * 34f)) {
            Slot(e, SlotId(12, i), store.hot[i], u * 40f, u * 32f, hl = false, onTap = { onSel(i); e.onTap(it) })
        }
    }
}

@Composable
fun ChestAnim(frames: List<String>, sound: String, onDone: () -> Unit) {
    LaunchedEffect(frames) { Sfx.play(sound) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .5f)), contentAlignment = Alignment.Center) {
        FramePlayer(frames, 280.dp, 40, onDone)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChestGui(e0: Env, apps: List<AppInfo>, onClose: () -> Unit, onNewFolder: () -> Unit) {
    val ctx = LocalContext.current
    var edit by remember { mutableStateOf(false) }
    val e = e0.copy(edit = edit)
    val st = e.store
    val cfg = LocalConfiguration.current
    val pw = minOf(cfg.screenWidthDp - 12, 400).dp
    val u = pw / 352f
    val rows = remember(apps) {
        val l = apps.map { "a:" + it.pkg }
        (l + List(maxOf(54, (l.size + 8) / 9 * 9) - l.size) { "" }).chunked(9)
    }
    val chestAt = { i: Int -> rows.getOrNull(i / 9)?.getOrNull(i % 9) ?: "" }
    val ls = rememberLazyListState()
    var origin by remember { mutableStateOf(Offset.Zero) }
    var drag by remember { mutableStateOf<Pair<String, Offset>?>(null) }
    val scale = remember { Animatable(0.9f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, tween(160)) }

    fun at(id: SlotId): String = when (id.sec) { CH -> chestAt(id.i); HO -> st.home[id.i]; else -> st.hot[id.i] }
    fun put(id: SlotId, v: String) { if (id.sec == HO) st.home[id.i] = v else if (id.sec == HB) st.hot[id.i] = v }
    fun slotAt(p: Offset) = e.bounds.entries.firstOrNull { it.key.sec <= 2 && it.value.contains(p) }?.key
    fun move(from: SlotId, to: SlotId) {
        val src = at(from); if (src.isEmpty() || from == to) return
        if (to.sec == CH) { if (from.sec != CH && src.startsWith("a:")) put(from, ""); st.save(); return }
        val dst = at(to)
        if (dst.startsWith("f:") && src.startsWith("a:")) {
            val id = dst.drop(2); val f = st.folders[id] ?: return
            st.folders[id] = f.copy(pkgs = (f.pkgs + src.drop(2)).distinct())
            if (from.sec != CH) put(from, "")
        } else {
            put(to, src); if (from.sec != CH) put(from, dst)
        }
        st.save()
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f)).pointerInput(Unit) { detectTapGestures { onClose() } }) {
        Column(
            Modifier.align(Alignment.Center).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(pw, u * 442f)
                    .onGloballyPositioned { origin = it.positionInRoot() }
                    .pointerInput(Unit) { detectTapGestures { } }
                    .then(if (!edit) Modifier else Modifier.pointerInput(true) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val from = slotAt(down.position + origin) ?: return@awaitEachGesture
                            val c = at(from); if (c.isEmpty()) return@awaitEachGesture
                            val lp = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                            var pos = lp.position + origin
                            Sfx.play("pickup")
                            drag = c to pos; e.setTip(e.nameOf(c), Offset(pos.x, pos.y - 70f))
                            do {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                ch.consume()
                                pos = ch.position + origin
                                drag = c to pos; e.setTip(e.nameOf(c), Offset(pos.x, pos.y - 70f))
                            } while (ch.pressed)
                            slotAt(pos)?.let { move(from, it); Sfx.play("drop") }
                            drag = null; e.setTip(null, null)
                        }
                    })
            ) {
                Image(Tex.get(ctx, "gui_chest"), null, Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
                LazyColumn(
                    state = ls, flingBehavior = rememberSnapFlingBehavior(ls),
                    modifier = Modifier.offset(u * 14f, u * 34f).size(u * 324f, u * 216f)
                ) {
                    items(rows.size) { r ->
                        Row { for (c in 0..8) Slot(e, SlotId(CH, r * 9 + c), rows[r][c], u * 36f, u * 32f) }
                    }
                }
                for (r in 0..2) for (c in 0..8) Box(Modifier.offset(u * (14f + 36f * c), u * (276f + 36f * r))) {
                    Slot(e, SlotId(HO, r * 9 + c), st.home[r * 9 + c], u * 36f, u * 32f)
                }
                for (c in 0..8) Box(Modifier.offset(u * (14f + 36f * c), u * 392f)) {
                    Slot(e, SlotId(HB, c), st.hot[c], u * 36f, u * 32f)
                }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                McButton("Mover", edit) { edit = !edit; e.setTip(null, null); Sfx.play("toggle") }
                McButton("Solo ver", st.look) { st.toggleLook(); Sfx.play("toggle") }
                McButton("+ Carpeta") { Sfx.play("click"); onNewFolder() }
                McButton("Cerrar") { onClose() }
            }
            val hint = if (edit) "Mantén presionado un item y arrástralo"
                else if (st.look) "Solo ver: las apps no se abren, solo muestran su nombre" else ""
            if (hint.isNotEmpty()) Text(hint, color = Color.White, fontSize = 11.sp,
                fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 4.dp))
        }
        drag?.let { (c, p) ->
            Box(Modifier.offset { IntOffset((p.x - 18.dp.toPx()).toInt(), (p.y - 18.dp.toPx()).toInt()) }) {
                ItemIcon(e, c, 36.dp)
            }
        }
    }
}

@Composable
fun FolderGui(
    e: Env, id: String, closing: Boolean,
    onRequestClose: () -> Unit, onDismiss: () -> Unit, onDelete: () -> Unit
) {
    val ctx = LocalContext.current
    val f = e.store.folders[id] ?: return
    val cfg = LocalConfiguration.current
    val pw = minOf(cfg.screenWidthDp - 12, 400).dp
    val u = pw / 352f
    LaunchedEffect(closing) { Sfx.play(if (closing) "shulker_close" else "shulker_open") }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .65f)).pointerInput(Unit) { detectTapGestures { onRequestClose() } }) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            FramePlayer(if (closing) SHULKER_CLOSE else SHULKER_OPEN, 130.dp, 40) { if (closing) onDismiss() }
            if (!closing) {
                Box(Modifier.size(pw, u * 152f).pointerInput(Unit) { detectTapGestures { } }) {
                    Image(Tex.get(ctx, "gui_folder"), null, Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
                    Text(f.name, color = Color(0xFF404040), fontSize = 13.sp, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.offset(u * 16f, u * 11f))
                    for (r in 0..2) for (c in 0..8) {
                        val i = r * 9 + c; val pkg = f.pkgs.getOrNull(i)
                        Box(Modifier.offset(u * (14f + 36f * c), u * (34f + 36f * r))) {
                            Slot(e, SlotId(13, i), if (pkg != null) "a:$pkg" else "", u * 36f, u * 32f,
                                onLong = pkg?.let { p -> { e.store.folders[id] = f.copy(pkgs = f.pkgs - p); e.store.save(); Sfx.play("pickup") } })
                        }
                    }
                }
                Text("Mantén presionado para sacar una app", color = Color.White, fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    McButton("Eliminar") { onDelete() }
                    McButton("Cerrar") { onRequestClose() }
                }
            }
        }
    }
}

/** Un item (app o carpeta). Sin fondo propio: la textura la pone el panel. Al presionar: resalta y muestra el hover. */
@Composable
fun Slot(
    e: Env, id: SlotId, content: String, cell: Dp, icon: Dp, hl: Boolean = true,
    onTap: (String) -> Unit = e.onTap, onLong: (() -> Unit)? = null
) {
    DisposableEffect(id) { onDispose { e.bounds.remove(id) } }
    var down by remember { mutableStateOf(false) }
    val gest = if (!e.edit && content.isNotEmpty()) Modifier.pointerInput(content) {
        detectTapGestures(
            onPress = {
                down = true
                e.bounds[id]?.let { r -> e.setTip(e.nameOf(content), Offset(r.center.x, r.top)) }
                tryAwaitRelease(); down = false; e.setTip(null, null)
            },
            onTap = {
                Sfx.play("click")
                if (e.store.look && content.startsWith("a:"))
                    e.bounds[id]?.let { r -> e.flash(e.nameOf(content), Offset(r.center.x, r.top)) }
                else onTap(content)
            },
            onLongPress = onLong?.let { fn -> { _: Offset -> fn() } }
        )
    } else Modifier
    Box(
        Modifier.size(cell).onGloballyPositioned { e.bounds[id] = it.boundsInRoot() }
            .drawBehind {
                if (hl && down) {
                    val ic = icon.toPx()
                    drawRect(Color(0x80FFFFFF), Offset((size.width - ic) / 2, (size.height - ic) / 2), Size(ic, ic))
                }
            }.then(gest),
        contentAlignment = Alignment.Center
    ) { if (content.isNotEmpty()) ItemIcon(e, content, icon) }
}

@Composable
fun ItemIcon(e: Env, c: String, size: Dp) {
    val ctx = LocalContext.current
    if (c.startsWith("a:")) e.byPkg[c.drop(2)]?.let { Image(it.icon, it.label, Modifier.size(size)) }
    else if (c.startsWith("f:")) {
        val b = Tex.get(ctx, "shulker_00")
        Image(b, null, Modifier.height(size).aspectRatio(b.width.toFloat() / b.height), filterQuality = FilterQuality.None)
    }
}

/** Hover con tu cuadro de tooltip (nine-patch) y el nombre de la app. */
@Composable
fun Tooltip(text: String, anchor: Offset) {
    val ctx = LocalContext.current
    val img = Tex.get(ctx, "tooltip")
    Box(
        Modifier.layout { m, c ->
            val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
            layout(p.width, p.height) {
                p.place((anchor.x - p.width / 2).toInt().coerceIn(0, maxOf(0, c.maxWidth - p.width)),
                    (anchor.y - p.height - 8).toInt().coerceAtLeast(0))
            }
        }.drawBehind { nine(img, 9, size.width, size.height, 5.dp.toPx().toInt().coerceAtLeast(2), 0.96f) }
            .padding(horizontal = 11.dp, vertical = 8.dp)
    ) {
        Text(text, color = Color.White, fontSize = 13.sp, fontFamily = FontFamily.Monospace, maxLines = 1,
            style = TextStyle(shadow = Shadow(Color(0xFF3F3F3F), Offset(2f, 2f), 0f)))
    }
}

@Composable
fun McButton(t: String, on: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.height(34.dp)
            .drawBehind {
                drawRect(if (on) Color(0xFF5A8F3A) else Color(0xFF6F6F6F))
                drawRect(Color.White.copy(alpha = .35f), size = Size(size.width, 2.dp.toPx()))
                drawRect(Color.Black, style = Stroke(2.dp.toPx()))
            }
            .pointerInput(Unit) { detectTapGestures { onClick() } }.padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(t, color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            style = TextStyle(shadow = Shadow(Color(0xFF222222), Offset(2f, 2f), 0f)))
    }
}
