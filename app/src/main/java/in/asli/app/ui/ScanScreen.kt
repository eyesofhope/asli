@file:OptIn(ExperimentalMaterial3Api::class)

package `in`.asli.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import `in`.asli.app.R
import `in`.asli.app.scan.BarcodeReader
import `in`.asli.core.Barcode
import `in`.asli.core.ScanResult
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Night = Color(0xFF0E0E0C)
private val Cream = Color(0xFFF6F3EC)

fun hasCamera(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

@Composable
fun ScanScreen(onBack: () -> Unit, onProduct: (String) -> Unit, onLabel: (String) -> Unit, onHistory: () -> Unit, onYou: () -> Unit) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(hasCamera(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torch by remember { mutableStateOf(false) }
    var typing by rememberSaveable { mutableStateOf(false) }
    var link by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var handled by remember { mutableStateOf(false) }

    fun accept(raw: String) {
        if (handled || link != null) return
        when (val result = Barcode.parse(raw)) {
            is ScanResult.ProductCode -> {
                handled = true
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onProduct(result.gtin)
            }
            is ScanResult.Link -> link = result.url
            is ScanResult.Unsupported -> notice = "That code isn't a product number. Try the striped barcode."
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val raw = BarcodeReader.fromImage(context, uri)
            if (raw == null) notice = "No barcode found in that photo." else accept(raw)
        }
    }

    // Permission can change while we're away in system settings.
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) { granted = hasCamera(context); handled = false }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) { if (!granted && !asked) permission.launch(Manifest.permission.CAMERA) }

    // This screen is always dark (camera preview), even when the phone is in light mode.
    val view = LocalView.current
    DisposableEffect(view) {
        val activity = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            val lightStatus = controller.isAppearanceLightStatusBars
            val lightNav = controller.isAppearanceLightNavigationBars
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            onDispose {
                controller.isAppearanceLightStatusBars = lightStatus
                controller.isAppearanceLightNavigationBars = lightNav
            }
        } else {
            onDispose {}
        }
    }

    Box(Modifier.fillMaxSize().background(Night)) {
        if (granted) {
            CameraPreview(onCode = ::accept, onCamera = { camera = it })
            Reticle(Modifier.align(Alignment.Center))
        } else {
            Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Camera is off", style = MaterialTheme.typography.headlineMedium, color = Cream)
                Gap(8.dp)
                Text("Asli only uses it to read barcodes and labels. Nothing is recorded.", color = Cream.copy(alpha = 0.75f), textAlign = TextAlign.Center)
                Gap(20.dp)
                Button(
                    onClick = {
                        if (asked) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                        else permission.launch(Manifest.permission.CAMERA)
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Cream, contentColor = Night),
                ) { Text(if (asked) "Open settings" else "Allow camera") }
            }
        }

        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Night.copy(alpha = 0.55f))
                .windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction(R.drawable.ic_back, "Back", tint = Cream, onClick = onBack)
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("asli", style = MaterialTheme.typography.headlineLarge, color = Cream)
                Text("Read the pack, not the ad.", style = MaterialTheme.typography.bodySmall, color = Cream.copy(alpha = 0.8f))
            }
            if (camera?.cameraInfo?.hasFlashUnit() == true) {
                IconAction(R.drawable.ic_torch, if (torch) "Turn torch off" else "Turn torch on", tint = if (torch) Color(0xFFFFD166) else Cream) {
                    torch = !torch
                    camera?.cameraControl?.enableTorch(torch)
                }
            }
            IconAction(R.drawable.ic_history, "History", tint = Cream, onClick = onHistory)
            IconAction(R.drawable.ic_person, "Your health profile", tint = Cream, onClick = onYou)
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                notice ?: if (granted) "Point at the barcode on the pack" else "Use a photo or type the number instead",
                style = MaterialTheme.typography.titleMedium, color = Cream, textAlign = TextAlign.Center,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Night.copy(alpha = 0.7f)).padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Gap(14.dp)
            Surface(color = MaterialTheme.colorScheme.background, shape = RoundedCornerShape(24.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ScanOption(R.drawable.ic_keypad, "Type number", Modifier.weight(1f)) { typing = true }
                    ScanOption(R.drawable.ic_image, "From photo", Modifier.weight(1f)) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    ScanOption(R.drawable.ic_label, "Read label", Modifier.weight(1f)) { onLabel("own${System.currentTimeMillis()}") }
                }
            }
        }
    }

    LaunchedEffect(notice) {
        if (notice != null) { kotlinx.coroutines.delay(3500); notice = null }
    }

    if (typing) TypeNumberSheet(onDismiss = { typing = false }) { typing = false; accept(it) }

    link?.let { url ->
        AlertDialog(
            onDismissRequest = { link = null },
            title = { Text("This QR is a web link") },
            text = { Text("It doesn't identify a product. Brands often use these for offers.\n\n$url") },
            confirmButton = {
                TextButton(onClick = {
                    link = null
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                }) { Text("Open link") }
            },
            dismissButton = { TextButton(onClick = { link = null }) { Text("Keep scanning") } },
        )
    }
}

