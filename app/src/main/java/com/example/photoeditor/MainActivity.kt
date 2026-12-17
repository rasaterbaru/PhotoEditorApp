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
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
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
                AppRoot()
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
fun PhotoEditorHome(
    photoUri: Uri?,
    onPhotoChange: (Uri?) -> Unit,
    onHome: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val music = remember { MusicController() }
    val rock = ImageBitmap.imageResource(R.drawable.rock_bg)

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
        if (uri != null) onPhotoChange(uri)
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
                    val type = context.contentResolver.getType(uri)
                    val asPng = type == "image/png" ||
                        uri.path?.endsWith(".png", ignoreCase = true) == true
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
                    TopBtn(rock, Modifier.weight(1.7f), onHome) { TopLabel("◀ Home", 11.sp) }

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
private fun OutlinedText(
    text: String,
    size: TextUnit,
    outline: Color = Color.Black,
    strokeWidth: Float = 6f
) {
    Box {
        Text(
            text = text,
            color = outline,
            fontSize = size,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(drawStyle = Stroke(width = strokeWidth, join = StrokeJoin.Round))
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
// Navigasi: Halaman Awal <-> Editor
// ---------------------------------------------------------------------------
@Composable
fun AppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // rememberSaveable: tetap ada saat layar diputar. Foto terakhir disimpan di sini
    // supaya tetap muncul di bingkai emas setelah kembali dari editor.
    var inEditor by rememberSaveable { mutableStateOf(false) }
    var photoUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    // Tombol Back HP: dari editor kembali ke Halaman Awal. Di Halaman Awal -> keluar aplikasi.
    BackHandler(enabled = inEditor) { inEditor = false }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            photoUri = uri
            inEditor = true
        }
    }

    fun openPrepared(prepare: () -> Uri?) {
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                try {
                    prepare()
                } catch (e: Exception) {
                    null
                }
            }
            if (uri != null) {
                photoUri = uri
                inEditor = true
            } else {
                Toast.makeText(context, "Gagal menyiapkan gambar", Toast.LENGTH_SHORT).show()
            }
        }
    }

    if (inEditor) {
        PhotoEditorHome(
            photoUri = photoUri,
            onPhotoChange = { photoUri = it },
            onHome = { inEditor = false }
        )
    } else {
        HomeScreen(
            photoUri = photoUri,
            onFrameClick = {
                if (photoUri != null) {
                    inEditor = true
                } else {
                    Toast.makeText(context, "Belum ada foto. Ketuk \"Get a Picture\"", Toast.LENGTH_SHORT).show()
                }
            },
            onGetPicture = { picker.launch("image/*") },
            onDraw = { inEditor = true },
            onSample = { openPrepared { createSamplePhoto(context) } },
            onBlank = { openPrepared { createBlankCanvas(context) } }
        )
    }
}

/** Kanvas putih persegi (1080x1080) disimpan di cache agar bisa dibuka seperti foto biasa. */
private fun createBlankCanvas(context: Context): Uri? {
    val file = File(context.cacheDir, "blank_canvas.png")
    val bmp = Bitmap.createBitmap(1080, 1080, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.WHITE)
    return try {
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Uri.fromFile(file)
    } catch (e: IOException) {
        null
    } finally {
        bmp.recycle()
    }
}

/** Foto bawaan = gambar R.drawable.rock_bg, disalin ke cache. */
private fun createSamplePhoto(context: Context): Uri? {
    val file = File(context.cacheDir, "sample_photo.jpg")
    return try {
        context.resources.openRawResource(R.drawable.rock_bg).use { input ->
            FileOutputStream(file).use { out -> input.copyTo(out) }
        }
        Uri.fromFile(file)
    } catch (e: Exception) {
        null
    }
}

