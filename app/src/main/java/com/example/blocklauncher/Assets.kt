package com.example.blocklauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay

val CHEST_OPEN = (0..16).map { "chest_%02d".format(it) }
val CHEST_CLOSE = (24..40).map { "chest_%02d".format(it) }
val SHULKER_OPEN = (0..11).map { "shulker_%02d".format(it) }
val SHULKER_CLOSE = (36..45).map { "shulker_%02d".format(it) }

/** Texturas (tus imagenes recortadas) en res/drawable-nodpi, con cache. */
object Tex {
    private val cache = HashMap<String, ImageBitmap>()
    fun get(ctx: Context, name: String): ImageBitmap = cache.getOrPut(name) {
        val id = ctx.resources.getIdentifier(name, "drawable", ctx.packageName)
        val bmp = if (id != 0) BitmapFactory.decodeResource(ctx.resources, id, BitmapFactory.Options().apply { inScaled = false }) else null
        (bmp ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)).asImageBitmap()
    }
    fun preload(ctx: Context) {
        (CHEST_OPEN + CHEST_CLOSE + SHULKER_OPEN + SHULKER_CLOSE +
            listOf("gui_chest", "gui_folder", "tooltip", "hotbar_bg", "hotbar_sel", "xp_empty", "xp_full",
                "heart_full", "heart_half", "heart_empty", "food_full", "food_half", "food_empty") +
            (0..4).map { "xp_digit_$it" }).forEach { get(ctx, it) }
    }
}

/**
 * Sonidos: se cargan de res/raw si existen (los que falten simplemente no suenan).
 * Nombres: chest_open, chest_close, shulker_open, shulker_close, click, pickup, drop, toggle,
 *          folder_create, folder_delete
 */
object Sfx {
    private var pool: SoundPool? = null
    private val ids = HashMap<String, Int>()
    fun init(ctx: Context) {
        if (pool != null) return
        val p = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build()
        pool = p
        listOf("chest_open", "chest_close", "shulker_open", "shulker_close", "click", "pickup", "drop",
            "toggle", "folder_create", "folder_delete").forEach { n ->
            val rid = ctx.resources.getIdentifier(n, "raw", ctx.packageName)
            if (rid != 0) ids[n] = p.load(ctx, rid, 1)
        }
    }
    fun play(n: String) { ids[n]?.let { pool?.play(it, 1f, 1f, 1, 0, 1f) } }
}

/** Reproduce los frames una vez y se queda en el ultimo. */
@Composable
fun FramePlayer(names: List<String>, height: Dp, msPerFrame: Long = 40, onDone: () -> Unit = {}) {
    val ctx = LocalContext.current
    var idx by remember(names) { mutableStateOf(0) }
    LaunchedEffect(names) {
        for (i in names.indices) { idx = i; delay(msPerFrame) }
        onDone()
    }
    val bmp = Tex.get(ctx, names[idx])
    Image(bmp, null, Modifier.height(height).aspectRatio(bmp.width.toFloat() / bmp.height), filterQuality = FilterQuality.None)
}

/** Dibuja un nine-patch (esquinas de c px en la imagen) con esquinas de k px en pantalla. */
fun DrawScope.nine(b: ImageBitmap, c: Int, w: Float, h: Float, k: Int, alpha: Float = 1f) {
    val W = Math.round(w); val H = Math.round(h); val m = b.width - 2 * c
    fun part(sx: Int, sy: Int, sw: Int, sh: Int, dx: Int, dy: Int, dw: Int, dh: Int) =
        drawImage(b, IntOffset(sx, sy), IntSize(sw, sh), IntOffset(dx, dy), IntSize(dw, dh), alpha = alpha, filterQuality = FilterQuality.None)
    part(0, 0, c, c, 0, 0, k, k); part(c + m, 0, c, c, W - k, 0, k, k)
    part(0, c + m, c, c, 0, H - k, k, k); part(c + m, c + m, c, c, W - k, H - k, k, k)
    part(c, 0, m, c, k, 0, W - 2 * k, k); part(c, c + m, m, c, k, H - k, W - 2 * k, k)
    part(0, c, c, m, 0, k, k, H - 2 * k); part(c + m, c, c, m, W - k, k, k, H - 2 * k)
    part(c, c, m, m, k, k, W - 2 * k, H - 2 * k)
}
