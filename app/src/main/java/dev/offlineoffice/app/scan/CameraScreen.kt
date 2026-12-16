// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.scan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.ZoomState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Mint = Color(0xFF93ECD3)
private val Slate = Color(0xFF10211F)

@Composable
internal fun CameraScreen(
    directory: File, count: Int, pending: Int, thumbnail: File?, finishing: Boolean,
    onPhoto: (File, Boolean) -> Unit, onUndo: () -> Unit, onFinish: () -> Unit,
    onClose: () -> Unit, onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    fun allowed() = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(allowed()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) {
        if (!granted && !asked) {
            asked = true
            permission.launch(Manifest.permission.CAMERA)
        }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = allowed()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    var autoCrop by rememberSaveable { mutableStateOf(true) }
    var taking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var lens by remember { mutableStateOf<Camera?>(null) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var torch by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf<ZoomState?>(null) }
    fun zoomTo(value: Float) {
        val camera = lens ?: return
        val limits = camera.cameraInfo.zoomState.value ?: return
        if (taking || !value.isFinite()) return
        camera.cameraControl.setZoomRatio(value.coerceIn(limits.minZoomRatio, limits.maxZoomRatio))
    }
    val view = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    if (granted && !finishing && !failed) {
        DisposableEffect(owner, view) {
            var closed = false
            var provider: ProcessCameraProvider? = null
            val preview = Preview.Builder().build()
            val photo = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
            val zoomObserver = Observer<ZoomState> { zoom = it }
            val state = Observer<CameraState> {
                capture = if (it.type == CameraState.Type.OPEN) photo else null
                if (it.error != null) failed = true
            }
            try {
                val future = ProcessCameraProvider.getInstance(context)
                future.addListener({
                    if (!closed) {
                        try {
                            val cameras = future.get()
                            provider = cameras
                            preview.setSurfaceProvider(view.surfaceProvider)
                            val selector = if (cameras.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))
                                CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                            val bound = cameras.bindToLifecycle(owner, selector, preview, photo)
                            lens = bound
                            bound.cameraInfo.cameraState.observe(owner, state)
                            bound.cameraInfo.zoomState.observe(owner, zoomObserver)
                            var pinched = false
                            val pinch = ScaleGestureDetector(context,
                                object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                                    override fun onScale(detector: ScaleGestureDetector): Boolean {
                                        val ratio = bound.cameraInfo.zoomState.value?.zoomRatio ?: return false
                                        zoomTo(ratio * detector.scaleFactor)
                                        return true
                                    }
                                }).apply { isQuickScaleEnabled = false }
                            view.setOnTouchListener { _, event ->
                                if (event.actionMasked == MotionEvent.ACTION_DOWN) pinched = false
                                if (event.pointerCount > 1) pinched = true
                                pinch.onTouchEvent(event)
                                if (event.actionMasked == MotionEvent.ACTION_UP && !pinched && !taking) {
                                    val point = view.meteringPointFactory.createPoint(event.x, event.y)
                                    bound.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                                    view.performClick()
                                }
                                true
                            }
                        } catch (_: Exception) { failed = true }
                    }
                }, context.mainExecutor)
            } catch (_: Exception) { failed = true }
            onDispose {
                closed = true
                view.setOnTouchListener(null)
                lens?.cameraInfo?.cameraState?.removeObserver(state)
                lens?.cameraInfo?.zoomState?.removeObserver(zoomObserver)
                zoom = null
                provider?.unbind(preview, photo)
                lens = null
                capture = null
                torch = false
            }
        }
    }
    val locked = taking || finishing
    BackHandler { if (!locked) onClose() }
    val shutterEnabled = capture != null && granted && !failed && !locked
    fun shoot() {
        val photo = capture ?: return
        if (taking || finishing) return
        taking = true
        val crop = autoCrop
        val file = File(directory, "shot-${java.util.UUID.randomUUID()}.jpg")
        fun fail() {
            file.delete()
            taking = false
            onError("Couldn’t capture the page. Check the camera and free space, then retry.")
        }
        try {
            view.display?.let { photo.targetRotation = it.rotation }
            photo.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), context.mainExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                        taking = false
                        onPhoto(file, crop)
                    }
                    override fun onError(exception: ImageCaptureException) = fail()
                })
        } catch (_: Exception) { fail() }
    }

    Surface(color = Slate, contentColor = Color.White, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.safeDrawingPadding().fillMaxSize()) {
            val wide = maxWidth > maxHeight
            Column(Modifier.fillMaxSize().padding(end = if (wide) 110.dp else 0.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = !locked, onClick = onClose) { Text("Close", color = Mint) }
                    Text("Create PDF", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    if (lens?.cameraInfo?.hasFlashUnit() == true) {
                        TextButton(enabled = !locked, onClick = {
                            val camera = lens ?: return@TextButton
                            val enabled = !torch
                            val result = camera.cameraControl.enableTorch(enabled)
                            result.addListener({
                                if (lens === camera) {
                                    try { result.get(); torch = enabled }
                                    catch (_: Exception) { onError("Light unavailable") }
                                }
                            }, context.mainExecutor)
                        }) { Text(if (torch) "Light off" else "Light on", color = Mint) }
                    } else Spacer(Modifier.width(64.dp))
                }
                Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
                    when {
                        finishing -> CircularProgressIndicator(color = Mint)
                        !granted || failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (!granted) "Allow camera access to scan paper on this device."
                                else "Camera unavailable. Close other camera apps and try again.",
                                Modifier.padding(12.dp), textAlign = TextAlign.Center)
                            Row {
                                Button(onClick = {
                                    if (granted) failed = false else permission.launch(Manifest.permission.CAMERA)
                                }) { Text(if (granted) "Retry" else "Allow camera") }
                                if (!granted) TextButton(onClick = {
                                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)))
                                }) { Text("Settings", color = Mint) }
                            }
                        }
                        else -> {
                            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
                            if (capture == null) CircularProgressIndicator(color = Mint)
                            else zoom?.takeIf { it.maxZoomRatio > it.minZoomRatio }?.let { bounds ->
                                ZoomControls(bounds, !locked, ::zoomTo,
                                    Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(when {
                        finishing -> "Preparing PDF…"
                        taking -> "Capturing…"
                        pending > 0 -> "Processing $pending · ${count + pending} total"
                        count == 0 -> "Fit the page in view"
                        count == 1 -> "1 page ready"
                        else -> "$count pages ready"
                    }, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium)
                    TextButton(enabled = !locked, onClick = { autoCrop = !autoCrop },
                        modifier = Modifier.semantics { stateDescription = if (autoCrop) "Auto crop enabled" else "Full frame" }) {
                        Text(if (autoCrop) "Auto crop" else "Full frame", color = Mint)
                    }
                }
                if (!wide) Spacer(Modifier.height(104.dp))
            }
            val review: @Composable () -> Unit = {
                LastPage(thumbnail, count, enabled = !locked && pending == 0 && count > 0, onUndo)
            }
            val shutter: @Composable () -> Unit = {
                Box(Modifier.size(76.dp).clip(CircleShape).border(3.dp, Mint, CircleShape)
                    .clickable(enabled = shutterEnabled, role = Role.Button) { shoot() }
                    .semantics { contentDescription = "Capture page ${count + pending + 1}" }
                    .padding(7.dp).background(if (shutterEnabled) Color.White else Color.DarkGray, CircleShape))
            }
            val finish: @Composable () -> Unit = {
                Button(onClick = onFinish, enabled = !locked && count + pending > 0,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Slate)) { Text("Done") }
            }
            if (wide) Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(110.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                review(); shutter(); finish()
            } else Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(104.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                review(); shutter(); finish()
            }
        }
    }
}

