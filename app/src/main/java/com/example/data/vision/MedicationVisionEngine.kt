package com.example.data.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.domain.model.DetectionSource
import com.example.domain.model.MedicationDateUtils
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.DetectedObject
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

data class DetectedObjectBox(
    val trackingId: Int?,
    val label: String,
    val confidence: Float,
    val normalizedRect: RectF
)

data class ParsedMedicationCandidate(
    val suggestedName: String,
    val suggestedCategory: String,
    val expirationIso: String,
    val lotNumber: String,
    val barcodeValue: String?,
    val detectionSource: DetectionSource,
    val confidence: Double,
    val rawSnippet: String
)

data class VisionFrameResult(
    val detectedObjects: List<DetectedObjectBox> = emptyList(),
    val recognizedLines: List<String> = emptyList(),
    val barcodes: List<String> = emptyList(),
    val parsedCandidate: ParsedMedicationCandidate? = null,
    val inferenceLatencyMs: Long = 0L,
    val frameTimestampMs: Long = System.currentTimeMillis()
)

object ExpirationDateParser {

    private val monthMap = mapOf(
        "JAN" to 1, "FEB" to 2, "MAR" to 3, "APR" to 4,
        "MAY" to 5, "JUN" to 6, "JUL" to 7, "AUG" to 8,
        "SEP" to 9, "SEPT" to 9, "OCT" to 10, "NOV" to 11, "DEC" to 12
    )

    private val medicationDictionary = listOf(
        "EPINEPHRINE" to "EPINEPHRINE",
        "EPIPEN" to "EPINEPHRINE",
        "POTASSIUM IODIDE" to "RADIATION_COUNTERMEASURE",
        "PRUSSIAN BLUE" to "RADIATION_COUNTERMEASURE",
        "DTPA" to "RADIATION_COUNTERMEASURE",
        "NALOXONE" to "TRAUMA_HEMOSTATIC",
        "TRANEXAMIC" to "TRAUMA_HEMOSTATIC",
        "TXA" to "TRAUMA_HEMOSTATIC",
        "CEFTRIAXONE" to "ANTIBIOTIC",
        "CEFAZOLIN" to "ANTIBIOTIC",
        "AMOXICILLIN" to "ANTIBIOTIC",
        "DOXYCYCLINE" to "ANTIBIOTIC",
        "CIPROFLOXACIN" to "ANTIBIOTIC",
        "AZITHROMYCIN" to "ANTIBIOTIC",
        "KETAMINE" to "ANALGESIC",
        "MORPHINE" to "ANALGESIC",
        "FENTANYL" to "ANALGESIC",
        "LIDOCAINE" to "ANALGESIC",
        "IBUPROFEN" to "ANALGESIC",
        "ACETAMINOPHEN" to "ANALGESIC",
        "PARACETAMOL" to "ANALGESIC",
        "AMIODARONE" to "CARDIAC",
        "NITROGLYCERIN" to "CARDIAC",
        "ATROPINE" to "CARDIAC",
        "ADENOSINE" to "CARDIAC",
        "INSULIN" to "CRYOGENIC_BIOLOGIC",
        "PLASMA" to "CRYOGENIC_BIOLOGIC",
        "ALBUMIN" to "CRYOGENIC_BIOLOGIC",
        "VACCINE" to "CRYOGENIC_BIOLOGIC",
        "ONDANSETRON" to "GENERAL",
        "DEXAMETHASONE" to "GENERAL",
        "SALINE" to "GENERAL"
    )

