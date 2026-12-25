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
import android.graphics.RectF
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
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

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
    var filterIntensity by rememberSaveable { mutableFloatStateOf(1f) }
    val filterOptions = remember { listOf("Auto", "Beauty Plus", "Beauty Pro", "Studio Glow", "Porcelain", "Peach Blush", "Natural HD", "Glow", "Apple", "Classic", "Film", "Timestamp", "Rose Quartz", "Soft Matte", "Golden Hour", "Clean Portrait", "Fill Light", "Low-Light", "Velvet Skin", "Dewy Glass") }
    var filter by rememberSaveable { mutableStateOf("Auto") }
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
                // Pertahankan filter yang dipilih; jika Auto, deteksi pencahayaan otomatis
                if (filter == "Auto") {
                    filter = "Auto"
                }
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
    var detectedFaces by remember(previewSource) { mutableStateOf<List<RectF>>(emptyList()) }
    var detectedSelfieMask by remember(previewSource) {
        mutableStateOf<Bitmap?>(null, referentialEqualityPolicy())
    }
    LaunchedEffect(previewSource) {
        val src = previewSource
        if (src != null && !src.isRecycled) {
            val faces = withContext(Dispatchers.Default) { detectFaceBoxes(src) }
            val seg = withContext(Dispatchers.Default) { detectSelfieMask(src) }
            val previous = detectedSelfieMask
            detectedFaces = faces
            detectedSelfieMask = seg
            if (previous != null && previous !== seg && !previous.isRecycled) {
                previous.recycle()
            }
        } else {
            val previous = detectedSelfieMask
            detectedFaces = emptyList()
            detectedSelfieMask = null
            if (previous != null && !previous.isRecycled) {
                previous.recycle()
            }
        }
    }
    DisposableEffect(previewSource) {
        val maskAtDispose = detectedSelfieMask
        onDispose {
            if (maskAtDispose != null && !maskAtDispose.isRecycled) {
                maskAtDispose.recycle()
            }
        }
    }
    val displayBitmap = remember(previewSource, brightness, saturation, smooth, filter, filterIntensity, detectedFaces, detectedSelfieMask) {
        previewSource?.takeIf { !it.isRecycled }?.let { src ->
            val safeMask = detectedSelfieMask?.takeIf { !it.isRecycled }
            val filtered = adjustedBitmap(src, brightness, saturation, smooth, filter, detectedFaces, safeMask)
            if (filterIntensity >= 0.99f || filter == "Classic") {
                filtered
            } else {
                val blended = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
                val bc = Canvas(blended)
                bc.drawBitmap(src, 0f, 0f, null)
                bc.drawBitmap(filtered, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    alpha = (filterIntensity * 255f).toInt().coerceIn(0, 255)
                })
                filtered.recycle()
                blended
            }
        }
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
                        var dragAccumulated by remember { mutableFloatStateOf(0f) }
                        Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = if (id) "Pratinjau foto" else "Photo preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(filterOptions, filter) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { dragAccumulated = 0f },
                                        onDragEnd = {
                                            if (abs(dragAccumulated) > 70f) {
                                                val idx = filterOptions.indexOf(filter).coerceAtLeast(0)
                                                val next = if (dragAccumulated < 0f) {
                                                    (idx + 1) % filterOptions.size
                                                } else {
                                                    (idx - 1 + filterOptions.size) % filterOptions.size
                                                }
                                                filter = filterOptions[next]
                                            }
                                            dragAccumulated = 0f
                                        },
                                        onHorizontalDrag = { _, dragAmount ->
                                            dragAccumulated += dragAmount
                                        }
                                    )
                                }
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
                            AdjustmentSlider(
                                if (id) "Intensitas Filter" else "Filter Strength",
                                filterIntensity,
                                0f,
                                1f
                            ) { filterIntensity = it }

                            Text(
                                if (id) "Filter" else "Filters",
                                fontWeight = FontWeight.Bold,
                                color = Ink
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                filterOptions.forEach { name ->
                                    FilterChip(
                                        selected = filter == name,
                                        onClick = { filter = name },
                                        label = { Text(name) }
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    val bmp = sourceBitmap ?: return@Button
                                    scope.launch {
                                        isBusy = true
                                        val result = withContext(Dispatchers.IO) {
                                            val faces = detectFaceBoxes(bmp)
                                            val seg = detectSelfieMask(bmp)
                                            val rawEdited = adjustedBitmap(bmp, brightness, saturation, smooth, filter, faces, seg)
                                            seg?.recycle()
                                            val edited = if (filterIntensity >= 0.99f || filter == "Classic") rawEdited else {
                                                val blended = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                                                val bc = Canvas(blended)
                                                bc.drawBitmap(bmp, 0f, 0f, null)
                                                bc.drawBitmap(rawEdited, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                                    alpha = (filterIntensity * 255f).toInt().coerceIn(0, 255)
                                                })
                                                rawEdited.recycle()
                                                blended
                                            }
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
                                val faces = detectFaceBoxes(bmp)
                                val seg = detectSelfieMask(bmp)
                                val rawEdited = adjustedBitmap(bmp, brightness, saturation, smooth, filter, faces, seg)
                                seg?.recycle()
                                val edited = if (filterIntensity >= 0.99f || filter == "Classic") rawEdited else {
                                    val blended = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                                    val bc = Canvas(blended)
                                    bc.drawBitmap(bmp, 0f, 0f, null)
                                    bc.drawBitmap(rawEdited, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        alpha = (filterIntensity * 255f).toInt().coerceIn(0, 255)
                                    })
                                    rawEdited.recycle()
                                    blended
                                }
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

private suspend fun detectSelfieMask(bitmap: Bitmap): Bitmap? =
    suspendCancellableCoroutine { cont ->
        if (bitmap.isRecycled) {
            if (cont.isActive) cont.resume(null)
            return@suspendCancellableCoroutine
        }
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .build()
        val segmenter = Segmentation.getClient(options)
        val image = InputImage.fromBitmap(bitmap, 0)
        cont.invokeOnCancellation {
            runCatching { segmenter.close() }
        }
        segmenter.process(image)
            .addOnSuccessListener { mask ->
                val fullSeg = runCatching {
                    val mw = mask.width
                    val mh = mask.height
                    val buffer = mask.buffer
                    buffer.rewind()
                    val outPixels = IntArray(mw * mh)
                    for (i in 0 until mw * mh) {
                        val confidence = buffer.float.coerceIn(0f, 1f)
                        val alpha = (confidence * 255f).toInt().coerceIn(0, 255)
                        outPixels[i] = android.graphics.Color.argb(alpha, 255, 255, 255)
                    }
                    val segBitmap = Bitmap.createBitmap(mw, mh, Bitmap.Config.ALPHA_8).apply {
                        setPixels(outPixels, 0, mw, 0, 0, mw, mh)
                    }
                    val scaled = Bitmap.createScaledBitmap(segBitmap, bitmap.width, bitmap.height, true)
                    segBitmap.recycle()
                    scaled
                }.getOrNull()
                runCatching { segmenter.close() }
                if (cont.isActive) cont.resume(fullSeg)
            }
            .addOnFailureListener {
                runCatching { segmenter.close() }
                if (cont.isActive) cont.resume(null)
            }
    }

private suspend fun detectFaceBoxes(bitmap: Bitmap): List<RectF> =
    suspendCancellableCoroutine { cont ->
        if (bitmap.isRecycled) {
            if (cont.isActive) cont.resume(emptyList())
            return@suspendCancellableCoroutine
        }
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
            .build()
        val detector = FaceDetection.getClient(options)
        val image = InputImage.fromBitmap(bitmap, 0)
        cont.invokeOnCancellation {
            runCatching { detector.close() }
        }
        detector.process(image)
            .addOnSuccessListener { faces ->
                val boxes = faces.map { face ->
                    val b = face.boundingBox
                    val w = b.width().toFloat()
                    val h = b.height().toFloat()
                    // Expand slightly around cheeks/forehead/chin for natural BeautyPlus coverage
                    RectF(
                        (b.left - w * 0.14f).coerceAtLeast(0f),
                        (b.top - h * 0.18f).coerceAtLeast(0f),
                        (b.right + w * 0.14f).coerceAtMost(bitmap.width.toFloat()),
                        (b.bottom + h * 0.12f).coerceAtMost(bitmap.height.toFloat())
                    )
                }
                runCatching { detector.close() }
                if (cont.isActive) cont.resume(boxes)
            }
            .addOnFailureListener {
                detector.close()
                if (cont.isActive) cont.resume(emptyList())
            }
    }

private fun buildHybridFaceSkinMask(
    src: Bitmap,
    faceBoxes: List<RectF>,
    selfieMask: Bitmap? = null
): Bitmap {
    val baseYcbcr = skinToneMask(src)
    val ycbcrMask = if (selfieMask != null) {
        val segCombined = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val sc = Canvas(segCombined)
        sc.drawBitmap(baseYcbcr, 0f, 0f, null)
        sc.drawBitmap(selfieMask, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        })
        baseYcbcr.recycle()
        segCombined
    } else {
        baseYcbcr
    }
    if (faceBoxes.isEmpty()) return ycbcrMask

    val w = max(1, src.width / 4)
    val h = max(1, src.height / 4)
    val faceAlphaMask = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
    val fCanvas = Canvas(faceAlphaMask)
    fCanvas.drawColor(android.graphics.Color.argb(18, 255, 255, 255))

    val scaleX = w.toFloat() / src.width.toFloat()
    val scaleY = h.toFloat() / src.height.toFloat()
    for (box in faceBoxes) {
        val scaled = RectF(
            box.left * scaleX,
            box.top * scaleY,
            box.right * scaleX,
            box.bottom * scaleY
        )
        val grad = RadialGradient(
            scaled.centerX(),
            scaled.centerY(),
            max(scaled.width(), scaled.height()) * 0.62f,
            intArrayOf(
                android.graphics.Color.argb(255, 255, 255, 255),
                android.graphics.Color.argb(215, 255, 255, 255),
                android.graphics.Color.argb(0, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        fCanvas.drawOval(scaled, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = grad })
    }

    val fullFaceMask = Bitmap.createScaledBitmap(faceAlphaMask, src.width, src.height, true)
    faceAlphaMask.recycle()

    val hybrid = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val hCanvas = Canvas(hybrid)
    hCanvas.drawBitmap(ycbcrMask, 0f, 0f, null)
    hCanvas.drawBitmap(fullFaceMask, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    })

    ycbcrMask.recycle()
    fullFaceMask.recycle()
    return hybrid
}

private fun applyCheekBlushFromFaces(
    canvas: Canvas,
    w: Int,
    h: Int,
    faceBoxes: List<RectF>,
    colorHex: Int,
    alpha: Float
) {
    if (faceBoxes.isEmpty()) return
    for (box in faceBoxes) {
        val bw = box.width()
        val bh = box.height()
        val cheekY = box.top + bh * 0.58f
        val radius = max(16f, bw * 0.24f)
        val centers = listOf(
            box.left + bw * 0.26f to cheekY,
            box.right - bw * 0.26f to cheekY
        )
        for ((cx, cy) in centers) {
            val grad = RadialGradient(
                cx, cy, radius,
                intArrayOf(
                    android.graphics.Color.argb((alpha * 255f).toInt().coerceIn(0, 255), android.graphics.Color.red(colorHex), android.graphics.Color.green(colorHex), android.graphics.Color.blue(colorHex)),
                    android.graphics.Color.TRANSPARENT
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = grad
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SOFT_LIGHT)
            })
        }
    }
}

private fun measureAverageLuminance(bitmap: Bitmap): Double {
    val w = min(64, bitmap.width).coerceAtLeast(1)
    val h = min(64, bitmap.height).coerceAtLeast(1)
    val sample = Bitmap.createScaledBitmap(bitmap, w, h, true)
    val pixels = IntArray(w * h)
    sample.getPixels(pixels, 0, w, 0, 0, w, h)
    sample.recycle()
    var sum = 0.0
    for (c in pixels) {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        sum += 0.299 * r + 0.587 * g + 0.114 * b
    }
    return sum / pixels.size
}

private fun skinToneMask(src: Bitmap): Bitmap {
    val w = min(240, max(1, src.width / 3))
    val h = min(320, max(1, src.height / 3))
    val small = Bitmap.createScaledBitmap(src, w, h, true)
    val pixels = IntArray(w * h)
    val out = IntArray(w * h)
    small.getPixels(pixels, 0, w, 0, 0, w, h)
    small.recycle()

    for (i in pixels.indices) {
        val c = pixels[i]
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        val y = 0.299 * r + 0.587 * g + 0.114 * b
        val cb = 128.0 - 0.168736 * r - 0.331264 * g + 0.5 * b
        val cr = 128.0 + 0.5 * r - 0.418688 * g - 0.081312 * b
        val isSkin = r > 65 && g > 38 && b > 22 &&
            r > g && r > b &&
            abs(r - g) > 8 &&
            y in 45.0..242.0 &&
            cb in 77.0..132.0 &&
            cr in 131.0..178.0
        out[i] = if (isSkin) {
            android.graphics.Color.argb(235, 255, 255, 255)
        } else {
            android.graphics.Color.argb(28, 255, 255, 255)
        }
    }

    val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8).apply {
        setPixels(out, 0, w, 0, 0, w, h)
    }
    val softMask = Bitmap.createScaledBitmap(mask, max(1, w / 3), max(1, h / 3), true)
    mask.recycle()
    val fullMask = Bitmap.createScaledBitmap(softMask, src.width, src.height, true)
    softMask.recycle()
    return fullMask
}

private fun buildEdgePreservingMask(src: Bitmap): Bitmap {
    val w = max(1, src.width / 4)
    val h = max(1, src.height / 4)
    val small = Bitmap.createScaledBitmap(src, w, h, true)
    val pixels = IntArray(w * h)
    val outPixels = IntArray(w * h)
    small.getPixels(pixels, 0, w, 0, 0, w, h)
    small.recycle()
    for (y in 1 until h - 1) {
        for (x in 1 until w - 1) {
            val idx = y * w + x
            val c = pixels[idx]
            val luma = 0.299 * android.graphics.Color.red(c) + 0.587 * android.graphics.Color.green(c) + 0.114 * android.graphics.Color.blue(c)
            val right = pixels[idx + 1]
            val down = pixels[idx + w]
            val gradX = abs(luma - (0.299 * android.graphics.Color.red(right) + 0.587 * android.graphics.Color.green(right) + 0.114 * android.graphics.Color.blue(right)))
            val gradY = abs(luma - (0.299 * android.graphics.Color.red(down) + 0.587 * android.graphics.Color.green(down) + 0.114 * android.graphics.Color.blue(down)))
            val edge = max(gradX, gradY)
            val alpha = ((1.0 - min(edge / 30.0, 1.0)) * 255.0).toInt().coerceIn(0, 255)
            outPixels[idx] = android.graphics.Color.argb(alpha, 255, 255, 255)
        }
    }
    val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8).apply {
        setPixels(outPixels, 0, w, 0, 0, w, h)
    }
    val fullMask = Bitmap.createScaledBitmap(mask, src.width, src.height, true)
    mask.recycle()
    return fullMask
}

