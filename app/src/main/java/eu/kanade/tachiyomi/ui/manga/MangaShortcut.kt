package eu.kanade.tachiyomi.ui.manga

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.media.ThumbnailUtils
import androidx.core.graphics.drawable.toBitmap
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.core.common.Constants
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR

internal suspend fun Context.pinMangaShortcut(manga: Manga) {
    val manager = getSystemService(ShortcutManager::class.java)
    if (manager == null || !manager.isRequestPinShortcutSupported) {
        toast(MR.strings.shortcut_unsupported)
        return
    }

    val icon = withContext(Dispatchers.IO) {
        val size = minOf(manager.iconMaxWidth, manager.iconMaxHeight).coerceIn(1, 384)
        val request = ImageRequest.Builder(this@pinMangaShortcut)
            .data(manga.asMangaCover())
            .size(size, size)
            .allowHardware(false)
            .networkCachePolicy(CachePolicy.DISABLED)
            .build()
        val image = (imageLoader.execute(request) as? SuccessResult)?.image
        if (image == null) {
            Icon.createWithResource(this@pinMangaShortcut, R.mipmap.ic_launcher)
        } else {
            val cover = image.asDrawable(resources).toBitmap()
            Icon.createWithBitmap(ThumbnailUtils.extractThumbnail(cover, size, size))
        }
    }
    val shortcut = ShortcutInfo.Builder(this, "manga-${manga.id}")
        .setShortLabel(manga.title.ifBlank { applicationInfo.loadLabel(packageManager).toString() })
        .setIcon(icon)
        .setIntent(
            Intent(this, MainActivity::class.java)
                .setAction(Constants.SHORTCUT_MANGA)
                .putExtra(Constants.MANGA_EXTRA, manga.id),
        )
        .build()
    if (!manager.requestPinShortcut(shortcut, null)) {
        toast(MR.strings.shortcut_unsupported)
    }
}
