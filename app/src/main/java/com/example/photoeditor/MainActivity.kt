package com.example.photoeditor

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioAttributes
import android.media.ExifInterface
import android.media.MediaPlayer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Palet tema "Batu Gurun" (diambil dari CSS V5index_tema_html.html)
// ---------------------------------------------------------------------------
private val Accent = Color(0xFFE2763A)
private val TanBorder = Color(0xFFF2CFAE)
private val GoldBorder = Color(0xFFE0B070)
private val PressedBorder = Color(0xFFFFB347)
private val LockGreen = Color(0xFF22E03A)
private val LockRed = Color(0xFFFF4D4D)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MaterialTheme {
                PhotoEditorHome()
            }
        }
    }
}

/** Pemutar audio sederhana untuk tes. */
class MusicController {
    private var player: MediaPlayer? = null

    fun play(context: Context, uri: Uri, onDone: () -> Unit): Boolean {
        stop()
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            mp.setDataSource(context, uri)
            mp.setOnCompletionListener { onDone() }
            mp.prepare()
            mp.start()
            player = mp
            true
        } catch (e: Exception) {
            mp.release()
            false
        }
    }

    fun stop() {
        player?.let {
            try {
                if (it.isPlaying) it.stop()
            } catch (e: Exception) {
                // diabaikan
            }
            it.release()
        }
        player = null
    }
}