// ---------------------------------------------------------------------------
// HALAMAN AWAL (Home Screen)
// ---------------------------------------------------------------------------
@Composable
fun HomeScreen(
    photoUri: Uri?,
    onFrameClick: () -> Unit,
    onGetPicture: () -> Unit,
    onDraw: () -> Unit,
    onSample: () -> Unit,
    onBlank: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.rock_bg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val frameSize = minOf(maxWidth * 0.56f, maxHeight * 0.27f).coerceAtLeast(120.dp)
            val cw = minOf(maxWidth, 520.dp)

            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.weight(0.45f))

                LogoFrame(photoUri = photoUri, frameSize = frameSize, onFrameClick = onFrameClick)

                Spacer(modifier = Modifier.weight(0.55f))

                // Baris 1: Get a Picture (terbesar, biru)
                GlossyPill(
                    modifier = Modifier.width(cw * 0.84f).height(cw * 0.20f),
                    top = Color(0xFF6FD0FF),
                    mid = Color(0xFF1E88FF),
                    bottom = Color(0xFF0B4FD0),
                    edge = Color(0xFF0A2A7A),
                    label = "Get a Picture",
                    labelSize = (cw.value * 0.062f).sp,
                    textOutline = Color(0xFF0B1F5C),
                    onClick = onGetPicture,
                    icon = { s -> CameraIcon(s) }
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Baris 2: Menggambar (sedang, hijau)
                GlossyPill(
                    modifier = Modifier.width(cw * 0.62f).height(cw * 0.15f),
                    top = Color(0xFFB5F25A),
                    mid = Color(0xFF4DC321),
                    bottom = Color(0xFF2A8A10),
                    edge = Color(0xFF145A0A),
                    label = "Menggambar",
                    labelSize = (cw.value * 0.052f).sp,
                    textOutline = Color(0xFF0D3A08),
                    onClick = onDraw,
                    icon = { s -> GalleryIcon(s) }
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Baris 3: dua tombol sejajar
                Row(
                    modifier = Modifier.width(cw * 0.96f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlossyPill(
                        modifier = Modifier.weight(1f).height(cw * 0.13f),
                        top = Color(0xFFC98CFF),
                        mid = Color(0xFF8A3DE8),
                        bottom = Color(0xFF5518B0),
                        edge = Color(0xFF34106F),
                        label = "Pakai Foto Bawaan",
                        labelSize = (cw.value * 0.029f).sp,
                        textOutline = Color(0xFF2A0C5C),
                        onClick = onSample,
                        icon = { s -> PaletteIcon(s) }
                    )
                    GlossyPill(
                        modifier = Modifier.weight(1f).height(cw * 0.13f),
                        top = Color(0xFFFFC55A),
                        mid = Color(0xFFFF8A1E),
                        bottom = Color(0xFFE05200),
                        edge = Color(0xFF6E2A00),
                        label = "Kanvas Kosong",
                        labelSize = (cw.value * 0.029f).sp,
                        textOutline = Color(0xFF4A1C00),
                        onClick = onBlank,
                        icon = { s -> PaintBrushIcon(s) }
                    )
                }

                Spacer(modifier = Modifier.weight(0.8f))
            }
        }
    }
}

/** Balon "Super PRO" + bingkai emas; ekor balon menempel di atas bingkai. */
@Composable
private fun LogoFrame(photoUri: Uri?, frameSize: Dp, onFrameClick: () -> Unit) {
    val bubbleW = frameSize * 1.2f
    val bodyH = bubbleW * 0.50f
    val tailH = bodyH * 0.42f
    val frameTop = bodyH * 0.88f

    Box(
        modifier = Modifier
            .width(bubbleW)
            .height(frameTop + frameSize)
    ) {
        GoldFrame(
            photoUri = photoUri,
            frameSize = frameSize,
            onClick = onFrameClick,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
        SpeechBubble(
            width = bubbleW,
            bodyH = bodyH,
            tailH = tailH,
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}

@Composable
private fun SpeechBubble(width: Dp, bodyH: Dp, tailH: Dp, modifier: Modifier) {
    Box(modifier = modifier.size(width, bodyH + tailH)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val bh = size.height * (bodyH / (bodyH + tailH))
            val t = w * 0.022f // tebal garis tepi yang terlihat
            val black = Color(0xFF111111)
            val fill = Brush.verticalGradient(
                colors = listOf(Color.White, Color(0xFFE6E6FA)),
                startY = 0f,
                endY = size.height
            )

            val ovalTopLeft = Offset(t, t)
            val ovalSize = Size(w - 2 * t, bh - 2 * t)

            val tail = Path().apply {
                moveTo(w * 0.56f, bh * 0.78f)
                quadraticBezierTo(w * 0.64f, bh * 1.12f, w * 0.69f, size.height - t)
                quadraticBezierTo(w * 0.80f, bh * 1.08f, w * 0.86f, bh * 0.70f)
                close()
            }

            // 1) garis tepi hitam (tebal dua kali, separuh dalam ditimpa isian)
            drawOval(black, ovalTopLeft, ovalSize, style = Stroke(t * 2f))
            drawPath(tail, black, style = Stroke(t * 2f, join = StrokeJoin.Round))
            // 2) isian putih menyatu antara badan dan ekor
            drawOval(fill, ovalTopLeft, ovalSize)
            drawPath(tail, fill)
            // 3) kilau glossy di bagian atas
            drawOval(
                Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0f)),
                    startY = bh * 0.06f,
                    endY = bh * 0.52f
                ),
                Offset(w * 0.12f, bh * 0.07f),
                Size(w * 0.76f, bh * 0.45f)
            )
            sparkle(Offset(w * 0.05f, bh * 0.12f), w * 0.05f)
            sparkle(Offset(w * 0.97f, bh * 0.50f), w * 0.04f)
        }

        Column(
            modifier = Modifier
                .width(width)
                .height(bodyH),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            SuperLogoText((width.value * 0.25f).sp)
            Text(
                text = "PRO",
                color = Color(0xFF1B1B3A),
                fontSize = (width.value * 0.13f).sp,
                fontWeight = FontWeight.Black,
                fontStyle = FontStyle.Italic,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(end = width * 0.20f)
                    .offset(y = bodyH * -0.08f)
            )
        }
    }
}

