package com.listenai.localparlor.ui.parlor

import android.graphics.Bitmap
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors

@Composable
fun CameraPreview(
  enabled: Boolean,
  onFrame: (Bitmap) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!enabled) return

  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
  val previewView = remember {
    PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
  }

  AndroidView(factory = { previewView }, modifier = modifier)

  DisposableEffect(enabled, lifecycleOwner) {
    val providerFuture = ProcessCameraProvider.getInstance(context)
    val listener =
      Runnable {
        val cameraProvider = providerFuture.get()
        val preview =
          Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        val analysis =
          ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
            .also {
              it.setAnalyzer(cameraExecutor) { proxy ->
                runCatching {
                  val bitmap = proxy.toBitmap()
                  onFrame(bitmap)
                  bitmap.recycle()
                }
                proxy.close()
              }
            }
        cameraProvider.unbindAll()
        cameraProvider.bindToLifecycle(
          lifecycleOwner,
          CameraSelector.DEFAULT_BACK_CAMERA,
          preview,
          analysis,
        )
      }
    providerFuture.addListener(listener, ContextCompat.getMainExecutor(context))

    onDispose {
      ProcessCameraProvider.getInstance(context).get().unbindAll()
      cameraExecutor.shutdown()
    }
  }
}