private fun applySkinAwareSmoothing(
    canvas: Canvas,
    base: Bitmap,
    originalInput: Bitmap,
    downscale: Int,
    alpha: Float,
    tintMatrix: ColorMatrix? = null,
    faceBoxes: List<RectF> = emptyList(),
    selfieMask: Bitmap? = null
) {
    val sw = max(1, base.width / downscale)
    val sh = max(1, base.height / downscale)
    val small = Bitmap.createScaledBitmap(base, sw, sh, true)
    val softLayer = Bitmap.createScaledBitmap(small, base.width, base.height, true)
    small.recycle()

    val edgeMask = buildEdgePreservingMask(originalInput)
    val skinMask = buildHybridFaceSkinMask(originalInput, faceBoxes, selfieMask)

    val combinedMask = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
    val mCanvas = Canvas(combinedMask)
    mCanvas.drawBitmap(edgeMask, 0f, 0f, null)
    mCanvas.drawBitmap(skinMask, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    })

    val maskedSoft = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
    val sCanvas = Canvas(maskedSoft)
    sCanvas.drawBitmap(softLayer, 0f, 0f, null)
    sCanvas.drawBitmap(combinedMask, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    })

    val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        this.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        if (tintMatrix != null) colorFilter = ColorMatrixColorFilter(tintMatrix)
    }
    canvas.drawBitmap(maskedSoft, 0f, 0f, drawPaint)

    softLayer.recycle()
    edgeMask.recycle()
    skinMask.recycle()
    combinedMask.recycle()
    maskedSoft.recycle()
}