// ---------------------------------------------------------------------------
// Layar utama
// ---------------------------------------------------------------------------
@Composable
fun PhotoEditorHome() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val music = remember { MusicController() }
    val rock = ImageBitmap.imageResource(R.drawable.rock_bg)

    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var aspect by remember(photoUri) { mutableFloatStateOf(1f) }
    var musicName by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var showGrid by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    fun toast(msg: String) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    DisposableEffect(Unit) {
        onDispose { music.stop() }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) photoUri = uri
    }

    val musicPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val ok = music.play(context, uri) { musicName = null }
            if (ok) {
                musicName = queryDisplayName(context, uri) ?: "Audio"
            } else {
                musicName = null
                toast("Gagal memutar audio")
            }
        }
    }

    fun doSave() {
        val uri = photoUri ?: return
        if (isSaving) return
        isSaving = true
        scope.launch {
            val success = withContext(Dispatchers.IO) {
                try {
                    val bitmap = decodeBitmap(context, uri) ?: return@withContext false
                    val asPng = context.contentResolver.getType(uri) == "image/png"
                    saveToGallery(context, bitmap, asPng)
                } catch (e: Exception) {
                    false
                } catch (e: OutOfMemoryError) {
                    false
                }
            }
            isSaving = false
            toast(if (success) "Berhasil disimpan" else "Gagal menyimpan")
        }
    }

    val writePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted) doSave() else toast("Izin penyimpanan ditolak")
    }

    fun onExport() {
        if (photoUri == null) {
            toast("Pilih foto dulu")
        } else if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            writePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            doSave()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Latar pemandangan gurun + gradasi gelap atas/bawah
        Image(
            painter = painterResource(R.drawable.rock_bg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0x59000F28),
                            0.24f to Color(0x00000000),
                            0.68f to Color(0x00000000),
                            1.00f to Color(0x8C280E04)
                        )
                    )
                )
        )

        Column(modifier = Modifier.fillMaxSize()) {

            // 2. Top bar: 7 tombol kapsul
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .topBarBackground(rock)
            ) {
                Row(
                    modifier = Modifier
                        .statusBarsPadding()
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TopBtn(rock, Modifier.weight(1.7f), {
                        photoUri = null
                        showGrid = false
                    }) { TopLabel("◀ Home", 11.sp) }

                    TopBtn(rock, Modifier.weight(1f), { showGrid = !showGrid }) {
                        GridIcon(if (showGrid) PressedBorder else Color.White)
                    }

                    TopBtn(rock, Modifier.weight(1f), { toast("Efek: segera hadir") }) {
                        BrushIcon()
                    }

                    TopBtn(rock, Modifier.weight(1f), { toast("Bintang: segera hadir") }) {
                        StarIcon()
                    }

                    TopBtn(rock, Modifier.weight(1f), { toast("Reset: segera hadir") }) {
                        TopLabel("R", 16.sp)
                    }

                    TopBtn(rock, Modifier.weight(1f), { toast("Pilok: segera hadir") }) {
                        TopLabel("0", 15.sp)
                    }

                    val lockColor = if (locked) LockRed else LockGreen
                    TopBtn(
                        rock,
                        Modifier.weight(1f),
                        {
                            locked = !locked
                            toast(
                                if (locked) "Objek terkunci, tidak akan bergeser"
                                else "Kunci dibuka, objek bisa digeser"
                            )
                        },
                        borderColor = lockColor,
                        glowColor = lockColor
                    ) { LockIcon(open = !locked, color = lockColor) }
                }
            }

            // 3. Kanvas tengah
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                val current = photoUri
                val photoShape = RoundedCornerShape(16.dp)
                if (current == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(photoShape)
                            .background(Color(0x80280E04))
                            .border(1.dp, TanBorder.copy(alpha = 0.4f), photoShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Belum ada foto\nKetuk \"+ Foto\" untuk memilih",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(
                                shadow = Shadow(Color.Black, Offset(0f, 2f), 4f)
                            )
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .aspectRatio(aspect)
                            .glow(Accent, 12.dp, 16.dp, 0.6f)
                            .clip(photoShape)
                            .border(1.dp, Color.White.copy(alpha = 0.6f), photoShape)
                    ) {
                        AsyncImage(
                            model = current,
                            contentDescription = "Foto terpilih",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            onSuccess = { state ->
                                val sz = state.painter.intrinsicSize
                                if (sz.width > 0f && sz.height > 0f) {
                                    aspect = sz.width / sz.height
                                }
                            }
                        )
                        if (showGrid) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val line = Color.White.copy(alpha = 0.7f)
                                for (i in 1..2) {
                                    val x = size.width * i / 3f
                                    val y = size.height * i / 3f
                                    drawLine(line, Offset(x, 0f), Offset(x, size.height), 2f)
                                    drawLine(line, Offset(0f, y), Offset(size.width, y), 2f)
                                }
                            }
                        }
                    }
                }
            }

            // Info musik yang sedang diputar
            if (musicName != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x99280E04))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "♪ $musicName",
                        color = Color.White,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Stop",
                        color = Color(0xFFFFB26B),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clickable {
                                music.stop()
                                musicName = null
                            }
                            .padding(start = 12.dp)
                    )
                }
            }

            // 4. Bottom bar: 4 tombol kapsul besar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BottomBtn(rock, Modifier.weight(1f), 0.00f, 0.45f, { toast("Pensil: segera hadir") }) {
                    OutlinedText("✎ Pensil", 14.sp)
                }

                Box(modifier = Modifier.weight(1f)) {
                    BottomBtn(rock, Modifier.fillMaxWidth(), 0.17f, 0.48f, { menuOpen = true }) {
                        MenuIcon()
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        modifier = Modifier.background(Color(0xFF3A2216))
                    ) {
                        DropdownMenuItem(
                            text = { Text("Pilih Musik", color = Color.White) },
                            onClick = {
                                menuOpen = false
                                musicPicker.launch("audio/*")
                            }
                        )
                        if (musicName != null) {
                            DropdownMenuItem(
                                text = { Text("Stop Musik", color = Color.White) },
                                onClick = {
                                    menuOpen = false
                                    music.stop()
                                    musicName = null
                                }
                            )
                        }
                    }
                }

                BottomBtn(rock, Modifier.weight(1f), 0.67f, 0.50f, { photoPicker.launch("image/*") }) {
                    OutlinedText("+ Foto", 14.sp)
                }

                BottomBtn(rock, Modifier.weight(1f), 1.00f, 0.45f, { if (!isSaving) onExport() }) {
                    OutlinedText(if (isSaving) "..." else "Export", 14.sp)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Komponen tampilan bertekstur batu
// ---------------------------------------------------------------------------

/** Meniru CSS: background: gradient gelap + gambar batu (250% auto) pada posisi X% Y%. */
private fun Modifier.rockSurface(
    rock: ImageBitmap,
    shape: Shape,
    posX: Float,
    posY: Float,
    overlayTop: Float,
    overlayBottom: Float,
    borderColor: Color,
    pressed: Boolean
): Modifier = this
    .clip(shape)
    .drawBehind {
        val dw = size.width * 2.5f
        val dh = dw * rock.height / rock.width
        val ox = (size.width - dw) * posX
        val oy = (size.height - dh) * posY
        drawImage(
            image = rock,
            dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()),
            dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
            filterQuality = FilterQuality.Medium
        )
        drawRect(
            Brush.verticalGradient(
                listOf(
                    Color.Black.copy(alpha = overlayTop),
                    Color.Black.copy(alpha = overlayBottom)
                )
            )
        )
        if (pressed) drawRect(Color.White.copy(alpha = 0.18f))
    }
    .border(1.5.dp, if (pressed) PressedBorder else borderColor, shape)

