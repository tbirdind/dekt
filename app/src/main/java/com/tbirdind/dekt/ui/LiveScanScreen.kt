package com.tbirdind.dekt.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.util.Size
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.tbirdind.dekt.AppModel
import com.tbirdind.dekt.core.CardDetector
import com.tbirdind.dekt.core.Deck
import com.tbirdind.dekt.core.LiveScan
import com.tbirdind.dekt.core.Section
import com.tbirdind.dekt.scan.PhoneScanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun hasCamera(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/** Point the camera at one card after another; each is added as soon as it's read. */
@Composable
fun LiveScanScreen(model: AppModel, deck: Deck, back: () -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(hasCamera(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    var section by rememberSaveable { mutableStateOf(Section.MAIN) }
    var last by remember { mutableStateOf<Pair<String, Section>?>(null) }
    var light by remember { mutableStateOf(false) }

    Screen(
        title = "Live scan",
        back = back,
        actions = { if (allowed) TextButton(onClick = { light = !light }) { Text(if (light) "Light off" else "Light on") } },
        bottom = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                val added = last
                val quantity = added?.let { (name, s) -> deck.cards.firstOrNull { it.name == name && it.section == s }?.quantity } ?: 0
                if (added == null) Text("Hold one card inside the frame until it's added.", Modifier.padding(vertical = 12.dp))
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(added.first, style = MaterialTheme.typography.titleMedium)
                        Text(if (quantity > 0) "In ${added.second.label.lowercase()}" else "Removed", style = MaterialTheme.typography.bodySmall)
                    }
                    Stepper(quantity, added.first) { model.setQuantity(deck.id, added.first, added.second, it) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SectionChips(deck.format, section) { section = it }
                }
                Text("Main deck ${deck.count(Section.MAIN)}, sideboard ${deck.count(Section.SIDEBOARD)}", style = MaterialTheme.typography.bodySmall)
            }
        }
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
            if (allowed) {
                CameraView(model, light) { name ->
                    model.addCard(deck.id, name, section)
                    last = name to section
                }
                Box(Modifier.fillMaxHeight(0.86f).aspectRatio(63f / 88f, matchHeightConstraintsFirst = true).border(3.dp, Color.White, RoundedCornerShape(16.dp)))
                if (model.index == null) Text(model.indexError ?: "Getting the card list…", color = Color.White)
            } else Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Dekt needs your camera to scan cards live. Frames are read on your phone and never saved.")
                Button(onClick = { ask.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
                TextButton(onClick = {
                    openOutside(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                }) { Text("Open app settings") }
            }
        }
    }
}

@Composable
private fun CameraView(model: AppModel, light: Boolean, onCard: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val addCard by rememberUpdatedState(onCard)
    val index by rememberUpdatedState(model.index)
    val lightOn by rememberUpdatedState(light)
    var camera by remember { mutableStateOf<Camera?>(null) }
    val view = remember { PreviewView(context).apply { keepScreenOn = true } }

    DisposableEffect(owner) {
        val scanner = PhoneScanner()
        val live = LiveScan()
        var closed = false
        var provider: ProcessCameraProvider? = null
        val main = ContextCompat.getMainExecutor(context)
        val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(
                ResolutionSelector.Builder().setResolutionStrategy(
                    ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                ).build()
            ).build()
        analysis.setAnalyzer(main) { frame ->
            val names = index
            if (closed || names == null) { frame.close(); return@setAnalyzer }
            scope.launch {
                try {
                    val lines = frame.toInput()?.let { scanner.readFrame(it) } ?: emptyList()
                    val card = withContext(Dispatchers.Default) {
                        // The card being shown is the closest one, so its title has the biggest letters.
                        CardDetector(names).detect(lines).filter { it.score >= 0.9 }.maxByOrNull { it.line.height }?.name
                    }
                    live.see(card, SystemClock.elapsedRealtime())?.let {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        addCard(it)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("LiveScan", "Frame skipped", e)
                } finally {
                    frame.close()
                }
            }
        }
        val opening = ProcessCameraProvider.getInstance(context)
        opening.addListener({
            if (!closed) try {
                provider = opening.get().also {
                    it.unbindAll()
                    camera = it.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
                camera?.cameraControl?.enableTorch(lightOn)
            } catch (e: Exception) {
                Log.w("LiveScan", "Camera", e)
                toast(context, "Couldn't start the camera. Close other camera apps and try again.")
            }
        }, main)
        onDispose {
            closed = true
            analysis.clearAnalyzer()
            provider?.unbindAll()
        }
    }
    DisposableEffect(light, camera) {
        camera?.cameraControl?.enableTorch(light)
        onDispose { }
    }
    AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
private fun ImageProxy.toInput(): InputImage? = image?.let { InputImage.fromMediaImage(it, imageInfo.rotationDegrees) }
