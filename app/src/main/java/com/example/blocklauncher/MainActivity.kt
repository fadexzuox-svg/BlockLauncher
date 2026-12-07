package com.example.blocklauncher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.Image
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppInfo(val label: String, val pkg: String, val icon: ImageBitmap)

private val Stone = Color(0xFF7F7F7F)
private val StoneDark = Color(0xFF373737)
private val StoneLight = Color(0xFFC6C6C6)
private val Pixel = FontFamily.Monospace

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { LauncherRoot() }
    }
}

suspend fun loadApps(ctx: Context): List<AppInfo> = withContext(Dispatchers.Default) {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    pm.queryIntentActivities(intent, 0)
        .filter { it.activityInfo.packageName != ctx.packageName }
        .map {
            AppInfo(
                it.loadLabel(pm).toString(),
                it.activityInfo.packageName,
                it.loadIcon(pm).toBitmap(96, 96).asImageBitmap()
            )
        }
        .sortedBy { it.label.lowercase() }
}

fun launch(ctx: Context, pkg: String) {
    ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { ctx.startActivity(it) }
}

@Composable
fun LauncherRoot() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("hotbar", Context.MODE_PRIVATE) }
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var pinned by remember {
        mutableStateOf(prefs.getString("slots", "")!!.split(",").filter { it.isNotBlank() })
    }
    var drawerOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { apps = loadApps(ctx) }
    BackHandler(drawerOpen) { drawerOpen = false }

    fun savePinned(list: List<String>) {
        pinned = list
        prefs.edit().putString("slots", list.joinToString(",")).apply()
    }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, drag -> if (drag < -25f) drawerOpen = true }
            }
    ) {
        WorldBackground()
        HomeScreen(
            apps = apps,
            pinned = pinned,
            onOpenDrawer = { drawerOpen = true },
            onUnpin = { savePinned(pinned - it) }
        )
        if (drawerOpen) {
            Drawer(
                apps = apps,
                onClose = { drawerOpen = false },
                onPin = { pkg ->
                    if (pkg in pinned) return@Drawer
                    if (pinned.size >= 9) {
                        Toast.makeText(ctx, "Hotbar llena", Toast.LENGTH_SHORT).show()
                    } else {
                        savePinned(pinned + pkg)
                        Toast.makeText(ctx, "Añadida a la hotbar", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }
}

@Composable
fun WorldBackground() {
    Canvas(Modifier.fillMaxSize()) {
        val block = 24.dp.toPx()
        drawRect(Color(0xFF78A7FF)) // cielo
        // nubes de pixeles
        val cloud = Color(0xFFFFFFFF).copy(alpha = 0.85f)
        listOf(Offset(2f, 3f), Offset(8f, 6f), Offset(5f, 11f)).forEach { o ->
            for (i in 0..3) drawRect(cloud, Offset((o.x + i) * block, o.y * block), Size(block, block))
            drawRect(cloud, Offset((o.x + 1) * block, (o.y - 1) * block), Size(block * 2, block))
        }
        // suelo: pasto + tierra
        val rows = 4
        val top = size.height - rows * block
        var x = 0f
        var i = 0
        while (x < size.width) {
            val g = if (i % 3 == 0) Color(0xFF4C9A2A) else Color(0xFF5DB33A)
            drawRect(g, Offset(x, top), Size(block, block))
            for (r in 1 until rows) {
                val d = if ((i + r) % 2 == 0) Color(0xFF8B5A2B) else Color(0xFF7A4E24)
                drawRect(d, Offset(x, top + r * block), Size(block, block))
            }
            x += block; i++
        }
    }
}

@Composable
fun HomeScreen(
    apps: List<AppInfo>,
    pinned: List<String>,
    onOpenDrawer: () -> Unit,
    onUnpin: (String) -> Unit
) {
    var time by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val f = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) { time = f.format(Date()); delay(1000) }
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(40.dp))
        Text(time, fontFamily = Pixel, fontWeight = FontWeight.Bold, fontSize = 56.sp, color = Color.White)
        Spacer(Modifier.weight(1f))
        Text(
            "▲ desliza hacia arriba ▲",
            fontFamily = Pixel, fontSize = 12.sp, color = Color.White,
            modifier = Modifier.combinedClickableCompat(onOpenDrawer)
        )
        Spacer(Modifier.height(8.dp))
        Hotbar(apps, pinned, onUnpin)
    }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.combinedClickableCompat(onClick: () -> Unit) = this.combinedClickable(onClick = onClick)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Hotbar(apps: List<AppInfo>, pinned: List<String>, onUnpin: (String) -> Unit) {
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().background(StoneDark).border(3.dp, Color.Black).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        for (slot in 0 until 9) {
            val app = pinned.getOrNull(slot)?.let { p -> apps.firstOrNull { it.pkg == p } }
            Box(
                Modifier
                    .weight(1f).aspectRatio(1f)
                    .background(Stone)
                    .border(2.dp, StoneLight.copy(alpha = 0.6f))
                    .then(
                        if (app != null) Modifier.combinedClickable(
                            onClick = { launch(ctx, app.pkg) },
                            onLongClick = { onUnpin(app.pkg) }
                        ) else Modifier
                    )
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                if (app != null) Image(app.icon, app.label, Modifier.fillMaxSize())
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Drawer(apps: List<AppInfo>, onClose: () -> Unit, onPin: (String) -> Unit) {
    val ctx = LocalContext.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(12.dp).background(StoneLight).border(4.dp, StoneDark).padding(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Inventario", fontFamily = Pixel, fontWeight = FontWeight.Bold,
                    fontSize = 20.sp, color = StoneDark, modifier = Modifier.weight(1f))
                Text("[X]", fontFamily = Pixel, fontWeight = FontWeight.Bold,
                    fontSize = 20.sp, color = StoneDark,
                    modifier = Modifier.combinedClickable(onClick = onClose).padding(8.dp))
            }
            Text("Toque largo = añadir a la hotbar", fontFamily = Pixel, fontSize = 11.sp, color = StoneDark)
            Spacer(Modifier.height(8.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(apps, key = { it.pkg }) { app ->
                    Column(
                        Modifier
                            .background(Stone)
                            .border(2.dp, StoneDark)
                            .combinedClickable(
                                onClick = { launch(ctx, app.pkg); onClose() },
                                onLongClick = { onPin(app.pkg) }
                            )
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(app.icon, app.label, Modifier.size(44.dp))
                        Text(app.label, fontFamily = Pixel, fontSize = 10.sp, color = Color.White,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