@Composable
private fun RockButton(
    rock: ImageBitmap,
    onClick: () -> Unit,
    modifier: Modifier,
    shape: Shape,
    posX: Float,
    posY: Float,
    overlayTop: Float,
    overlayBottom: Float,
    borderColor: Color,
    content: @Composable BoxScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        modifier = modifier
            .rockSurface(rock, shape, posX, posY, overlayTop, overlayBottom, borderColor, pressed)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun TopBtn(
    rock: ImageBitmap,
    modifier: Modifier,
    onClick: () -> Unit,
    borderColor: Color = TanBorder.copy(alpha = 0.65f),
    glowColor: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .then(if (glowColor != null) Modifier.glow(glowColor, 8.dp, 12.dp, 0.9f) else Modifier)
    ) {
        RockButton(
            rock = rock,
            onClick = onClick,
            modifier = Modifier.matchParentSize(),
            shape = RoundedCornerShape(12.dp),
            posX = 0.30f,
            posY = 0.90f,
            overlayTop = 0.20f,
            overlayBottom = 0.40f,
            borderColor = borderColor,
            content = content
        )
    }
}

@Composable
private fun BottomBtn(
    rock: ImageBitmap,
    modifier: Modifier,
    posX: Float,
    posY: Float,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    RockButton(
        rock = rock,
        onClick = onClick,
        modifier = modifier.height(54.dp),
        shape = RoundedCornerShape(18.dp),
        posX = posX,
        posY = posY,
        overlayTop = 0.12f,
        overlayBottom = 0.28f,
        borderColor = GoldBorder,
        content = content
    )
}

/** Strip bar atas: foto batu bagian bawah + gelap, garis oranye di tepi bawah. */
private fun Modifier.topBarBackground(rock: ImageBitmap): Modifier = this.drawBehind {
    val dw = size.width
    val dh = dw * rock.height / rock.width
    val oy = (size.height - dh) * 0.88f
    drawImage(
        image = rock,
        dstOffset = IntOffset(0, oy.roundToInt()),
        dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
        filterQuality = FilterQuality.Medium
    )
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0x66220E05), Color(0x99220E05))
        )
    )
    val line = 2.dp.toPx()
    drawRect(Accent, topLeft = Offset(0f, size.height - line), size = Size(size.width, line))
}

/** Cahaya tepi (glow) berlapis di luar bentuk kapsul. */
private fun Modifier.glow(color: Color, radius: Dp, corner: Dp, intensity: Float): Modifier =
    this.drawBehind {
        val r = radius.toPx()
        val cr = corner.toPx()
        val steps = 5
        for (i in 1..steps) {
            val e = r * i / steps
            val a = intensity * (1f - i / (steps + 1f)) * 0.5f
            drawRoundRect(
                color = color.copy(alpha = a),
                topLeft = Offset(-e, -e),
                size = Size(size.width + 2 * e, size.height + 2 * e),
                cornerRadius = CornerRadius(cr + e),
                style = Stroke(width = r / steps)
            )
        }
    }

@Composable
private fun TopLabel(text: String, size: TextUnit) {
    Text(
        text = text,
        color = Color.White,
        fontSize = size,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        style = TextStyle(shadow = Shadow(Color.Black, Offset(0f, 2f), 4f))
    )
}

/** Teks putih dengan garis tepi hitam (meniru text-shadow 4 arah di CSS). */
@Composable
private fun OutlinedText(text: String, size: TextUnit) {
    Box {
        Text(
            text = text,
            color = Color.Black,
            fontSize = size,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(drawStyle = Stroke(width = 6f, join = StrokeJoin.Round))
        )
        Text(
            text = text,
            color = Color.White,
            fontSize = size,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

// ---------------------------------------------------------------------------
// Ikon digambar langsung dengan Canvas (tanpa library ikon tambahan)
// ---------------------------------------------------------------------------
@Composable
private fun GridIcon(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val w = size.width
        val sw = w * 0.09f
        val p = w * 0.12f
        drawRect(color, topLeft = Offset(p, p), size = Size(w - 2 * p, w - 2 * p), style = Stroke(sw))
        for (i in 1..2) {
            val t = p + (w - 2 * p) * i / 3f
            drawLine(color, Offset(t, p), Offset(t, w - p), sw)
            drawLine(color, Offset(p, t), Offset(w - p, t), sw)
        }
    }
}

@Composable
private fun BrushIcon() {
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        drawLine(
            color = Color(0xFFF6C58A),
            start = Offset(w * 0.40f, w * 0.60f),
            end = Offset(w * 0.84f, w * 0.16f),
            strokeWidth = w * 0.13f,
            cap = StrokeCap.Round
        )
        drawCircle(Color(0xFF1EA7F0), radius = w * 0.20f, center = Offset(w * 0.27f, w * 0.73f))
        drawCircle(
            Color(0xFF0B5FA5),
            radius = w * 0.20f,
            center = Offset(w * 0.27f, w * 0.73f),
            style = Stroke(w * 0.05f)
        )
    }
}

@Composable
private fun StarIcon() {
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val cx = w / 2f
        val cy = w / 2f + w * 0.03f
        val outer = w * 0.46f
        val inner = outer * 0.45f
        val path = Path()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) outer else inner
            val ang = -PI / 2 + i * PI / 5
            val x = cx + (r * cos(ang)).toFloat()
            val y = cy + (r * sin(ang)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, Color(0xFFFFD54A))
        drawPath(path, Color(0xFFB8860B), style = Stroke(w * 0.06f, join = StrokeJoin.Round))
    }
}

