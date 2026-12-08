package com.example.blocklauncher

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

const val CH = 0   // cofre (todas las apps)
const val HO = 1   // inventario (inicio)
const val HB = 2   // hotbar
data class SlotId(val sec: Int, val i: Int)

data class Env(
    val byPkg: Map<String, AppInfo>, val store: Store, val bounds: HashMap<SlotId, Rect>,
    val edit: Boolean, val onTap: (String) -> Unit, val setTip: (String?, Offset?) -> Unit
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
    val store = remember { Store(ctx) }
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var stats by remember { mutableStateOf(readStats(ctx)) }
    var gui by remember { mutableStateOf(0) }          // 0 cerrado, 1 abriendo cofre, 2 abierto
    var openFolder by remember { mutableStateOf<String?>(null) }
    var tip by remember { mutableStateOf<Pair<String, Offset>?>(null) }
    var askName by remember { mutableStateOf(false) }
    val byPkg = remember(apps) { apps.associateBy { it.pkg } }
    val bounds = remember { HashMap<SlotId, Rect>() }

    LaunchedEffect(Unit) {
        apps = loadApps(ctx)
        if (!store.seeded && apps.isNotEmpty()) {
            apps.take(9).forEachIndexed { i, a -> store.hot[i] = "a:" + a.pkg }
            store.seeded = true; store.save()
        }
    }
    LaunchedEffect(Unit) { while (true) { stats = readStats(ctx); kotlinx.coroutines.delay(5000) } }
    BackHandler(gui != 0 || openFolder != null) { if (openFolder != null) openFolder = null else gui = 0 }

    val e = Env(byPkg, store, bounds, false,
        onTap = { c ->
            if (c.startsWith("a:")) {
                ctx.packageManager.getLaunchIntentForPackage(c.drop(2))?.let { ctx.startActivity(it) }
                gui = 0; openFolder = null
            } else if (c.startsWith("f:")) openFolder = c.drop(2)
        },
        setTip = { t, a -> tip = if (!t.isNullOrEmpty() && a != null) t to a else null }
    )

    fun createFolder(name: String) {
        val h = store.home.indexOf(""); val b = store.hot.indexOf("")
        if (h < 0 && b < 0) { Toast.makeText(ctx, "Inventario lleno", Toast.LENGTH_SHORT).show(); return }
        val id = System.currentTimeMillis().toString()
        store.folders[id] = Folder(name.ifBlank { "Carpeta" }, emptyList())
        if (h >= 0) store.home[h] = "f:$id" else store.hot[b] = "f:$id"
        store.save()
    }
    fun deleteFolder(id: String) {
        for (i in store.home.indices) if (store.home[i] == "f:$id") store.home[i] = ""
        for (i in store.hot.indices) if (store.hot[i] == "f:$id") store.hot[i] = ""
        store.folders.remove(id); store.save(); openFolder = null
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
        if (gui == 1) ChestOpening { gui = 2 }
        if (gui == 2) ChestGui(e, apps, onClose = { gui = 0 }, onNewFolder = { askName = true })
        openFolder?.let { id -> FolderGui(e, id, onClose = { openFolder = null }, onDelete = { deleteFolder(id) }) }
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

@Composable
fun HomeScreen(e: Env, store: Store, stats: Stats) {
    val cfg = LocalConfiguration.current
    val w = minOf(cfg.screenWidthDp - 16, 364).dp
    val slot = w / 9
    var sel by remember { mutableStateOf(0) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        Text("▲", color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.height(4.dp))
        for (r in 0..2) Row {
            for (c in 0..8) Slot(e, SlotId(11, r * 9 + c), store.home[r * 9 + c], slot, 1)
        }
        Spacer(Modifier.height(8.dp))
        StatusBars(stats, w)
        Spacer(Modifier.height(2.dp))
        Row {
            for (i in 0..8) Slot(e, SlotId(12, i), store.hot[i], slot, 2, selected = sel == i,
                onTap = { sel = i; e.onTap(it) })
        }
    }
}

@Composable
fun ChestOpening(onDone: () -> Unit) {
    val lift = remember { Animatable(0f) }
    LaunchedEffect(Unit) { lift.animateTo(1f, tween(450)); onDone() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .5f)), contentAlignment = Alignment.Center) {
        Block3D(220.dp, false, lift.value)
    }
}

