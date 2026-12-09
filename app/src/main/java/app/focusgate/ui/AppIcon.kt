package app.focusgate.ui

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.drawable.toBitmap
import app.focusgate.data.AppCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object IconCache {
    private val cache = LruCache<String, ImageBitmap>(160)

    fun peek(pkg: String): ImageBitmap? = cache.get(pkg)

    suspend fun load(context: android.content.Context, pkg: String): ImageBitmap? {
        cache.get(pkg)?.let { return it }
        val bitmap = withContext(Dispatchers.IO) {
            AppCatalog.icon(context, pkg)?.toBitmap(144, 144)?.asImageBitmap()
        }
        if (bitmap != null) cache.put(pkg, bitmap)
        return bitmap
    }
}

/** An app's real launcher icon. Decorative: the app's name is always shown or announced next to it. */
@Composable
fun AppIcon(pkg: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val bitmap by produceState(initialValue = IconCache.peek(pkg), pkg) {
        value = IconCache.load(context, pkg)
    }
    val shape = ContinuousShape(size * 0.225f)
    val b = bitmap
    if (b != null) {
        Image(bitmap = b, contentDescription = null, modifier = modifier.size(size).clip(shape))
    } else {
        Box(modifier.size(size).clip(shape).background(Glass.Tint.copy(alpha = 0.7f)))
    }
}