    fun extractExpirationIso(lines: List<String>, barcodes: List<String> = emptyList()): String? {
        // 1. Check GS1 barcode AI (17)YYMMDD
        for (code in barcodes) {
            val gs1Match = Regex("""(?:\(17\)|\]d2.*?17|^01\d{14}17)(\d{2})(\d{2})(\d{2})""").find(code)
            if (gs1Match != null) {
                val yy = gs1Match.groupValues[1].toIntOrNull() ?: continue
                val mm = gs1Match.groupValues[2].toIntOrNull() ?: continue
                val dd = gs1Match.groupValues[3].toIntOrNull() ?: continue
                val iso = buildValidIsoDate(2000 + yy, mm, if (dd == 0) lastDayOfMonth(2000 + yy, mm) else dd)
                if (iso != null) return iso
            }
        }

        val combined = lines.joinToString("\n")
        val upper = combined.uppercase(Locale.US)

        // Prioritize lines that carry expiration keywords
        val prioritizedLines = lines.sortedByDescending { line ->
            val u = line.uppercase(Locale.US)
            when {
                u.contains("EXP") || u.contains("USE BY") || u.contains("BEST BEFORE") -> 3
                u.contains("VALID") || u.contains("ED ") -> 2
                else -> 0
            }
        }

        for (line in prioritizedLines) {
            val u = line.uppercase(Locale.US)
            // YYYY-MM-DD or YYYY/MM/DD or YYYY.MM.DD
            Regex("""(20\d{2})[-/.](1[0-2]|0?[1-9])[-/.](3[01]|[12]\d|0?[1-9])\b""").find(u)?.let { m ->
                buildValidIsoDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
                    ?.let { return it }
            }
            // DD/MM/YYYY or DD-MM-YYYY or MM/DD/YYYY (prefer month <= 12)
            Regex("""\b(3[01]|[12]\d|0?[1-9])[-/.](3[01]|[12]\d|0?[1-9])[-/.](20\d{2})\b""").find(u)?.let { m ->
                val a = m.groupValues[1].toInt()
                val b = m.groupValues[2].toInt()
                val y = m.groupValues[3].toInt()
                val (mm, dd) = if (b <= 12 && a > 12) b to a else if (a <= 12) a to b else b to a
                buildValidIsoDate(y, mm, dd)?.let { return it }
            }
            // DD MMM YYYY (e.g., 15 AUG 2027)
            Regex("""\b(3[01]|[12]\d|0?[1-9])\s+(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|SEPT|OCT|NOV|DEC)\s+(20\d{2})\b""").find(u)?.let { m ->
                val dd = m.groupValues[1].toInt()
                val mm = monthMap[m.groupValues[2]] ?: 1
                val yyyy = m.groupValues[3].toInt()
                buildValidIsoDate(yyyy, mm, dd)?.let { return it }
            }
            // MMM YYYY or MMM YY (e.g., AUG 2027 or EXP AUG 27)
            Regex("""(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|SEPT|OCT|NOV|DEC)[\s\-/]+(20\d{2}|\d{2})\b""").find(u)?.let { m ->
                val mm = monthMap[m.groupValues[1]] ?: 1
                val rawYear = m.groupValues[2].toInt()
                val yyyy = if (rawYear < 100) 2000 + rawYear else rawYear
                buildValidIsoDate(yyyy, mm, lastDayOfMonth(yyyy, mm))?.let { return it }
            }
            // MM/YYYY or MM-YYYY
            Regex("""\b(0?[1-9]|1[0-2])[-/.](20\d{2})\b""").find(u)?.let { m ->
                val mm = m.groupValues[1].toInt()
                val yyyy = m.groupValues[2].toInt()
                buildValidIsoDate(yyyy, mm, lastDayOfMonth(yyyy, mm))?.let { return it }
            }
            // EXP MM/YY or EXP: MM-YY
            if (u.contains("EXP") || u.contains("USE BY") || u.contains("ED")) {
                Regex("""\b(0?[1-9]|1[0-2])[-/.](\d{2})\b""").find(u)?.let { m ->
                    val mm = m.groupValues[1].toInt()
                    val yyyy = 2000 + m.groupValues[2].toInt()
                    buildValidIsoDate(yyyy, mm, lastDayOfMonth(yyyy, mm))?.let { return it }
                }
            }
        }

        // Fallback scan on full upper text for YYYY-MM
        Regex("""(20\d{2})[-/.](0?[1-9]|1[0-2])\b""").find(upper)?.let { m ->
            val yyyy = m.groupValues[1].toInt()
            val mm = m.groupValues[2].toInt()
            buildValidIsoDate(yyyy, mm, lastDayOfMonth(yyyy, mm))?.let { return it }
        }
        return null
    }

    fun extractLotNumber(lines: List<String>): String? {
        for (line in lines) {
            val u = line.uppercase(Locale.US)
            Regex("""(?:LOT|BATCH|BN|L#)[\s:#\-]*([A-Z0-9\-]{3,20})""").find(u)?.let { m ->
                val lot = m.groupValues[1].trim()
                if (lot.isNotEmpty() && lot != "NO" && lot != "NUMBER") return lot
            }
        }
        return null
    }

