package com.example.beautystudio

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

private val Ink = Color(0xFF211923)
private val Pink = Color(0xFFE96DA7)
private val Soft = Color(0xFFFFF5F9)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { BeautyStudioApp() }
    }
}

@Composable
fun BeautyStudioApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var language by rememberSaveable { mutableStateOf("id") }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var brightness by rememberSaveable { mutableFloatStateOf(0f) }
    var saturation by rememberSaveable { mutableFloatStateOf(1f) }
    var smooth by rememberSaveable { mutableFloatStateOf(0f) }
    var filter by rememberSaveable { mutableStateOf("Original") }
    var showChatGptRetouch by rememberSaveable { mutableStateOf(false) }
    var selectedRetouchStyle by rememberSaveable { mutableStateOf("natural") }
    var isBusy by remember { mutableStateOf(false) }

    val id = language == "id"
    val tabs = if (id) listOf("Kamera", "Edit Foto", "Riasan", "Tubuh") else listOf("Camera", "Photo Edit", "Makeup", "Body")

    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }

    fun handlePickedUri(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            isBusy = true
            val bitmap = withContext(Dispatchers.IO) { loadBitmap(context, uri) }
            isBusy = false
            if (bitmap != null) {
                sourceBitmap = bitmap
                brightness = 0f
                saturation = 1f
                smooth = 0f
                filter = "Original"
                selectedTab = 1
            } else {
                Toast.makeText(
                    context,
                    if (id) "Gagal membuka foto" else "Could not open photo",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // Fallback GetContent picker for MIUI/HyperOS devices with customized gallery providers
    val legacyPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        handlePickedUri(uri)
    }

    // Modern Android 13 Photo Picker (no storage permission required on HyperOS)
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        handlePickedUri(uri)
    }

    fun launchGallery() {
        try {
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: ActivityNotFoundException) {
            try {
                legacyPicker.launch("image/*")
            } catch (_: Exception) {
                Toast.makeText(
                    context,
                    if (id) "Galeri tidak tersedia" else "Gallery is not available",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // TakePicture writes full-resolution output to FileProvider URI (avoids Xiaomi thumbnail-only bug)
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved: Boolean ->
        val uriStr = pendingCameraUriString
        if (saved && !uriStr.isNullOrEmpty()) {
            handlePickedUri(Uri.parse(uriStr))
        }
    }

    fun launchCamera() {
        runCatching {
            val camDir = File(context.cacheDir, "camera").apply { mkdirs() }
            // Clean previous capture files to keep cache tidy
            camDir.listFiles()?.forEach { it.delete() }
            val file = File(camDir, "capture_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            pendingCameraUriString = uri.toString()
            camera.launch(uri)
        }.onFailure {
            Toast.makeText(
                context,
                if (id) "Kamera tidak tersedia" else "Camera is not available",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val previewSource = remember(sourceBitmap) {
        sourceBitmap?.let { scaleToFit(it, PREVIEW_EDGE_PX) }
    }
    val displayBitmap = remember(previewSource, brightness, saturation, smooth, filter) {
        previewSource?.let { adjustedBitmap(it, brightness, saturation, smooth, filter) }
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Pink, background = Soft, surface = Color.White)) {
        Scaffold(
            containerColor = Soft,
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    val icons = listOf(
                        Icons.Default.CameraAlt,
                        Icons.Default.AutoFixHigh,
                        Icons.Default.Face,
                        Icons.Default.Person
                    )
                    tabs.forEachIndexed { index, title ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(icons[index], contentDescription = title) },
                            label = { Text(title, fontSize = 10.sp) }
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 18.dp)
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "BEAUTY STUDIO PRO",
                            color = Ink,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = .8.sp
                        )
                        Text(
                            if (id) "Studio kecantikan tanpa iklan" else "Your ad-free beauty studio",
                            color = Color.Gray,
                            fontSize = 12.sp
                        )
                    }
                    TextButton(onClick = { language = if (id) "en" else "id" }) {
                        Text(
                            if (id) "ID / EN" else "EN / ID",
                            color = Pink,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Text(tabs[selectedTab], fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(
                    if (id) "Pilih foto atau ambil selfie untuk mulai" else "Choose a photo or take a selfie to begin",
                    color = Color.Gray,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(12.dp))

                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFF4DCE8), Color(0xFFE9DDEB), Color(0xFFD9DCEB))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val preview = displayBitmap
                    if (preview != null) {
                        Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = if (id) "Pratinjau foto" else "Photo preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier
                                    .size(84.dp)
                                    .background(Color.White.copy(alpha = .8f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.FaceRetouchingNatural,
                                    null,
                                    tint = Pink,
                                    modifier = Modifier.size(42.dp)
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                if (id) "Pratinjau foto" else "Photo preview",
                                color = Ink,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                if (id) "Foto pilihanmu akan tampil di sini" else "Your selected photo appears here",
                                color = Ink.copy(alpha = .65f),
                                fontSize = 12.sp
                            )
                        }
                    }

                    if (isBusy) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Pink)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (selectedTab) {
                        0 -> {
                            Text(
                                if (id) "Ambil foto baru dengan kamera atau pilih dari galeri."
                                else "Take a new photo with the camera or pick one from your gallery.",
                                color = Color.Gray,
                                fontSize = 12.sp
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = { launchGallery() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PhotoLibrary, null)
                                    Spacer(Modifier.width(5.dp))
                                    Text(if (id) "Galeri" else "Gallery")
                                }
                                OutlinedButton(
                                    onClick = { launchCamera() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.CameraAlt, null)
                                    Spacer(Modifier.width(5.dp))
                                    Text(if (id) "Kamera" else "Camera")
                                }
                            }
                        }
                        1 -> {
                            Text(
                                if (id) "Penyesuaian foto" else "Photo adjustments",
                                fontWeight = FontWeight.Bold,
                                color = Ink
                            )
                            AdjustmentSlider(
                                if (id) "Kecerahan" else "Brightness",
                                brightness,
                                -0.35f,
                                0.35f
                            ) { brightness = it }
                            AdjustmentSlider(
                                if (id) "Saturasi" else "Saturation",
                                saturation,
                                0f,
                                2f
                            ) { saturation = it }
                            AdjustmentSlider(
                                if (id) "Halus Kulit" else "Soft Skin",
                                smooth,
                                0f,
                                1f
                            ) { smooth = it }

                            Text(
                                if (id) "Filter" else "Filters",
                                fontWeight = FontWeight.Bold,
                                color = Ink
                            )
                            val filters = listOf("Original", "Warm", "Soft", "Mono", "Vivid")
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                filters.forEach { name ->
                                    FilterChip(
                                        selected = filter == name,
                                        onClick = { filter = name },
                                        label = {
                                            Text(
                                                if (id) when (name) {
                                                    "Original" -> "Asli"
                                                    "Warm" -> "Hangat"
                                                    "Soft" -> "Lembut"
                                                    "Mono" -> "Monokrom"
                                                    else -> "Vivid"
                                                } else name
                                            )
                                        }
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    val bmp = sourceBitmap ?: return@Button
                                    scope.launch {
                                        isBusy = true
                                        val result = withContext(Dispatchers.IO) {
                                            val edited = adjustedBitmap(bmp, brightness, saturation, smooth, filter)
                                            saveImage(context, edited)
                                        }
                                        isBusy = false
                                        result.onSuccess {
                                            Toast.makeText(
                                                context,
                                                if (id) "Tersimpan di Pictures/BeautyStudio" else "Saved to Pictures/BeautyStudio",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                if (id) "Gagal menyimpan: ${err.localizedMessage}" else "Save failed: ${err.localizedMessage}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                },
                                enabled = sourceBitmap != null && !isBusy,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Pink)
                            ) {
                                Icon(Icons.Default.SaveAlt, null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (id) "Simpan" else "Save")
                            }
                        }
                        2 -> {
                            Text(
                                if (id) "Pilih gaya, bagikan foto ke ChatGPT, lalu impor hasil edit kembali ke sini."
                                else "Choose a style, share your photo to ChatGPT, then import the edited result here.",
                                color = Color.Gray,
                                fontSize = 12.sp
                            )
                            OutlinedButton(
                                onClick = { showChatGptRetouch = true },
                                enabled = sourceBitmap != null,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Pink)
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(if (id) "Retouch dengan ChatGPT" else "Retouch with ChatGPT")
                            }
                        }
                        else -> {
                            Text(
                                if (id) "Fitur edit tubuh belum tersedia di versi ini."
                                else "Body editing is not available in this version yet.",
                                color = Color.Gray,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }

    if (showChatGptRetouch) {
        val styles = listOf(
            "natural" to "Natural Beauty",
            "soft" to (if (id) "Kulit Lembut" else "Soft Skin"),
            "makeup" to (if (id) "Riasan Natural" else "Natural Makeup"),
            "glam" to "Glamour",
            "portrait" to (if (id) "Potret HD" else "HD Portrait")
        )
        val prompt = retouchPrompt(selectedRetouchStyle, id)
        AlertDialog(
            onDismissRequest = { showChatGptRetouch = false },
            title = { Text(if (id) "Retouch dengan ChatGPT" else "Retouch with ChatGPT") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        if (id) "Pilih hasil yang kamu inginkan. Instruksi disiapkan otomatis—tidak perlu menulis prompt."
                        else "Choose the look you want. Instructions are prepared automatically—no prompt writing needed."
                    )
                    styles.forEach { (key, label) ->
                        FilterChip(
                            selected = selectedRetouchStyle == key,
                            onClick = { selectedRetouchStyle = key },
                            label = { Text(label) },
                            leadingIcon = if (selectedRetouchStyle == key) ({ Icon(Icons.Default.Check, null) }) else null
                        )
                    }
                    Text(
                        if (id) "Pilih ChatGPT pada menu berbagi. Di ChatGPT, periksa instruksi dan tekan Kirim. Setelah selesai, simpan gambar hasilnya lalu kembali ke Beauty Studio dan pilih Galeri untuk mengimpornya."
                        else "Choose ChatGPT from the share menu. In ChatGPT, review the instruction and tap Send. When finished, save the result image, return to Beauty Studio, and use Gallery to import it.",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val bmp = sourceBitmap ?: return@Button
                        showChatGptRetouch = false
                        scope.launch {
                            isBusy = true
                            val shareResult = withContext(Dispatchers.IO) {
                                val edited = adjustedBitmap(bmp, brightness, saturation, smooth, filter)
                                prepareShareUri(context, edited)
                            }
                            isBusy = false
                            shareResult.onSuccess { uri ->
                                launchShareChooser(context, uri, prompt, id)
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    if (id) "Tidak dapat membagikan foto: ${err.localizedMessage}"
                                    else "Could not share photo: ${err.localizedMessage}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Pink)
                ) {
                    Icon(Icons.Default.Share, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (id) "Bagikan ke ChatGPT" else "Share to ChatGPT")
                }
            },
            dismissButton = {
                TextButton(onClick = { showChatGptRetouch = false }) {
                    Text(if (id) "Batal" else "Cancel")
                }
            }
        )
    }
}

private fun retouchPrompt(style: String, indonesian: Boolean): String {
    val identity = if (indonesian) {
        "Pertahankan identitas orang, bentuk wajah, warna kulit alami, ekspresi, usia yang terlihat, rambut, pakaian, pose, dan komposisi foto. Jangan mengubah siapa orang tersebut."
    } else {
        "Preserve the person's identity, facial structure, natural skin tone, expression, apparent age, hair, clothing, pose, and photo composition. Do not change who the person is."
    }
    val task = when (style) {
        "soft" -> if (indonesian)
            "Haluskan kulit secara lembut dan realistis, kurangi noda sementara dan jerawat kecil, tetapi pertahankan tekstur pori-pori. Hindari efek plastik atau blur berlebihan."
        else
            "Gently and realistically smooth the skin, reduce temporary blemishes and small spots, while preserving pores and natural texture. Avoid plastic-looking skin or excessive blur."
        "makeup" -> if (indonesian)
            "Terapkan riasan natural yang ringan: warna kulit merata, blush lembut, warna bibir natural, dan definisi mata tipis. Jangan mengubah bentuk fitur wajah."
        else
            "Apply subtle natural makeup: even complexion, soft blush, natural lip color, and gentle eye definition. Do not alter facial feature shapes."
        "glam" -> if (indonesian)
            "Buat hasil portrait glamour yang elegan dengan pencahayaan profesional, warna seimbang, kulit rapi namun tetap bertekstur, dan makeup halus. Jangan mengubah identitas atau bentuk wajah."
        else
            "Create an elegant glamour portrait with professional lighting, balanced colors, refined yet textured skin, and subtle polished makeup. Do not alter identity or facial structure."
        "portrait" -> if (indonesian)
            "Tingkatkan kualitas portrait dengan memperbaiki pencahayaan, ketajaman, noise, dan keseimbangan warna secara natural. Jangan menciptakan detail wajah yang tidak ada atau mengubah identitas."
        else
            "Enhance portrait quality by naturally improving lighting, sharpness, noise, and color balance. Do not invent facial details or change identity."
        else -> if (indonesian)
            "Lakukan retouch kecantikan natural dan profesional. Kurangi noda sementara, rapikan pencahayaan dan warna, serta haluskan kulit secara ringan sambil mempertahankan tekstur kulit asli. Hasil harus realistis, bukan seperti filter berlebihan."
        else
            "Perform a natural, professional beauty retouch. Reduce temporary blemishes, refine lighting and color, and gently smooth skin while preserving original skin texture. Keep the result realistic, not heavily filtered."
    }
    val constraints = if (indonesian)
        "Pertahankan latar belakang dan framing. Jangan menambahkan objek, teks, watermark, atau mengubah bagian foto yang tidak diminta. Kembalikan satu gambar hasil edit."
    else
        "Preserve the background and framing. Do not add objects, text, watermarks, or alter unrelated parts of the photo. Return one edited image."
    return "$task\n$identity\n$constraints"
}

private fun prepareShareUri(context: Context, bitmap: Bitmap): Result<Uri> = runCatching {
    val directory = File(context.cacheDir, "chatgpt_share").apply { mkdirs() }
    val file = File(directory, "beautystudio_retouch.jpg")
    file.outputStream().use { output ->
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, output)) {
            error("Could not encode photo")
        }
    }
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

private fun launchShareChooser(context: Context, uri: Uri, prompt: String, indonesian: Boolean) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, prompt)
        clipData = ClipData.newUri(context.contentResolver, "Beauty Studio photo", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    // Explicitly grant URI permission to ChatGPT if installed (HyperOS share sheet safeguard)
    runCatching {
        context.grantUriPermission(
            "com.openai.chatgpt",
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    }
    val chooserTitle = if (indonesian) "Bagikan foto ke ChatGPT" else "Share photo with ChatGPT"
    val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(chooser)
}

@Composable
private fun AdjustmentSlider(label: String, value: Float, min: Float, max: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Ink, fontSize = 12.sp, modifier = Modifier.width(92.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = min..max,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Pink, activeTrackColor = Pink)
        )
    }
}

private fun adjustedBitmap(
    input: Bitmap,
    brightness: Float,
    saturation: Float,
    smooth: Float,
    filter: String
): Bitmap {
    val b = Bitmap.createBitmap(input.width, input.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(b)
    val sat = when (filter) {
        "Mono" -> 0f
        "Vivid" -> saturation * 1.35f
        "Soft" -> saturation * .85f
        else -> saturation
    }
    val matrix = ColorMatrix().apply { setSaturation(sat) }
    val values = matrix.array
    values[4] += brightness * 255f
    values[9] += brightness * 255f
    values[14] += brightness * 255f
    if (filter == "Warm") {
        values[4] += 12f
        values[14] -= 8f
    }
    matrix.set(values)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(matrix) }
    canvas.drawBitmap(input, 0f, 0f, paint)

    // Soft skin smoothing pass via downsampled bilinear blend (fast & hardware-safe on HyperOS)
    if (smooth > 0.01f) {
        val factor = (0.18f - smooth * 0.12f).coerceIn(0.05f, 0.25f)
        val sw = (b.width * factor).toInt().coerceAtLeast(1)
        val sh = (b.height * factor).toInt().coerceAtLeast(1)
        val blurred = Bitmap.createScaledBitmap(b, sw, sh, true)
        val upscaled = Bitmap.createScaledBitmap(blurred, b.width, b.height, true)
        val blendPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (smooth * 145f).toInt().coerceIn(0, 160)
        }
        canvas.drawBitmap(upscaled, 0f, 0f, blendPaint)
        blurred.recycle()
        upscaled.recycle()
    }
    return b
}

private const val MAX_EDGE_PX = 2560
private const val PREVIEW_EDGE_PX = 1080

private fun loadBitmap(context: Context, uri: Uri): Bitmap? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_EDGE_PX) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null

    val orientation = resolver.openInputStream(uri)?.use {
        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } ?: ExifInterface.ORIENTATION_NORMAL
    return applyExifOrientation(decoded, orientation)
}

private fun scaleToFit(source: Bitmap, maxEdge: Int): Bitmap {
    val longest = max(source.width, source.height)
    if (longest <= maxEdge) return source
    val scale = maxEdge.toFloat() / longest
    val w = (source.width * scale).toInt().coerceAtLeast(1)
    val h = (source.height * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(source, w, h, true)
}

private fun applyExifOrientation(source: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        else -> return source
    }
    val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    source.recycle()
    return rotated
}

private fun saveImage(context: Context, bitmap: Bitmap): Result<Uri> = runCatching {
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "BeautyStudio_$stamp.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/BeautyStudio")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: error("Unable to create image entry")
    try {
        resolver.openOutputStream(uri)?.use { stream ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)) {
                error("Unable to encode image")
            }
        } ?: error("Unable to open output stream")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        }
    } catch (t: Throwable) {
        resolver.delete(uri, null, null)
        throw t
    }
    uri
}
