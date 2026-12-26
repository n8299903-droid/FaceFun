package com.facefun.app

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.*
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.*
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var preview: PreviewView
    private lateinit var overlay: FaceOverlay
    private var capture: ImageCapture? = null
    private var maskIndex = 0
    private var lastFaces: List<Face> = emptyList()
    private var lastImageWidth = 1
    private var lastImageHeight = 1
    private var lastRotation = 0
    private val masks = listOf("🐶 Пёс", "😎 Очки", "🤡 Клоун", "🐱 Кот", "👽 Пришелец")
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(20, 10, 35)
        window.navigationBarColor = Color.rgb(20, 10, 35)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(20,10,35)) }
        preview = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        overlay = FaceOverlay(this)
        root.addView(preview, FrameLayout.LayoutParams(-1, -1))
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        val top = TextView(this).apply {
            text = "FACEFUN  ✨"
            textSize = 22f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(12, 24, 12, 18); setShadowLayer(12f,0f,0f,0xFFB05CFF.toInt())
        }
        root.addView(top, FrameLayout.LayoutParams(-1, 76, Gravity.TOP))
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(18, 12, 18, 28); setBackgroundColor(0xCC160D25.toInt())
        }
        val maskName = TextView(this).apply {
            text = masks[maskIndex]; textSize = 17f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        val change = Button(this).apply { text = "МАСКИ"; setOnClickListener {
            maskIndex = (maskIndex + 1) % masks.size
            overlay.setFaces(lastFaces, lastImageWidth, lastImageHeight, lastRotation, maskIndex)
            maskName.text = masks[maskIndex]
        } }
        val shot = Button(this).apply { text = "● ФОТО"; setOnClickListener { takePhoto() } }
        row.addView(change); row.addView(shot)
        bottom.addView(maskName); bottom.addView(row)
        val lp = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
        root.addView(bottom, lp)
        setContentView(root)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 7)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startCamera()
        else Toast.makeText(this, "Нужен доступ к камере для масок", Toast.LENGTH_LONG).show()
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val previewUseCase = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
            capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
            val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            val options = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build()
            val detector = FaceDetection.getClient(options)
            analysis.setAnalyzer(executor) { proxy ->
                val media = proxy.image
                if (media == null) { proxy.close(); return@setAnalyzer }
                val input = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                detector.process(input)
                    .addOnSuccessListener { faces ->
                        overlay.post {
                            lastFaces = faces
                            lastImageWidth = media.width
                            lastImageHeight = media.height
                            lastRotation = proxy.imageInfo.rotationDegrees
                            overlay.setFaces(faces, media.width, media.height, proxy.imageInfo.rotationDegrees)
                        }
                    }
                    .addOnCompleteListener { proxy.close() }
            }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, previewUseCase, capture, analysis)
            } catch (_: Exception) {
                Toast.makeText(this, "Не удалось запустить камеру", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        val imageCapture = capture ?: return
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "FaceFun_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FaceFun")
        }
        val options = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).build()
        imageCapture.takePicture(options, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    Toast.makeText(this@MainActivity, "Фото сохранено в Галерею", Toast.LENGTH_SHORT).show()
                }
                override fun onError(exc: ImageCaptureException) {
                    Toast.makeText(this@MainActivity, "Ошибка фото: ${exc.message}", Toast.LENGTH_LONG).show()
                }
            })
    }

    override fun onDestroy() { super.onDestroy(); executor.shutdown() }
}

class FaceOverlay(context: android.content.Context) : View(context) {
    private var mask = 0
    private var faces: List<Face> = emptyList()
    private var sourceW = 1
    private var sourceH = 1
    private var rotation = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun setFaces(value: List<Face>, w: Int, h: Int, r: Int, selectedMask: Int? = null) {
        faces = value; sourceW = w; sourceH = h; rotation = r
        if (selectedMask != null) mask = selectedMask.coerceIn(0, 4)
        invalidate()
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val rotated = rotation == 90 || rotation == 270
        val sw = if (rotated) sourceH.toFloat() else sourceW.toFloat()
        val sh = if (rotated) sourceW.toFloat() else sourceH.toFloat()
        val scale = maxOf(width / sw, height / sh)
        val dx = (width - sw * scale) / 2f
        val dy = (height - sh * scale) / 2f
        faces.forEach { face ->
            val b = face.boundingBox
            val left = width - (b.right * scale + dx)
            val right = width - (b.left * scale + dx)
            val top = b.top * scale + dy
            val bottom = b.bottom * scale + dy
            val cx = (left + right) / 2f
            val cy = (top + bottom) / 2f
            val fw = right - left
            when (mask) {
                0 -> {
                    paint.color = Color.rgb(115,72,42); paint.style = Paint.Style.FILL
                    canvas.drawOval(left-fw*.08f, top-fw*.35f, left+fw*.30f, top+fw*.18f, paint)
                    canvas.drawOval(right-fw*.30f, top-fw*.35f, right+fw*.08f, top+fw*.18f, paint)
                    paint.color = Color.rgb(255,190,170)
                    canvas.drawOval(cx-fw*.09f, cy-fw*.02f, cx+fw*.09f, cy+fw*.12f, paint)
                }
                1 -> {
                    paint.color = Color.BLACK; paint.style = Paint.Style.FILL
                    canvas.drawRoundRect(left+fw*.08f, cy-fw*.08f, cx-fw*.03f, cy+fw*.10f, 18f,18f,paint)
                    canvas.drawRoundRect(cx+fw*.03f, cy-fw*.08f, right-fw*.08f, cy+fw*.10f, 18f,18f,paint)
                    paint.color = Color.WHITE; paint.strokeWidth = 7f
                    canvas.drawLine(cx-fw*.04f, cy, cx+fw*.04f, cy, paint)
                }
                2 -> {
                    paint.color = Color.RED; paint.style = Paint.Style.FILL
                    canvas.drawCircle(cx, cy, fw*.10f, paint)
                    paint.color = Color.WHITE; paint.textSize = fw*.13f
                    canvas.drawText("CLOWN", cx-fw*.22f, top-fw*.12f, paint)
                }
                3 -> {
                    paint.color = Color.rgb(245,170,210); paint.style = Paint.Style.FILL
                    val path = Path().apply { moveTo(left+fw*.08f,top+fw*.12f); lineTo(left+fw*.12f,top-fw*.22f); lineTo(left+fw*.34f,top+fw*.08f); close() }
                    canvas.drawPath(path,paint)
                    val path2 = Path().apply { moveTo(right-fw*.08f,top+fw*.12f); lineTo(right-fw*.12f,top-fw*.22f); lineTo(right-fw*.34f,top+fw*.08f); close() }
                    canvas.drawPath(path2,paint)
                    paint.color = Color.rgb(255,130,180)
                    canvas.drawCircle(cx,cy+fw*.04f,fw*.07f,paint)
                }
                else -> {
                    paint.color = Color.rgb(80,255,170); paint.style = Paint.Style.STROKE; paint.strokeWidth = 9f
                    canvas.drawOval(left-fw*.10f,top-fw*.15f,right+fw*.10f,bottom+fw*.08f,paint)
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(cx,cy,fw*.06f,paint)
                }
            }
        }
    }
}