    fun inferMedicationAndCategory(lines: List<String>): Pair<String, String> {
        val joinedUpper = lines.joinToString(" ").uppercase(Locale.US)
        for ((keyword, category) in medicationDictionary) {
            if (joinedUpper.contains(keyword)) {
                val matchingLine = lines.firstOrNull { it.uppercase(Locale.US).contains(keyword) }
                val cleanName = matchingLine?.trim()?.take(60)
                    ?: keyword.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
                return cleanName to category
            }
        }
        // Otherwise pick the first clean non-date, non-lot line with >= 4 letters
        val candidateLine = lines.firstOrNull { line ->
            val clean = line.trim()
            val u = clean.uppercase(Locale.US)
            clean.length in 4..60 &&
                clean.count { it.isLetter() } >= 4 &&
                !u.startsWith("EXP") &&
                !u.startsWith("LOT") &&
                !u.startsWith("USE BY")
        }
        return (candidateLine?.trim() ?: "") to "GENERAL"
    }

    private fun lastDayOfMonth(year: Int, month: Int): Int {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    private fun buildValidIsoDate(year: Int, month: Int, day: Int): String? {
        if (year !in 2020..2099 || month !in 1..12) return null
        val maxDay = lastDayOfMonth(year, month)
        val safeDay = day.coerceIn(1, maxDay)
        val iso = String.format(Locale.US, "%04d-%02d-%02d", year, month, safeDay)
        return if (MedicationDateUtils.parseIsoDateToEpochMs(iso) != null) iso else null
    }
}

class MedicationVisionAnalyzer(
    private val onResult: (VisionFrameResult) -> Unit
) : ImageAnalysis.Analyzer {

    private val streamObjectDetector = ObjectDetection.getClient(
        ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
    )
    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val barcodeScanner = BarcodeScanning.getClient()

    private val isBusy = AtomicBoolean(false)
    private val lastRunMs = AtomicLong(0L)

    @ExperimentalGetImage
    override fun analyze(imageProxy: ImageProxy) {
        val now = System.currentTimeMillis()
        if (isBusy.get() || now - lastRunMs.get() < 350L) {
            imageProxy.close()
            return
        }
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        isBusy.set(true)
        lastRunMs.set(now)
        val startNs = System.nanoTime()
        val rotation = imageProxy.imageInfo.rotationDegrees
        val uprightWidth = if (rotation == 90 || rotation == 270) imageProxy.height else imageProxy.width
        val uprightHeight = if (rotation == 90 || rotation == 270) imageProxy.width else imageProxy.height

        val inputImage = InputImage.fromMediaImage(mediaImage, rotation)

        val objTask = streamObjectDetector.process(inputImage)
        val textTask = textRecognizer.process(inputImage)
        val barcodeTask = barcodeScanner.process(inputImage)

        Tasks.whenAllComplete(objTask, textTask, barcodeTask)
            .addOnCompleteListener {
                try {
                    val objects = if (objTask.isSuccessful) objTask.result.orEmpty() else emptyList()
                    val visionText = if (textTask.isSuccessful) textTask.result else null
                    val barcodeList = if (barcodeTask.isSuccessful) barcodeTask.result.orEmpty() else emptyList()

                    val boxes = mapDetectedObjects(objects, uprightWidth.toFloat(), uprightHeight.toFloat())
                    val lines = visionText?.textBlocks?.flatMap { block ->
                        block.lines.map { it.text.trim() }
                    }?.filter { it.isNotEmpty() } ?: emptyList()
                    val barcodeStrings = barcodeList.mapNotNull { it.rawValue?.trim() }.filter { it.isNotEmpty() }

                    val candidate = buildCandidate(boxes, lines, barcodeStrings, DetectionSource.ML_OBJECT_OCR)
                    val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

                    onResult(
                        VisionFrameResult(
                            detectedObjects = boxes,
                            recognizedLines = lines,
                            barcodes = barcodeStrings,
                            parsedCandidate = candidate,
                            inferenceLatencyMs = latencyMs,
                            frameTimestampMs = System.currentTimeMillis()
                        )
                    )
                } catch (e: Exception) {
                    Log.w("MedVaultVision", "Frame analysis error: ${e.message}")
                } finally {
                    isBusy.set(false)
                    imageProxy.close()
                }
            }
    }

    fun close() {
        runCatching { streamObjectDetector.close() }
        runCatching { textRecognizer.close() }
        runCatching { barcodeScanner.close() }
    }
}

object StaticImageVisionProcessor {
    suspend fun analyzeUri(context: Context, uri: Uri): Result<VisionFrameResult> =
        withContext(Dispatchers.IO) {
            val singleDetector = ObjectDetection.getClient(
                ObjectDetectorOptions.Builder()
                    .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                    .enableMultipleObjects()
                    .enableClassification()
                    .build()
            )
            val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val barcodeScanner = BarcodeScanning.getClient()
            try {
                val startNs = System.nanoTime()
                val bitmap: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                        decoder.isMutableRequired = false
                    }
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
                val inputImage = InputImage.fromBitmap(bitmap, 0)
                val objTask = singleDetector.process(inputImage)
                val textTask = textRecognizer.process(inputImage)
                val barcodeTask = barcodeScanner.process(inputImage)
                Tasks.await(Tasks.whenAllComplete(objTask, textTask, barcodeTask))

                val objects = if (objTask.isSuccessful) objTask.result.orEmpty() else emptyList()
                val visionText = if (textTask.isSuccessful) textTask.result else null
                val barcodeList = if (barcodeTask.isSuccessful) barcodeTask.result.orEmpty() else emptyList()

                val boxes = mapDetectedObjects(objects, bitmap.width.toFloat(), bitmap.height.toFloat())
                val lines = visionText?.textBlocks?.flatMap { block ->
                    block.lines.map { it.text.trim() }
                }?.filter { it.isNotEmpty() } ?: emptyList()
                val barcodeStrings = barcodeList.mapNotNull { it.rawValue?.trim() }.filter { it.isNotEmpty() }
                val source = if (barcodeStrings.isNotEmpty()) DetectionSource.BARCODE_OCR else DetectionSource.ML_OBJECT_OCR
                val candidate = buildCandidate(boxes, lines, barcodeStrings, source)
                val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

                Result.success(
                    VisionFrameResult(
                        detectedObjects = boxes,
                        recognizedLines = lines,
                        barcodes = barcodeStrings,
                        parsedCandidate = candidate,
                        inferenceLatencyMs = latencyMs
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { singleDetector.close() }
                runCatching { textRecognizer.close() }
                runCatching { barcodeScanner.close() }
            }
        }
}

private fun mapDetectedObjects(
    objects: List<DetectedObject>,
    width: Float,
    height: Float
): List<DetectedObjectBox> {
    if (width <= 0f || height <= 0f) return emptyList()
    return objects.map { obj ->
        val box = obj.boundingBox
        val topLabel = obj.labels.maxByOrNull { it.confidence }
        val labelText = topLabel?.text?.takeIf { it.isNotBlank() } ?: "Medical Package"
        val conf = topLabel?.confidence ?: 0.78f
        DetectedObjectBox(
            trackingId = obj.trackingId,
            label = labelText,
            confidence = conf,
            normalizedRect = RectF(
                (box.left / width).coerceIn(0f, 1f),
                (box.top / height).coerceIn(0f, 1f),
                (box.right / width).coerceIn(0f, 1f),
                (box.bottom / height).coerceIn(0f, 1f)
            )
        )
    }
}

private fun buildCandidate(
    boxes: List<DetectedObjectBox>,
    lines: List<String>,
    barcodes: List<String>,
    source: DetectionSource
): ParsedMedicationCandidate? {
    if (boxes.isEmpty() && lines.isEmpty() && barcodes.isEmpty()) return null
    val parsedExpiry = ExpirationDateParser.extractExpirationIso(lines, barcodes)
        ?: MedicationDateUtils.defaultFutureDateIso(180)
    val parsedLot = ExpirationDateParser.extractLotNumber(lines) ?: "LOT-CV-01"
    val (name, category) = ExpirationDateParser.inferMedicationAndCategory(lines)
    val bestConfidence = boxes.maxOfOrNull { it.confidence.toDouble() }
        ?: if (lines.isNotEmpty()) 0.85 else 0.75
    val roundedConfidence = (bestConfidence * 100.0).roundToInt() / 100.0
    return ParsedMedicationCandidate(
        suggestedName = name.ifEmpty { if (barcodes.isNotEmpty()) "Barcode Asset ${barcodes.first().take(12)}" else "Detected Medical Unit" },
        suggestedCategory = category,
        expirationIso = parsedExpiry,
        lotNumber = parsedLot,
        barcodeValue = barcodes.firstOrNull(),
        detectionSource = if (barcodes.isNotEmpty()) DetectionSource.BARCODE_OCR else source,
        confidence = roundedConfidence,
        rawSnippet = lines.take(4).joinToString(" | ")
    )
}
