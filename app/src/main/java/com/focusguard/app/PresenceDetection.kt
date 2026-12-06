
package com.focusguard.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.Executors

class PresenceDetection(
    private val context: Context,
    private val onPresenceChanged: (Boolean) -> Unit
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    private var lastFaceTime = System.currentTimeMillis()
    private var facePresent = false
    private var monitoring = false
    private var absenceReported = false

    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(
                FaceDetectorOptions.PERFORMANCE_MODE_FAST
            )
            .build()
    )

    fun start(owner: LifecycleOwner) {
        if (monitoring) return

        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        monitoring = true
        lastFaceTime = System.currentTimeMillis()

        val providerFuture =
            ProcessCameraProvider.getInstance(context)

        providerFuture.addListener({
            if (!monitoring) return@addListener

            val provider = providerFuture.get()

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(
                    ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                )
                .build()

            analysis.setAnalyzer(executor) { imageProxy ->
                analyzeImage(imageProxy)
            }

            try {
                provider.unbindAll()
                provider.bindToLifecycle(
                    owner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    analysis
                )
            } catch (_: Exception) {
                monitoring = false
            }
        }, ContextCompat.getMainExecutor(context))

        checkAbsence()
    }

    private fun analyzeImage(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image

        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val image = InputImage.fromMediaImage(
            mediaImage,
            imageProxy.imageInfo.rotationDegrees
        )

        detector.process(image)
            .addOnSuccessListener { faces ->
                if (faces.isNotEmpty()) {
    lastFaceTime = System.currentTimeMillis()
    absenceReported = false

                    if (!facePresent) {
                        facePresent = true
                        onPresenceChanged(true)
                    }
                }
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun checkAbsence() {
    if (!monitoring) return

    val absentFor =
        System.currentTimeMillis() - lastFaceTime

    if (absentFor >= 30_000 && !absenceReported) {
        absenceReported = true
        facePresent = false
        onPresenceChanged(false)
    }

    handler.postDelayed({ checkAbsence() }, 1000)
}

    fun stop() {
        monitoring = false
        handler.removeCallbacksAndMessages(null)

        val providerFuture =
            ProcessCameraProvider.getInstance(context)

        providerFuture.addListener({
            try {
                providerFuture.get().unbindAll()
            } catch (_: Exception) {
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun release() {
        stop()
        detector.close()
        executor.shutdown()
    }
}
