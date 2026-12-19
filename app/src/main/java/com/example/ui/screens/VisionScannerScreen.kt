package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.vision.MedicationVisionAnalyzer
import com.example.data.vision.ParsedMedicationCandidate
import com.example.data.vision.StaticImageVisionProcessor
import com.example.data.vision.VisionFrameResult
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.IceWhite
import com.example.ui.theme.ObsidianCardBorder
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SlateSecondary
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

@Composable
fun VisionScannerScreen(
    onCommitCandidate: (ParsedMedicationCandidate?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    var visionResult by remember { mutableStateOf(VisionFrameResult()) }
    var isAnalyzingStaticPhoto by remember { mutableStateOf(false) }
    var statusNote by remember { mutableStateOf("On-device ML Kit Object + Expiration OCR ready (Offline)") }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        statusNote = if (granted) {
            "Live CV stream active · Point at medication label or barcode"
        } else {
            "Camera permission denied · Use Scan Label Photo or Manual Entry"
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isAnalyzingStaticPhoto = true
            statusNote = "Running offline ML Kit object & expiration OCR on image..."
            scope.launch {
                val res = StaticImageVisionProcessor.analyzeUri(context, uri)
                isAnalyzingStaticPhoto = false
                res.onSuccess { analyzed ->
                    visionResult = analyzed
                    statusNote = if (analyzed.parsedCandidate != null) {
                        "Detected ${analyzed.parsedCandidate.suggestedName} · EXP ${analyzed.parsedCandidate.expirationIso}"
                    } else {
                        "No clear text or objects detected in photo. Try a sharper label crop."
                    }
                }.onFailure { err ->
                    statusNote = "Image analysis failed: ${err.localizedMessage ?: "Unknown error"}"
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header HUD
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "REAL-TIME CV SCANNER",
                    style = MaterialTheme.typography.titleLarge,
                    color = IceWhite
                )
                Text(
                    text = statusNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateSecondary
                )
            }
            if (visionResult.inferenceLatencyMs > 0L) {
                Surface(
                    color = CyanContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "${visionResult.inferenceLatencyMs} ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanPulse,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Camera Viewport + Bounding Box HUD Overlay
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(ObsidianSurface)
                .border(1.dp, ObsidianCardBorder, RoundedCornerShape(20.dp))
        ) {
            if (hasCameraPermission) {
                CameraPreviewWithAnalyzer(
                    lifecycleOwner = lifecycleOwner,
                    onVisionResult = { res ->
                        if (!isAnalyzingStaticPhoto) {
                            visionResult = res
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = null,
                        tint = CyanPulse,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Offline Computer Vision Feed",
                        style = MaterialTheme.typography.titleLarge,
                        color = IceWhite
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.camera_permission_rationale),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateSecondary
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("grant_camera_button")
                    ) {
                        Text(stringResource(R.string.grant_camera_permission), fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Live Detection Bounding Boxes + Scan Laser Line Overlay
            VisionOverlayHud(
                visionResult = visionResult,
                isScanning = hasCameraPermission || isAnalyzingStaticPhoto,
                modifier = Modifier.fillMaxSize()
            )

            // Object count pill
            Surface(
                color = ObsidianVoid.copy(alpha = 0.8f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.QrCodeScanner,
                        contentDescription = null,
                        tint = EmeraldSafe,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "OBJ ${visionResult.detectedObjects.size} · LINES ${visionResult.recognizedLines.size} · CODE ${visionResult.barcodes.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = IceWhite
                    )
                }
            }

            if (isAnalyzingStaticPhoto) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianVoid.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = CyanPulse)
                }
            }
        }

        // Extracted Medication Intelligence Card
        val candidate = visionResult.parsedCandidate
        Surface(
            color = ObsidianElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (candidate != null) EmeraldSafe.copy(alpha = 0.6f) else ObsidianCardBorder,
                    RoundedCornerShape(16.dp)
                )
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (candidate != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = EmeraldSafe,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = candidate.suggestedName,
                                style = MaterialTheme.typography.titleMedium,
                                color = IceWhite
                            )
                        }
                        Surface(color = EmeraldContainer, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "EXP ${candidate.expirationIso}",
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldSafe,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        text = "LOT ${candidate.lotNumber} · ${candidate.detectionSource.label} (${(candidate.confidence * 100).toInt()}%)",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPulse
                    )
                    if (candidate.rawSnippet.isNotBlank()) {
                        Text(
                            text = "OCR: ${candidate.rawSnippet}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateSecondary,
                            maxLines = 2
                        )
                    }
                } else {
                    Text(
                        text = "Awaiting medication package or expiration label in reticle...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateSecondary
                    )
                }
            }
        }

        // Action Row: Scan Label Photo (Photo Picker) + Commit / Manual Entry
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("scan_label_photo_button")
            ) {
                Icon(Icons.Filled.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.analyze_label_photo))
            }

            Button(
                onClick = { onCommitCandidate(candidate) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanPulse,
                    contentColor = ObsidianVoid
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("commit_cv_detection_button")
            ) {
                Icon(Icons.Filled.AddCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (candidate != null) "Store Detected" else "Manual Log",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun CameraPreviewWithAnalyzer(
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    onVisionResult: (VisionFrameResult) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { MedicationVisionAnalyzer(onVisionResult) }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        cameraProviderFuture.addListener({
            val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@addListener
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { it.setAnalyzer(executor, analyzer) }

            runCatching {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            }
        }, mainExecutor)

        onDispose {
            runCatching { cameraProviderFuture.get().unbindAll() }
            analyzer.close()
            executor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}

@Composable
private fun VisionOverlayHud(
    visionResult: VisionFrameResult,
    isScanning: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scanLaser")
    val beamProgress by infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beamY"
    )

    Canvas(modifier = modifier) {
        // Subtle targeting reticle corners
        val pad = 28.dp.toPx()
        val corner = 24.dp.toPx()
        val strokeW = 2.5.dp.toPx()
        val reticleColor = CyanPulse.copy(alpha = 0.65f)

        // Top-left corner
        drawLine(reticleColor, Offset(pad, pad), Offset(pad + corner, pad), strokeW)
        drawLine(reticleColor, Offset(pad, pad), Offset(pad, pad + corner), strokeW)
        // Top-right corner
        drawLine(reticleColor, Offset(size.width - pad, pad), Offset(size.width - pad - corner, pad), strokeW)
        drawLine(reticleColor, Offset(size.width - pad, pad), Offset(size.width - pad, pad + corner), strokeW)
        // Bottom-left corner
        drawLine(reticleColor, Offset(pad, size.height - pad), Offset(pad + corner, size.height - pad), strokeW)
        drawLine(reticleColor, Offset(pad, size.height - pad), Offset(pad, size.height - pad - corner), strokeW)
        // Bottom-right corner
        drawLine(reticleColor, Offset(size.width - pad, size.height - pad), Offset(size.width - pad - corner, size.height - pad), strokeW)
        drawLine(reticleColor, Offset(size.width - pad, size.height - pad), Offset(size.width - pad, size.height - pad - corner), strokeW)

        if (isScanning) {
            val y = size.height * beamProgress
            drawLine(
                color = CyanPulse.copy(alpha = 0.45f),
                start = Offset(pad, y),
                end = Offset(size.width - pad, y),
                strokeWidth = 2.dp.toPx()
            )
        }

        // Detected ML Kit Object Bounding Boxes
        visionResult.detectedObjects.forEach { box ->
            val left = box.normalizedRect.left * size.width
            val top = box.normalizedRect.top * size.height
            val right = box.normalizedRect.right * size.width
            val bottom = box.normalizedRect.bottom * size.height
            val w = (right - left).coerceAtLeast(16f)
            val h = (bottom - top).coerceAtLeast(16f)

            drawRect(
                color = EmeraldSafe.copy(alpha = 0.12f),
                topLeft = Offset(left, top),
                size = Size(w, h)
            )
            drawRect(
                color = EmeraldSafe,
                topLeft = Offset(left, top),
                size = Size(w, h),
                style = Stroke(width = 2.5.dp.toPx())
            )
        }
    }
}