@Composable
fun ChestGui(e0: Env, apps: List<AppInfo>, onClose: () -> Unit, onNewFolder: () -> Unit) {
    var edit by remember { mutableStateOf(false) }
    val e = e0.copy(edit = edit)
    val st = e.store
    val cfg = LocalConfiguration.current
    val pw = minOf(cfg.screenWidthDp - 16, 400).dp
    val slot = minOf((pw.value - 16f) / 9f, 40f).dp
    val chest = remember(apps) {
        val l = apps.map { "a:" + it.pkg }
        l + List(maxOf(54, (l.size + 8) / 9 * 9) - l.size) { "" }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var drag by remember { mutableStateOf<Pair<String, Offset>?>(null) }
    val scale = remember { Animatable(0.85f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, tween(180)) }

    fun at(id: SlotId): String = when (id.sec) { CH -> chest.getOrNull(id.i) ?: ""; HO -> st.home[id.i]; else -> st.hot[id.i] }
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
            Column(
                Modifier.width(pw)
                    .onGloballyPositioned { origin = it.positionInRoot() }
                    .drawBehind { panelBg() }
                    .pointerInput(Unit) { detectTapGestures { } }
                    .then(if (!edit) Modifier else Modifier.pointerInput(true) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val from = slotAt(down.position + origin) ?: return@awaitEachGesture
                            val c = at(from); if (c.isEmpty()) return@awaitEachGesture
                            val lp = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                            var pos = lp.position + origin
                            drag = c to pos; e.setTip(e.nameOf(c), Offset(pos.x, pos.y - 70f))
                            do {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                ch.consume()
                                pos = ch.position + origin
                                drag = c to pos; e.setTip(e.nameOf(c), Offset(pos.x, pos.y - 70f))
                            } while (ch.pressed)
                            slotAt(pos)?.let { move(from, it) }
                            drag = null; e.setTip(null, null)
                        }
                    })
                    .padding(8.dp)
            ) {
                PanelText("Cofre grande")
                Box(Modifier.height(slot * 6).verticalScroll(rememberScrollState())) {
                    Column {
                        chest.chunked(9).forEachIndexed { r, row ->
                            Row { row.forEachIndexed { c, v -> Slot(e, SlotId(CH, r * 9 + c), v, slot, 0) } }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                PanelText("Inventario")
                for (r in 0..2) Row { for (c in 0..8) Slot(e, SlotId(HO, r * 9 + c), st.home[r * 9 + c], slot, 0) }
                Spacer(Modifier.height(4.dp))
                Row { for (i in 0..8) Slot(e, SlotId(HB, i), st.hot[i], slot, 0) }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                McButton(if (edit) "Mover: SI" else "Mover: NO", edit) { edit = !edit; e.setTip(null, null) }
                McButton("+ Carpeta") { onNewFolder() }
                McButton("Cerrar") { onClose() }
            }
            if (edit) Text("Mantén presionado un item y arrástralo", color = Color.White, fontSize = 11.sp,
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
fun FolderGui(e: Env, id: String, onClose: () -> Unit, onDelete: () -> Unit) {
    val f = e.store.folders[id] ?: return
    val lift = remember { Animatable(0f) }
    LaunchedEffect(Unit) { lift.animateTo(1f, tween(350)) }
    val cfg = LocalConfiguration.current
    val pw = minOf(cfg.screenWidthDp - 16, 400).dp
    val slot = minOf((pw.value - 16f) / 9f, 40f).dp
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .65f)).pointerInput(Unit) { detectTapGestures { onClose() } }) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Block3D(110.dp, true, lift.value)
            Column(Modifier.width(pw).drawBehind { panelBg() }.pointerInput(Unit) { detectTapGestures { } }.padding(8.dp)) {
                PanelText(f.name)
                for (r in 0..2) Row {
                    for (c in 0..8) {
                        val i = r * 9 + c; val pkg = f.pkgs.getOrNull(i)
                        Slot(e, SlotId(13, i), if (pkg != null) "a:$pkg" else "", slot, 0,
                            onLong = pkg?.let { p -> { e.store.folders[id] = f.copy(pkgs = f.pkgs - p); e.store.save() } })
                    }
                }
            }
            Text("Mantén presionado para sacar una app", color = Color.White, fontSize = 11.sp,
                fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                McButton("Eliminar") { onDelete() }
                McButton("Cerrar") { onClose() }
            }
        }
    }
}