/** Teks "Super" hijau -> oranye dengan outline hitam tebal ala game. */
@Composable
private fun SuperLogoText(size: TextUnit) {
    val density = LocalDensity.current.density
    val brush = Brush.horizontalGradient(
        colorStops = arrayOf(
            0.00f to Color(0xFF8BE02A),
            0.50f to Color(0xFF4CAF1A),
            0.56f to Color(0xFFFF9A1F),
            1.00f to Color(0xFFF26A0A)
        )
    )
    Box {
        Text(
            text = "Super",
            color = Color.Black,
            fontSize = size,
            fontWeight = FontWeight.Black,
            letterSpacing = (-1).sp,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                drawStyle = Stroke(width = size.value * 0.16f * density, join = StrokeJoin.Round)
            )
        )
        Text(
            text = "Super",
            fontSize = size,
            fontWeight = FontWeight.Black,
            letterSpacing = (-1).sp,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(brush = brush)
        )
    }
}

/** Bingkai emas 3D mengilap. Isi: foto terakhir (muat pas) atau putih bersih. */
@Composable
private fun GoldFrame(photoUri: Uri?, frameSize: Dp, onClick: () -> Unit, modifier: Modifier) {
    val thick = frameSize * 0.10f
    Box(
        modifier = modifier
            .size(frameSize)
            .clickable(onClick = onClick)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val r = w * 0.035f
            val o = w * 0.014f
            val hl = w * 0.012f

            // sisi luar gelap
            drawRoundRect(Color(0xFF3D2A00), Offset.Zero, Size(w, h), CornerRadius(r))
            // badan emas bergradasi
            drawRoundRect(
                Brush.verticalGradient(
                    listOf(Color(0xFFFFF59D), Color(0xFFFFD600), Color(0xFFF9A825), Color(0xFFFFC107))
                ),
                Offset(o, o),
                Size(w - 2 * o, h - 2 * o),
                CornerRadius(r * 0.8f)
            )
            // kilau bevel: terang di atas/kiri, gelap di bawah/kanan
            val e = o * 2.4f
            drawLine(Color.White.copy(alpha = 0.8f), Offset(e, e), Offset(w - e, e), hl * 1.8f, StrokeCap.Round)
            drawLine(Color.White.copy(alpha = 0.5f), Offset(e, e), Offset(e, h - e), hl * 1.8f, StrokeCap.Round)
            drawLine(Color(0xFFA86A00).copy(alpha = 0.85f), Offset(e, h - e), Offset(w - e, h - e), hl * 1.8f, StrokeCap.Round)
            drawLine(Color(0xFFA86A00).copy(alpha = 0.85f), Offset(w - e, e), Offset(w - e, h - e), hl * 1.8f, StrokeCap.Round)
            // rim dalam yang lebih gelap
            val t = w * 0.10f - hl * 2f
            drawRoundRect(
                Color(0xFFB57F00),
                Offset(t, t),
                Size(w - 2 * t, h - 2 * t),
                CornerRadius(4f)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(thick)
                .background(Color.White)
                .border(1.dp, Color(0xFFBDBDBD)),
            contentAlignment = Alignment.Center
        ) {
            if (photoUri != null) {
                AsyncImage(
                    model = photoUri,
                    contentDescription = "Foto terakhir",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // kilau bintang kecil
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            sparkle(Offset(w * 0.01f, h * 0.12f), w * 0.07f)
            sparkle(Offset(w * 1.00f, h * 0.58f), w * 0.07f)
            sparkle(Offset(w * 0.00f, h * 0.97f), w * 0.06f)
        }
    }
}

/** Bintang kilau 4 sudut. */
private fun DrawScope.sparkle(center: Offset, r: Float, color: Color = Color.White) {
    val k = r * 0.16f
    val path = Path().apply {
        moveTo(center.x, center.y - r)
        lineTo(center.x + k, center.y - k)
        lineTo(center.x + r, center.y)
        lineTo(center.x + k, center.y + k)
        lineTo(center.x, center.y + r)
        lineTo(center.x - k, center.y + k)
        lineTo(center.x - r, center.y)
        lineTo(center.x - k, center.y - k)
        close()
    }
    drawCircle(color.copy(alpha = 0.25f), r * 0.7f, center)
    drawPath(path, color)
}

/** Tombol kapsul glossy 3D: highlight atas, bayangan bawah, garis pemisah ikon | teks. */
@Composable
private fun GlossyPill(
    modifier: Modifier,
    top: Color,
    mid: Color,
    bottom: Color,
    edge: Color,
    label: String,
    labelSize: TextUnit,
    textOutline: Color,
    onClick: () -> Unit,
    icon: @Composable (Dp) -> Unit
) {
    val shape = RoundedCornerShape(50)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()

    BoxWithConstraints(
        modifier = modifier
            .offset { IntOffset(0, if (pressed) 3.dp.roundToPx() else 0) }
            .drawBehind {
                val dy = size.height * 0.10f
                val r = size.height / 2f
                drawRoundRect(
                    Color.Black.copy(alpha = 0.18f),
                    Offset(-3f, dy + 3f),
                    Size(size.width + 6f, size.height),
                    CornerRadius(r + 3f)
                )
                drawRoundRect(
                    Color.Black.copy(alpha = 0.35f),
                    Offset(0f, dy),
                    size,
                    CornerRadius(r)
                )
            }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(top, mid, bottom)))
            .drawBehind {
                val w = size.width
                val h = size.height
                // highlight mengilap di separuh atas
                drawRoundRect(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.75f),
                            Color.White.copy(alpha = 0.10f)
                        ),
                        startY = h * 0.06f,
                        endY = h * 0.54f
                    ),
                    Offset(h * 0.10f, h * 0.06f),
                    Size(w - h * 0.20f, h * 0.48f),
                    CornerRadius(h * 0.24f)
                )
                // rim terang tipis di dalam
                drawRoundRect(
                    Color.White.copy(alpha = 0.35f),
                    Offset(h * 0.04f, h * 0.04f),
                    Size(w - h * 0.08f, h - h * 0.08f),
                    CornerRadius(h / 2f),
                    style = Stroke(h * 0.03f)
                )
                if (pressed) drawRect(Color.White.copy(alpha = 0.15f))
            }
            .border(3.dp, edge, shape)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val h = maxHeight
        Row(
            modifier = Modifier.padding(horizontal = h * 0.22f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            icon(h * 0.60f)
            Spacer(modifier = Modifier.width(h * 0.16f))
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(h * 0.50f)
                    .clip(RoundedCornerShape(1.dp))
                    .background(Color(0xB3FFFFFF))
            )
            Spacer(modifier = Modifier.width(h * 0.16f))
            OutlinedText(label, labelSize, textOutline, labelSize.value * 0.45f)
        }
    }
}

