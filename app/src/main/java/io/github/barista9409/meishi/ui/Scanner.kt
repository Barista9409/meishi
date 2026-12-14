package io.github.barista9409.meishi.ui

import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

/** 名刺の撮影。枠の検出・切り抜き・傾き補正は端末の Google Play 開発者サービスの機能で行う（画像は外に送らない） */
class CardScanner(val scan: () -> Unit, val pickFromGallery: () -> Unit)

@Composable
fun rememberCardScanner(pageLimit: Int, onCancel: () -> Unit = {}, onResult: (List<Uri>) -> Unit): CardScanner {
    val context = LocalContext.current
    val gallery = if (pageLimit == 1) {
        val l = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) onResult(listOf(uri)) }
        ({ l.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
    } else {
        val l = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris -> if (uris.isNotEmpty()) onResult(uris) }
        ({ l.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
    }
    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val result = GmsDocumentScanningResult.fromActivityResultIntent(r.data)
            val uris = result?.pages?.map { it.imageUri }.orEmpty()
            if (uris.isNotEmpty()) onResult(uris) else onCancel()
        } else onCancel()
    }
    return remember(pageLimit) {
        CardScanner(
            scan = {
                val activity = context as Activity
                val options = GmsDocumentScannerOptions.Builder()
                    .setGalleryImportAllowed(true)
                    .setPageLimit(pageLimit)
                    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                    .build()
                GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
                    .addOnSuccessListener { scanLauncher.launch(IntentSenderRequest.Builder(it).build()) }
                    .addOnFailureListener {
                        Toast.makeText(context, "カメラでの読み取りを使えないため、写真から選びます", Toast.LENGTH_LONG).show()
                        gallery()
                    }
            },
            pickFromGallery = gallery,
        )
    }
}
