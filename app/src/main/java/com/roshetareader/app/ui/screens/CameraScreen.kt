package com.roshetareader.app.ui.screens

import android.content.Context
import android.net.Uri
import android.util.Log
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    onImageCaptured: (Uri) -> Unit,
    onPickFromGallery: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current

    var flashEnabled by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var currentZoomRatio by remember { mutableFloatStateOf(1.0f) }
    var maxZoomRatio by remember { mutableFloatStateOf(4.0f) }
    var focusRingPoint by remember { mutableStateOf<Offset?>(null) }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    LaunchedEffect(focusRingPoint) {
        if (focusRingPoint != null) {
            delay(900)
            focusRingPoint = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }

                val scaleDetector = ScaleGestureDetector(
                    ctx,
                    object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        override fun onScale(detector: ScaleGestureDetector): Boolean {
                            val cam = boundCamera ?: return false
                            val state = cam.cameraInfo.zoomState.value ?: return false
                            val target = (state.zoomRatio * detector.scaleFactor)
                                .coerceIn(state.minZoomRatio, state.maxZoomRatio)
                            cam.cameraControl.setZoomRatio(target)
                            currentZoomRatio = target
                            return true
                        }
                    }
                )

                previewView.setOnTouchListener { view, event ->
                    scaleDetector.onTouchEvent(event)
                    if (event.action == MotionEvent.ACTION_UP && !scaleDetector.isInProgress) {
                        val cam = boundCamera
                        if (cam != null) {
                            val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                            val action = FocusMeteringAction.Builder(
                                point,
                                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                            ).setAutoCancelDuration(3, TimeUnit.SECONDS).build()
                            cam.cameraControl.startFocusAndMetering(action)
                            focusRingPoint = Offset(event.x, event.y)
                        }
                        view.performClick()
                    }
                    true
                }

                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val hiResSelector = ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                        .build()

                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .setResolutionSelector(hiResSelector)
                        .setJpegQuality(95)
                        .build()
                    imageCapture = capture

                    try {
                        cameraProvider.unbindAll()
                        val camera = cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            capture
                        )
                        boundCamera = camera
                        camera.cameraInfo.zoomState.value?.let { zs ->
                            currentZoomRatio = zs.zoomRatio
                            maxZoomRatio = zs.maxZoomRatio
                        }
                    } catch (e: Exception) {
                        Log.e("CameraScreen", "Camera bind failed", e)
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )

        // Corner brackets framing overlay (keeps handwriting unobstructed)
        Canvas(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.90f)
                .fillMaxSize(0.68f)
        ) {
            val stroke = 3.5.dp.toPx()
            val len = 36.dp.toPx()
            val color = Color(0xFF4FD1C5)
            val w = size.width
            val h = size.height

            // Top-left
            drawLine(color, Offset(0f, 0f), Offset(len, 0f), stroke, StrokeCap.Round)
            drawLine(color, Offset(0f, 0f), Offset(0f, len), stroke, StrokeCap.Round)
            // Top-right
            drawLine(color, Offset(w, 0f), Offset(w - len, 0f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w, 0f), Offset(w, len), stroke, StrokeCap.Round)
            // Bottom-left
            drawLine(color, Offset(0f, h), Offset(len, h), stroke, StrokeCap.Round)
            drawLine(color, Offset(0f, h), Offset(0f, h - len), stroke, StrokeCap.Round)
            // Bottom-right
            drawLine(color, Offset(w, h), Offset(w - len, h), stroke, StrokeCap.Round)
            drawLine(color, Offset(w, h), Offset(w, h - len), stroke, StrokeCap.Round)
        }

        // Visual tap-to-focus indicator ring
        focusRingPoint?.let { pt ->
            val halfPx = with(density) { 32.dp.toPx() }.roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(pt.x.roundToInt() - halfPx, pt.y.roundToInt() - halfPx) }
                    .size(64.dp)
                    .border(2.dp, Color(0xFFFFD166), CircleShape)
            )
        }

        // Top controls bar: Back, Torch (continuous anti-shadow light), Flash
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 42.dp, start = 16.dp, end = 16.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color.White)
            }

            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    text = "المس الروشتة للتركيز البؤري",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(
                    onClick = {
                        torchEnabled = !torchEnabled
                        boundCamera?.cameraControl?.enableTorch(torchEnabled)
                    },
                    modifier = Modifier.background(
                        if (torchEnabled) Color(0xFFE07A00) else Color.Black.copy(alpha = 0.55f),
                        CircleShape
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Highlight,
                        contentDescription = "إضاءة مستمرة",
                        tint = Color.White
                    )
                }

                IconButton(
                    onClick = {
                        flashEnabled = !flashEnabled
                        imageCapture?.flashMode = if (flashEnabled) {
                            ImageCapture.FLASH_MODE_ON
                        } else {
                            ImageCapture.FLASH_MODE_OFF
                        }
                    },
                    modifier = Modifier.background(
                        if (flashEnabled) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.55f),
                        CircleShape
                    )
                ) {
                    Icon(
                        imageVector = if (flashEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = "فلاش الالتقاط",
                        tint = Color.White
                    )
                }
            }
        }

        // Bottom controls: Zoom presets + Hint + Gallery & Shutter buttons
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(top = 12.dp, bottom = 28.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Quick optical/macro zoom presets (prevents hand shadow over the prescription)
            val presets = listOf(1.0f, 1.5f, 2.0f, 3.0f).filter { it <= maxZoomRatio + 0.1f }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                presets.forEach { ratio ->
                    val isSelected = kotlin.math.abs(currentZoomRatio - ratio) < 0.22f
                    Surface(
                        modifier = Modifier.clickable {
                            val clamped = ratio.coerceAtMost(maxZoomRatio)
                            boundCamera?.cameraControl?.setZoomRatio(clamped)
                            currentZoomRatio = clamped
                        },
                        color = if (isSelected) Color(0xFF4FD1C5) else Color.White.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "${if (ratio % 1f == 0f) ratio.toInt().toString() else ratio.toString()}x",
                            color = if (isSelected) Color.Black else Color.White,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Text(
                text = "قرّب بـ 1.5x أو شغّل الكشاف المستمر لتفادي ظل الهاتف وقراءة أدق الحروف",
                color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodySmall
            )

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery quick picker right inside Camera screen
                IconButton(
                    onClick = onPickFromGallery,
                    enabled = !isCapturing,
                    modifier = Modifier
                        .size(52.dp)
                        .background(Color.White.copy(alpha = 0.18f), CircleShape)
                ) {
                    Icon(
                        Icons.Default.PhotoLibrary,
                        contentDescription = "اختيار من المعرض",
                        tint = Color.White
                    )
                }

                // Main High-Res Capture Button
                FloatingActionButton(
                    onClick = {
                        if (isCapturing) return@FloatingActionButton
                        val capture = imageCapture ?: return@FloatingActionButton
                        isCapturing = true
                        capturePhotoToCache(
                            context = context,
                            imageCapture = capture,
                            onCaptured = { uri ->
                                isCapturing = false
                                onImageCaptured(uri)
                            },
                            onFailed = {
                                isCapturing = false
                            }
                        )
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .size(76.dp)
                        .border(3.dp, Color.White, CircleShape),
                    containerColor = MaterialTheme.colorScheme.primary
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(30.dp),
                            strokeWidth = 3.dp
                        )
                    } else {
                        Icon(
                            Icons.Default.CameraAlt,
                            contentDescription = "تصوير وقراءة بـ Gemini",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                // Spacer box to keep shutter centered
                Box(modifier = Modifier.size(52.dp))
            }
        }
    }
}

private fun capturePhotoToCache(
    context: Context,
    imageCapture: ImageCapture,
    onCaptured: (Uri) -> Unit,
    onFailed: () -> Unit
) {
    val dir = File(context.cacheDir, "prescriptions").apply { mkdirs() }
    val file = File(dir, "rx_${System.currentTimeMillis()}.jpg")
    val outputOptions = ImageCapture.OutputFileOptions.Builder(file).build()
    imageCapture.takePicture(
        outputOptions,
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                onCaptured(uri)
            }

            override fun onError(exception: ImageCaptureException) {
                Log.e("CameraScreen", "Photo capture failed: ${exception.message}", exception)
                onFailed()
            }
        }
    )
}