// ---------------------------------------------------------------------------
// Ikon tombol Halaman Awal (digambar dengan Canvas)
// ---------------------------------------------------------------------------
@Composable
private fun CameraIcon(s: Dp) {
    Canvas(modifier = Modifier.size(s)) {
        val w = size.width
        val h = size.height
        val dark = Color(0xFF1E2A38)
        drawRoundRect(dark, Offset(w * 0.20f, h * 0.10f), Size(w * 0.34f, h * 0.26f), CornerRadius(w * 0.06f))
        drawRoundRect(Color(0xFFF3F5F7), Offset(w * 0.24f, h * 0.14f), Size(w * 0.26f, h * 0.22f), CornerRadius(w * 0.04f))
        drawRoundRect(dark, Offset(0f, h * 0.26f), Size(w, h * 0.66f), CornerRadius(w * 0.14f))
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.White, Color(0xFFD7DCE2))),
            Offset(w * 0.04f, h * 0.30f),
            Size(w * 0.92f, h * 0.58f),
            CornerRadius(w * 0.11f)
        )
        val c = Offset(w * 0.5f, h * 0.60f)
        drawCircle(dark, w * 0.27f, c)
        drawCircle(
            Brush.radialGradient(
                colors = listOf(Color(0xFF4FC3F7), Color(0xFF1565C0), Color(0xFF0A2A6B)),
                center = c,
                radius = w * 0.22f
            ),
            w * 0.22f,
            c
        )
        drawCircle(Color.White.copy(alpha = 0.85f), w * 0.05f, Offset(w * 0.43f, h * 0.52f))
        drawCircle(Color(0xFFFF7043), w * 0.04f, Offset(w * 0.84f, h * 0.40f))
    }
}