@Composable
fun Slot(
    e: Env, id: SlotId, content: String, size: Dp, style: Int, selected: Boolean = false,
    onTap: (String) -> Unit = e.onTap, onLong: (() -> Unit)? = null
) {
    DisposableEffect(id) { onDispose { e.bounds.remove(id) } }
    val gest = if (!e.edit && content.isNotEmpty()) Modifier.pointerInput(content) {
        detectTapGestures(
            onPress = {
                e.bounds[id]?.let { r -> e.setTip(e.nameOf(content), Offset(r.center.x, r.top)) }
                tryAwaitRelease(); e.setTip(null, null)
            },
            onTap = { onTap(content) },
            onLongPress = onLong?.let { f -> { _: Offset -> f() } }
        )
    } else Modifier
    Box(
        Modifier.size(size).onGloballyPositioned { e.bounds[id] = it.boundsInRoot() }
            .drawBehind { slotBg(style, selected) }.then(gest),
        contentAlignment = Alignment.Center
    ) { if (content.isNotEmpty()) ItemIcon(e, content, size * 0.78f) }
}

@Composable
fun ItemIcon(e: Env, c: String, size: Dp) {
    if (c.startsWith("a:")) e.byPkg[c.drop(2)]?.let { Image(it.icon, it.label, Modifier.size(size)) }
    else if (c.startsWith("f:")) Block3D(size, true, 0f)
}

@Composable
fun Tooltip(text: String, anchor: Offset) {
    Box(
        Modifier.layout { m, c ->
            val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
            layout(p.width, p.height) {
                p.place((anchor.x - p.width / 2).toInt().coerceIn(0, maxOf(0, c.maxWidth - p.width)),
                    (anchor.y - p.height - 8).toInt().coerceAtLeast(0))
            }
        }.background(Color(0xF0100010)).border(2.dp, Color(0xFF2D0A63)).padding(horizontal = 8.dp, vertical = 4.dp)
    ) { Text(text, color = Color.White, fontSize = 13.sp, fontFamily = FontFamily.Monospace, maxLines = 1) }
}

@Composable
fun PanelText(t: String) =
    Text(t, color = Color(0xFF404040), fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(bottom = 2.dp))

@Composable
fun McButton(t: String, on: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.height(34.dp)
            .drawBehind {
                drawRect(if (on) Color(0xFF5A8F3A) else Color(0xFF6F6F6F))
                drawRect(Color.White.copy(alpha = .35f), size = Size(size.width, 2.dp.toPx()))
                drawRect(Color.Black, style = Stroke(2.dp.toPx()))
            }
            .pointerInput(Unit) { detectTapGestures { onClick() } }.padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(t, color = Color.White, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            style = TextStyle(shadow = Shadow(Color(0xFF222222), Offset(2f, 2f), 0f)))
    }
}

private fun DrawScope.panelBg() {
    val t = 2.dp.toPx()
    drawRect(Color(0xFFC6C6C6))
    drawRect(Color.White, size = Size(size.width, t)); drawRect(Color.White, size = Size(t, size.height))
    drawRect(Color(0xFF555555), Offset(0f, size.height - t), Size(size.width, t))
    drawRect(Color(0xFF555555), Offset(size.width - t, 0f), Size(t, size.height))
    drawRect(Color.Black, style = Stroke(t))
}

private fun DrawScope.slotBg(style: Int, sel: Boolean) {
    val t = 2.dp.toPx()
    when (style) {
        0 -> {
            drawRect(Color(0xFF8B8B8B))
            drawRect(Color(0xFF373737), size = Size(size.width, t)); drawRect(Color(0xFF373737), size = Size(t, size.height))
            drawRect(Color.White, Offset(0f, size.height - t), Size(size.width, t))
            drawRect(Color.White, Offset(size.width - t, 0f), Size(t, size.height))
        }
        1 -> { drawRect(Color.Black.copy(alpha = .25f)); drawRect(Color.White.copy(alpha = .3f), style = Stroke(1.dp.toPx())) }
        else -> {
            drawRect(Color(0xFF2B2B2B).copy(alpha = .8f)); drawRect(Color(0xFF555555), style = Stroke(t))
            if (sel) drawRect(Color.White, style = Stroke(3.dp.toPx()))
        }
    }
}