@Composable
private fun LockIcon(open: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val sw = w * 0.10f
        val bodyTop = w * 0.46f
        val bodyH = w * 0.42f
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.18f, bodyTop),
            size = Size(w * 0.64f, bodyH),
            cornerRadius = CornerRadius(w * 0.08f),
            style = Stroke(sw)
        )
        drawCircle(color, radius = w * 0.06f, center = Offset(w * 0.5f, bodyTop + bodyH / 2f))
        val arcSize = Size(w * 0.40f, w * 0.40f)
        val arcTop = Offset(w * 0.30f, w * 0.10f)
        drawLine(color, Offset(w * 0.30f, w * 0.30f), Offset(w * 0.30f, bodyTop), sw, StrokeCap.Round)
        if (open) {
            drawArc(color, 180f, 115f, false, arcTop, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
        } else {
            drawArc(color, 180f, 180f, false, arcTop, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
            drawLine(color, Offset(w * 0.70f, w * 0.30f), Offset(w * 0.70f, bodyTop), sw, StrokeCap.Round)
        }
    }
}

@Composable
private fun MenuIcon() {
    Canvas(modifier = Modifier.size(24.dp)) {
        val w = size.width
        val sw = w * 0.10f
        val outline = Color.Black
        for (y in listOf(0.27f, 0.50f, 0.73f)) {
            drawLine(outline, Offset(w * 0.17f, w * y), Offset(w * 0.83f, w * y), sw * 1.9f, StrokeCap.Round)
        }
        for (y in listOf(0.27f, 0.50f, 0.73f)) {
            drawLine(Color.White, Offset(w * 0.17f, w * y), Offset(w * 0.83f, w * y), sw, StrokeCap.Round)
        }
    }
}

// ---------------------------------------------------------------------------
// Fungsi bantu (tidak berubah): nama file, decode gambar, simpan ke galeri
// ---------------------------------------------------------------------------
private fun queryDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    } catch (e: Exception) {
        null
    }
}

/** Decode gambar (dengan batas ukuran agar hemat memori) dan terapkan rotasi EXIF. */
private fun decodeBitmap(context: Context, uri: Uri, maxSide: Int = 4096): Bitmap? {
    val resolver = context.contentResolver

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) {
        sample *= 2
    }

    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null

    val orientation = try {
        resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (e: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }

    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

/** Simpan bitmap ke Pictures/PhotoEditor lewat MediaStore (Android 10+) atau file + media scan (lama). */
@Suppress("DEPRECATION")
private fun saveToGallery(context: Context, bitmap: Bitmap, asPng: Boolean): Boolean {
    val ext = if (asPng) "png" else "jpg"
    val mime = if (asPng) "image/png" else "image/jpeg"
    val format = if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val name = "PhotoEditor_$stamp.$ext"

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/PhotoEditor"
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return false
        return try {
            val written = resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(format, 95, out)
            } ?: throw IOException("Tidak bisa membuka output stream")
            if (!written) throw IOException("Kompres gagal")
            val done = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
            true
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            false
        }
    } else {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "PhotoEditor"
        )
        if (!dir.exists() && !dir.mkdirs()) return false
        val file = File(dir, name)
        return try {
            val written = FileOutputStream(file).use { out ->
                bitmap.compress(format, 95, out)
            }
            if (!written) throw IOException("Kompres gagal")
            MediaScannerConnection.scanFile(
                context,
                arrayOf(file.absolutePath),
                arrayOf(mime),
                null
            )
            true
        } catch (e: Exception) {
            file.delete()
            false
        }
    }
}