@Composable
private fun LastPage(file: File?, count: Int, enabled: Boolean, onUndo: () -> Unit) {
    val page by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file) {
        value = null
        if (file != null) value = withContext(Dispatchers.IO) {
            runCatching {
                decodeShot(file, 180).asImageBitmap()
            }.getOrNull()
        }
    }
    Column(Modifier.width(80.dp).heightIn(min = 64.dp).clip(RoundedCornerShape(12.dp))
        .clickable(enabled = enabled, role = Role.Button, onClickLabel = "Review scanned pages and adjust edges", onClick = onUndo),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        page?.let { Image(it, "Page $count", Modifier.size(42.dp).clip(RoundedCornerShape(5.dp)), contentScale = ContentScale.Fit) }
        Text(if (count == 0) "0 pages" else "Review", color = if (enabled) Mint else Color.LightGray,
            style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ZoomControls(zoom: ZoomState, enabled: Boolean, zoomTo: (Float) -> Unit, modifier: Modifier) {
    val ratio = zoom.zoomRatio
    val label = String.format(java.util.Locale.getDefault(), "%.1f×", ratio)
    Row(modifier.clip(CircleShape).background(Color.Black.copy(alpha = .68f)),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { zoomTo(ratio / 1.3f) }, enabled = enabled && ratio > zoom.minZoomRatio,
            modifier = Modifier.semantics { contentDescription = "Zoom out" }) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }
        TextButton(onClick = { zoomTo(1f) }, enabled = enabled, modifier = Modifier.semantics {
            contentDescription = "Reset zoom"
            stateDescription = label
        }) { Text(label, color = Mint) }
        IconButton(onClick = { zoomTo(ratio * 1.3f) }, enabled = enabled && ratio < zoom.maxZoomRatio,
            modifier = Modifier.semantics { contentDescription = "Zoom in" }) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
    }
}