private fun applyHighlightBloom(canvas: Canvas, base: Bitmap, radiusScale: Int, alpha: Float) {
    val sw = max(1, base.width / radiusScale)
    val sh = max(1, base.height / radiusScale)
    val small = Bitmap.createScaledBitmap(base, sw, sh, true)
    val bloom = Bitmap.createScaledBitmap(small, base.width, base.height, true)
    small.recycle()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        this.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
    }
    canvas.drawBitmap(bloom, 0f, 0f, paint)
    bloom.recycle()
}

private fun applyClarityPass(canvas: Canvas, base: Bitmap, alpha: Float) {
    val sw = max(1, base.width / 2)
    val sh = max(1, base.height / 2)
    val small = Bitmap.createScaledBitmap(base, sw, sh, true)
    val blurred = Bitmap.createScaledBitmap(small, base.width, base.height, true)
    small.recycle()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
        this.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
    }
    canvas.drawBitmap(blurred, 0f, 0f, paint)
    blurred.recycle()
}

private fun applySkinBlushTint(
    canvas: Canvas,
    originalInput: Bitmap,
    colorHex: Int,
    alpha: Float,
    mode: PorterDuff.Mode = PorterDuff.Mode.SOFT_LIGHT
) {
    val mask = skinToneMask(originalInput)
    val tintLayer = Bitmap.createBitmap(originalInput.width, originalInput.height, Bitmap.Config.ARGB_8888)
    val tCanvas = Canvas(tintLayer)
    tCanvas.drawColor(colorHex)
    tCanvas.drawBitmap(mask, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    })
    canvas.drawBitmap(tintLayer, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(mode)
        this.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
    })
    mask.recycle()
    tintLayer.recycle()
}

