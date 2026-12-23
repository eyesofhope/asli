package `in`.asli.app.scan

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import `in`.asli.core.Barcode as Gtin
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** On-device ML Kit decoding, limited to the formats found on packs so each frame is quick. */
class BarcodeReader(private val onCode: (String) -> Unit) : ImageAnalysis.Analyzer, AutoCloseable {
    private val scanner = client()

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(proxy: ImageProxy) {
        val image = proxy.image ?: return proxy.close()
        scanner.process(InputImage.fromMediaImage(image, proxy.imageInfo.rotationDegrees))
            .addOnSuccessListener { codes -> best(codes)?.let(onCode) }
            .addOnCompleteListener { proxy.close() }
    }

    override fun close() = scanner.close()

    companion object {
        private fun client() = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(
                Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_QR_CODE, Barcode.FORMAT_DATA_MATRIX,
            ).build()
        )

        /** Packs often carry a marketing QR beside the barcode; the barcode wins. */
        private fun best(codes: List<Barcode>): String? {
            val values = codes.mapNotNull { code ->
                val raw = code.rawValue ?: return@mapNotNull null
                if (code.format == Barcode.FORMAT_UPC_E) Gtin.expandUpcE(raw) else raw
            }
            return values.firstOrNull { Gtin.parse(it) is `in`.asli.core.ScanResult.ProductCode } ?: values.firstOrNull()
        }

        suspend fun fromImage(context: Context, uri: Uri): String? {
            val image = runCatching { InputImage.fromFilePath(context, uri) }.getOrNull() ?: return null
            val scanner = client()
            return suspendCancellableCoroutine { cont ->
                scanner.process(image)
                    .addOnSuccessListener { cont.resume(best(it)) }
                    .addOnFailureListener { cont.resume(null) }
                    .addOnCompleteListener { scanner.close() }
            }
        }
    }
}
