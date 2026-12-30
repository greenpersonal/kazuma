package eu.kanade.presentation.manga.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.presentation.theme.LocalCoverCornerRadius
import eu.kanade.presentation.util.rememberResourceBitmapPainter
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.delay
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.domain.manga.model.MangaCover as CoverData

enum class MangaCover(val ratio: Float) {
    Square(1f / 1f),
    Book(2f / 3f),
    ;

    @Composable
    operator fun invoke(
        data: Any?,
        modifier: Modifier = Modifier,
        contentDescription: String = "",
        shape: Shape = RoundedCornerShape(LocalCoverCornerRadius.current),
        onClick: (() -> Unit)? = null,
    ) {
        if (data is CoverData && data.sourceId == -1L && data.mangaId == -1L) {
            Box(modifier.aspectRatio(ratio).clip(shape), contentAlignment = Alignment.Center) {
                var attempt by remember(data) { mutableIntStateOf(0) }
                key(data, attempt) {
                    var failed by remember { mutableStateOf(false) }
                    var loading by remember { mutableStateOf(true) }
                    var slow by remember { mutableStateOf(false) }
                    if (loading) {
                        LaunchedEffect(Unit) {
                            delay(600)
                            slow = true
                        }
                    }
                    AsyncImage(
                        model = data.url?.takeIf { it.isNotBlank() },
                        contentDescription = contentDescription,
                        placeholder = ColorPainter(CoverPlaceholderColor),
                        fallback = rememberResourceBitmapPainter(id = R.drawable.cover_error),
                        error = ColorPainter(CoverPlaceholderColor),
                        modifier = Modifier.matchParentSize().then(
                            if (onClick == null) Modifier else Modifier.clickable(onClick = onClick),
                        ),
                        contentScale = ContentScale.Crop,
                        onSuccess = { loading = false },
                        onError = {
                            loading = false
                            failed = true
                        },
                    )
                    if (loading && slow) CircularProgressIndicator(Modifier.size(20.dp))
                    if (failed && !data.url.isNullOrBlank()) {
                        TextButton(onClick = { attempt++ }) { Text(stringResource(MR.strings.action_retry)) }
                    }
                }
            }
            return
        }
        AsyncImage(
            model = data,
            placeholder = ColorPainter(CoverPlaceholderColor),
            error = rememberResourceBitmapPainter(id = R.drawable.cover_error),
            contentDescription = contentDescription,
            modifier = modifier
                .aspectRatio(ratio)
                .clip(shape)
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            role = Role.Button,
                            onClick = onClick,
                        )
                    } else {
                        Modifier
                    },
                ),
            contentScale = ContentScale.Crop,
        )
    }
}

private val CoverPlaceholderColor = Color(0x1F888888)