@Composable
private fun ScanOption(icon: Int, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), contentDescription = null)
        Gap(4.dp)
        Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CameraPreview(onCode: (String) -> Unit, onCamera: (Camera?) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var request by remember { mutableStateOf<SurfaceRequest?>(null) }
    val current by rememberUpdatedState(onCode)

    LaunchedEffect(owner) {
        val executor = Executors.newSingleThreadExecutor()
        val reader = BarcodeReader { raw -> ContextCompat.getMainExecutor(context).execute { current(raw) } }
        var provider: ProcessCameraProvider? = null
        try {
            provider = ProcessCameraProvider.awaitInstance(context)
            val preview = Preview.Builder().build().apply { setSurfaceProvider { request = it } }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder().setResolutionStrategy(
                        ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                    ).build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .apply { setAnalyzer(executor, reader) }
            val selector = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA
            else CameraSelector.DEFAULT_FRONT_CAMERA
            provider.unbindAll()
            onCamera(provider.bindToLifecycle(owner, selector, preview, analysis))
            awaitCancellation()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("Asli", "Camera could not start", e)
        } finally {
            // CameraX requires unbinding on the main thread, even if this coroutine was cancelled elsewhere.
            withContext(Dispatchers.Main.immediate) {
                provider?.unbindAll()
                onCamera(null)
            }
            reader.close()
            executor.shutdown()
        }
    }
    request?.let { CameraXViewfinder(surfaceRequest = it, modifier = Modifier.fillMaxSize()) }
}

/** Four corner marks; the whole frame is analysed, so this only guides the hand. */
@Composable
private fun Reticle(modifier: Modifier) {
    Canvas(modifier.size(280.dp, 180.dp)) {
        val arm = 34.dp.toPx()
        val stroke = 4.dp.toPx()
        val w = size.width
        val h = size.height
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(Cream, Offset(x, y), Offset(x + dx * arm, y), stroke, StrokeCap.Round)
            drawLine(Cream, Offset(x, y), Offset(x, y + dy * arm), stroke, StrokeCap.Round)
        }
        corner(0f, 0f, 1f, 1f); corner(w, 0f, -1f, 1f); corner(0f, h, 1f, -1f); corner(w, h, -1f, -1f)
    }
}

@Composable
private fun TypeNumberSheet(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val valid = Barcode.isValidGtin(text)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).imePadding()) {
            Text("Type the barcode number", style = MaterialTheme.typography.headlineSmall)
            Gap(4.dp)
            Text("The digits printed under the stripes.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap(16.dp)
            OutlinedTextField(
                value = text,
                onValueChange = { value -> text = value.filter { it.isDigit() }.take(14) },
                singleLine = true,
                label = { Text("Barcode") },
                isError = text.length >= 13 && !valid,
                supportingText = { if (text.length >= 13 && !valid) Text("Check the digits, one looks off.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (valid) onSubmit(text) }),
                modifier = Modifier.fillMaxWidth(),
            )
            Gap(12.dp)
            Button(onClick = { onSubmit(text) }, enabled = valid, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Look up") }
        }
    }
}
