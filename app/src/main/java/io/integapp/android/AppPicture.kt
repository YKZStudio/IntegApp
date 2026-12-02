package io.integapp.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun AppPicture(store: IntegStore, app: MiniApp, picture: NativeWidget.Picture) {
    val decoded by produceState<PictureResult?>(null, app.instance, picture.path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val file = store.dataFile(app, picture.path) ?: return@runCatching null
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, options)
                if (options.outWidth <= 0 || options.outHeight <= 0) return@runCatching null
                val maxSize = maxOf(options.outWidth, options.outHeight)
                options.inJustDecodeBounds = false
                options.inSampleSize = 1
                while (maxSize / options.inSampleSize > 1024) options.inSampleSize *= 2
                BitmapFactory.decodeFile(file.path, options)
            }.getOrNull().let(::PictureResult)
        }
    }
    val pictureResult = decoded
    if (pictureResult == null) {
        Spacer(Modifier.height(56.dp))
    } else {
        val bitmap = pictureResult.bitmap
        if (bitmap == null) Text(stringResource(R.string.picture_unavailable, picture.label))
        else Image(bitmap.asImageBitmap(), picture.label, Modifier.fillMaxWidth().heightIn(max = 420.dp))
    }
}

private data class PictureResult(val bitmap: Bitmap?)