private fun applyFilmGrain(canvas: Canvas, w: Int, h: Int, alpha: Int = 28) {
    val gw = max(1, w / 2)
    val gh = max(1, h / 2)
    val rng = Random(42)
    val pixels = IntArray(gw * gh)
    for (i in pixels.indices) {
        val v = rng.nextInt(96, 160)
        pixels[i] = android.graphics.Color.argb(alpha, v, v, v)
    }
    val grainSmall = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, gw, 0, 0, gw, gh)
    }
    val grainFull = Bitmap.createScaledBitmap(grainSmall, w, h, false)
    grainSmall.recycle()
    canvas.drawBitmap(grainFull, 0f, 0f, Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
    })
    grainFull.recycle()
}

private fun applyVignette(canvas: Canvas, w: Int, h: Int, strength: Float) {
    val shader = RadialGradient(
        w * 0.5f, h * 0.5f, max(w, h) * 0.74f,
        intArrayOf(android.graphics.Color.TRANSPARENT, android.graphics.Color.argb((strength * 255f).toInt(), 20, 14, 18)),
        floatArrayOf(0.58f, 1.0f),
        Shader.TileMode.CLAMP
    )
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { this.shader = shader })
}

private fun drawTimestampStamp(bitmap: Bitmap) {
    val canvas = Canvas(bitmap)
    val stamp = SimpleDateFormat("yyyy.MM.dd  HH:mm", Locale.getDefault()).format(Date())
    val textSize = max(24f, bitmap.width * 0.036f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#FFB84D")
        this.textSize = textSize
        typeface = Typeface.MONOSPACE
        setShadowLayer(4f, 2f, 2f, android.graphics.Color.argb(200, 0, 0, 0))
    }
    val margin = textSize * 0.9f
    canvas.drawText(stamp, margin, bitmap.height - margin, paint)
}

