package `in`.asli.app.scan

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import `in`.asli.core.LabelParser
import `in`.asli.core.OcrLine
import `in`.asli.core.ParsedLabel
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

object LabelReader {
    /** Returns null if the photo could not be read at all. */
    suspend fun read(context: Context, uri: Uri): ParsedLabel? {
        val image = runCatching { InputImage.fromFilePath(context, uri) }.getOrNull() ?: return null
        val recogniser = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return suspendCancellableCoroutine { cont ->
            recogniser.process(image)
                .addOnSuccessListener { text ->
                    val lines = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                        line.boundingBox?.let { OcrLine(line.text, it.left, it.top, it.bottom) }
                    }
                    cont.resume(LabelParser.parse(lines, text.text))
                }
                .addOnFailureListener { cont.resume(null) }
                .addOnCompleteListener { recogniser.close() }
        }
    }
}