@Composable
private fun GalleryIcon(s: Dp) {
    Canvas(modifier = Modifier.size(s)) {
        val w = size.width
        val h = size.height
        drawRoundRect(Color(0xFF16324F), Offset.Zero, Size(w, h), CornerRadius(w * 0.14f))
        drawRoundRect(Color.White, Offset(w * 0.05f, h * 0.05f), Size(w * 0.90f, h * 0.90f), CornerRadius(w * 0.10f))
        drawRoundRect(
            Brush.verticalGradient(
                colors = listOf(Color(0xFF4FC3F7), Color(0xFF1E88E5)),
                startY = h * 0.15f,
                endY = h * 0.85f
            ),
            Offset(w * 0.14f, h * 0.14f),
            Size(w * 0.72f, h * 0.72f),
            CornerRadius(w * 0.05f)
        )
        drawCircle(Color(0xFFFFD54F), w * 0.09f, Offset(w * 0.68f, h * 0.32f))
        val hill = Path().apply {
            moveTo(w * 0.14f, h * 0.86f)
            lineTo(w * 0.14f, h * 0.62f)
            lineTo(w * 0.36f, h * 0.42f)
            lineTo(w * 0.60f, h * 0.70f)
            lineTo(w * 0.68f, h * 0.60f)
            lineTo(w * 0.86f, h * 0.78f)
            lineTo(w * 0.86f, h * 0.86f)
            close()
        }
        drawPath(hill, Color(0xFF2E9E4F))
    }
}

@Composable
private fun PaletteIcon(s: Dp) {
    Canvas(modifier = Modifier.size(s)) {
        val w = size.width
        val h = size.height
        val dark = Color(0xFF4A2A00)
        drawOval(dark, Offset(0f, h * 0.08f), Size(w, h * 0.84f))
        drawOval(Color(0xFFFFE9A8), Offset(w * 0.05f, h * 0.13f), Size(w * 0.90f, h * 0.74f))
        drawCircle(dark, w * 0.12f, Offset(w * 0.66f, h * 0.68f))
        drawCircle(Color(0xFF8E3BE0), w * 0.09f, Offset(w * 0.66f, h * 0.68f))
        drawCircle(Color(0xFFE53935), w * 0.08f, Offset(w * 0.28f, h * 0.42f))
        drawCircle(Color(0xFF1E88E5), w * 0.08f, Offset(w * 0.46f, h * 0.27f))
        drawCircle(Color(0xFF43A047), w * 0.08f, Offset(w * 0.68f, h * 0.30f))
        drawCircle(Color(0xFFFDD835), w * 0.08f, Offset(w * 0.27f, h * 0.64f))
    }
}

@Composable
private fun PaintBrushIcon(s: Dp) {
    Canvas(modifier = Modifier.size(s)) {
        val w = size.width
        val h = size.height
        // gagang
        drawLine(Color(0xFF7A3F0C), Offset(w * 0.16f, h * 0.86f), Offset(w * 0.52f, h * 0.50f), w * 0.17f, StrokeCap.Round)
        drawLine(Color(0xFFE08A2E), Offset(w * 0.16f, h * 0.86f), Offset(w * 0.52f, h * 0.50f), w * 0.10f, StrokeCap.Round)
        // cincin logam
        drawLine(Color(0xFF9AA5B1), Offset(w * 0.50f, h * 0.52f), Offset(w * 0.66f, h * 0.36f), w * 0.18f, StrokeCap.Butt)
        // bulu kuas biru
        drawLine(Color(0xFF0B3D91), Offset(w * 0.66f, h * 0.36f), Offset(w * 0.86f, h * 0.14f), w * 0.26f, StrokeCap.Round)
        drawLine(Color(0xFF42A5F5), Offset(w * 0.66f, h * 0.36f), Offset(w * 0.86f, h * 0.14f), w * 0.16f, StrokeCap.Round)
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