private fun presetColorMatrix(filter: String): ColorMatrix = when (filter) {
    "Beauty Plus" -> ColorMatrix(floatArrayOf(
        1.05f, 0.02f, 0.01f, 0f, 7f,
        0.01f, 1.02f, 0.01f, 0f, 5f,
        0.01f, 0.01f, 1.00f, 0f, 3f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Beauty Pro" -> ColorMatrix(floatArrayOf(
        1.08f, 0.03f, 0.02f, 0f, 10f,
        0.02f, 1.05f, 0.02f, 0f, 8f,
        0.02f, 0.02f, 1.03f, 0f, 6f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Studio Glow" -> ColorMatrix(floatArrayOf(
        1.10f, 0.03f, 0.01f, 0f, 13f,
        0.02f, 1.07f, 0.01f, 0f, 10f,
        0.01f, 0.01f, 1.02f, 0f, 5f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Porcelain" -> ColorMatrix(floatArrayOf(
        1.05f, 0.02f, 0.03f, 0f, 12f,
        0.02f, 1.05f, 0.03f, 0f, 12f,
        0.03f, 0.03f, 1.13f, 0f, 16f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Peach Blush" -> ColorMatrix(floatArrayOf(
        1.13f, 0.04f, 0.01f, 0f, 10f,
        0.02f, 1.02f, 0.01f, 0f, 5f,
        0.01f, 0.01f, 0.98f, 0f, 2f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Natural HD" -> ColorMatrix(floatArrayOf(
        1.03f, 0f,    0f,    0f, 3f,
        0f,    1.03f, 0f,    0f, 3f,
        0f,    0f,    1.03f, 0f, 3f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Glow" -> ColorMatrix(floatArrayOf(
        1.15f, 0.04f, 0f,    0f, 18f,
        0.03f, 1.12f, 0.02f, 0f, 14f,
        0f,    0.02f, 1.03f, 0f, 5f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Apple" -> ColorMatrix(floatArrayOf(
        0.98f, 0f,    0f,    0f, 2f,
        0f,    1.01f, 0f,    0f, 3f,
        0.02f, 0.03f, 1.13f, 0f, 9f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Film" -> ColorMatrix(floatArrayOf(
        1.10f, 0.04f, 0.02f, 0f, 12f,
        0.02f, 0.98f, 0.02f, 0f, 10f,
        0.04f, 0.05f, 0.92f, 0f, 16f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Timestamp" -> ColorMatrix(floatArrayOf(
        1.04f, 0.02f, 0f,    0f, 6f,
        0.01f, 1.02f, 0f,    0f, 5f,
        0f,    0f,    0.96f, 0f, 2f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Rose Quartz" -> ColorMatrix(floatArrayOf(
        1.12f, 0.03f, 0.04f, 0f, 11f,
        0.02f, 1.01f, 0.02f, 0f, 6f,
        0.04f, 0.02f, 1.08f, 0f, 11f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Soft Matte" -> ColorMatrix(floatArrayOf(
        1.01f, 0.02f, 0.01f, 0f, 14f,
        0.01f, 1.00f, 0.01f, 0f, 13f,
        0.01f, 0.02f, 1.00f, 0f, 16f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Golden Hour" -> ColorMatrix(floatArrayOf(
        1.18f, 0.05f, 0f,    0f, 18f,
        0.04f, 1.08f, 0.01f, 0f, 10f,
        0f,    0.01f, 0.84f, 0f, -8f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Clean Portrait" -> ColorMatrix(floatArrayOf(
        1.02f, 0.01f, 0.01f, 0f, 6f,
        0.01f, 1.02f, 0.01f, 0f, 6f,
        0.01f, 0.01f, 1.04f, 0f, 8f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Fill Light" -> ColorMatrix(floatArrayOf(
        1.14f, 0.02f, 0.01f, 0f, 25f,
        0.01f, 1.13f, 0.01f, 0f, 23f,
        0.01f, 0.01f, 1.11f, 0f, 21f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Low-Light" -> ColorMatrix(floatArrayOf(
        1.20f, 0.03f, 0.02f, 0f, 32f,
        0.02f, 1.18f, 0.02f, 0f, 28f,
        0.02f, 0.02f, 1.15f, 0f, 24f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Velvet Skin" -> ColorMatrix(floatArrayOf(
        1.06f, 0.03f, 0.02f, 0f, 8f,
        0.02f, 1.03f, 0.02f, 0f, 6f,
        0.02f, 0.02f, 1.01f, 0f, 5f,
        0f,    0f,    0f,    1f, 0f
    ))
    "Dewy Glass" -> ColorMatrix(floatArrayOf(
        1.07f, 0.02f, 0.02f, 0f, 12f,
        0.02f, 1.07f, 0.02f, 0f, 12f,
        0.03f, 0.03f, 1.10f, 0f, 15f,
        0f,    0f,    0f,    1f, 0f
    ))
    else -> ColorMatrix() // Classic (netral murni)
}

private fun adjustedBitmap(
    input: Bitmap,
    brightness: Float,
    saturation: Float,
    smooth: Float,
    filter: String,
    faceBoxes: List<RectF> = emptyList(),
    selfieMask: Bitmap? = null
): Bitmap {
    val effectiveFilter = if (filter == "Auto") {
        val luma = measureAverageLuminance(input)
        when {
            luma < 75.0 -> "Low-Light"
            luma < 115.0 -> "Fill Light"
            luma > 185.0 -> "Apple"
            else -> "Beauty Plus"
        }
    } else filter

    val b = Bitmap.createBitmap(input.width, input.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(b)

    val matrix = ColorMatrix().apply { setSaturation(saturation) }
    matrix.postConcat(presetColorMatrix(effectiveFilter))
    val values = matrix.array
    values[4] += brightness * 255f
    values[9] += brightness * 255f
    values[14] += brightness * 255f
    matrix.set(values)

    canvas.drawBitmap(input, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(matrix)
    })

    when (effectiveFilter) {
        "Classic", "Apple" -> {
            // Color-only mode: pertahankan ketajaman alami tanpa blur kulit preset
        }
        "Beauty Plus" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 6, alpha = 0.52f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applySkinBlushTint(canvas, input, android.graphics.Color.argb(255, 255, 192, 200), alpha = 0.14f)
        }
        "Beauty Pro" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 5, alpha = 0.66f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applySkinBlushTint(canvas, input, android.graphics.Color.argb(255, 255, 178, 190), alpha = 0.16f)
            applyCheekBlushFromFaces(canvas, b.width, b.height, faceBoxes, android.graphics.Color.argb(255, 255, 150, 168), alpha = 0.24f)
            applyHighlightBloom(canvas, b, radiusScale = 9, alpha = 0.12f)
            applyClarityPass(canvas, b, alpha = 0.16f)
        }
        "Studio Glow" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 6, alpha = 0.45f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applyHighlightBloom(canvas, b, radiusScale = 6, alpha = 0.24f)
            applyVignette(canvas, b.width, b.height, strength = 0.10f)
        }
        "Porcelain" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 5, alpha = 0.60f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applyHighlightBloom(canvas, b, radiusScale = 8, alpha = 0.10f)
        }
        "Peach Blush" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 6, alpha = 0.48f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applySkinBlushTint(canvas, input, android.graphics.Color.argb(255, 255, 152, 132), alpha = 0.24f)
            applyCheekBlushFromFaces(canvas, b.width, b.height, faceBoxes, android.graphics.Color.argb(255, 255, 132, 108), alpha = 0.36f)
        }
        "Natural HD" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 7, alpha = 0.24f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applyClarityPass(canvas, b, alpha = 0.24f)
        }
        "Glow" -> {
            applyHighlightBloom(canvas, b, radiusScale = 5, alpha = 0.30f)
        }
        "Rose Quartz" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 6, alpha = 0.54f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applySkinBlushTint(canvas, input, android.graphics.Color.argb(255, 245, 165, 205), alpha = 0.22f)
            applyCheekBlushFromFaces(canvas, b.width, b.height, faceBoxes, android.graphics.Color.argb(255, 242, 145, 196), alpha = 0.32f)
            applyHighlightBloom(canvas, b, radiusScale = 8, alpha = 0.12f)
        }
        "Soft Matte" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 5, alpha = 0.58f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applyVignette(canvas, b.width, b.height, strength = 0.14f)
        }
        "Golden Hour" -> {
            applyHighlightBloom(canvas, b, radiusScale = 5, alpha = 0.22f)
            applyVignette(canvas, b.width, b.height, strength = 0.16f)
        }
        "Clean Portrait" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 7, alpha = 0.32f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applyClarityPass(canvas, b, alpha = 0.18f)
        }
        "Fill Light" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 6, alpha = 0.36f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applyHighlightBloom(canvas, b, radiusScale = 7, alpha = 0.16f)
        }
        "Low-Light" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 5, alpha = 0.52f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applyHighlightBloom(canvas, b, radiusScale = 8, alpha = 0.14f)
            applyClarityPass(canvas, b, alpha = 0.12f)
        }
        "Velvet Skin" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 4, alpha = 0.72f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applyVignette(canvas, b.width, b.height, strength = 0.10f)
        }
        "Dewy Glass" -> {
            applySkinAwareSmoothing(canvas, b, input, downscale = 5, alpha = 0.48f, faceBoxes = faceBoxes, selfieMask = selfieMask)
            applyHighlightBloom(canvas, b, radiusScale = 6, alpha = 0.30f)
            applyClarityPass(canvas, b, alpha = 0.15f)
        }
        "Film" -> {
            applyFilmGrain(canvas, b.width, b.height, alpha = 30)
            applyVignette(canvas, b.width, b.height, strength = 0.22f)
        }
        "Timestamp" -> {
            drawTimestampStamp(b)
        }
    }

    // Manual slider smoothing only when explicitly enabled AND not in crisp color-only modes
    if (smooth > 0.01f && effectiveFilter != "Classic" && effectiveFilter != "Apple") {
        applySkinAwareSmoothing(
            canvas = canvas,
            base = b,
            originalInput = input,
            downscale = 5,
            alpha = (smooth * 0.55f).coerceIn(0.05f, 0.55f),
            faceBoxes = faceBoxes,
            selfieMask = selfieMask
        )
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
