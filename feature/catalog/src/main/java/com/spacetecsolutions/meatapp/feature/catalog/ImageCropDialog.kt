package com.spacetecsolutions.meatapp.feature.catalog

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spacetecsolutions.meatapp.core.designsystem.component.AppBackTopBar
import com.spacetecsolutions.meatapp.core.designsystem.theme.*
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

@Composable
internal fun ImageCropDialog(
    source: Uri,
    circular: Boolean,
    onDismiss: () -> Unit,
    onCropped: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cropState by produceState<CropBitmapState>(CropBitmapState.Loading, source) {
        value = try {
            loadCropBitmap(context, source)?.let { CropBitmapState.Ready(it) } ?: CropBitmapState.Failed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: OutOfMemoryError) {
            Log.e(CROP_LOG_TAG, "Not enough memory to preview selected image")
            CropBitmapState.Failed
        } catch (error: Exception) {
            Log.e(CROP_LOG_TAG, "Could not preview selected image (${error.javaClass.simpleName})")
            CropBitmapState.Failed
        }
    }
    DisposableEffect(cropState) {
        val loadedBitmap = (cropState as? CropBitmapState.Ready)?.bitmap
        onDispose { loadedBitmap?.let { if (!it.isRecycled) it.recycle() } }
    }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember(source) { mutableStateOf(false) }
    val image = (cropState as? CropBitmapState.Ready)?.bitmap

    Dialog(onDismissRequest = { if (!saving) onDismiss() }, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        Scaffold(
            topBar = {
                AppBackTopBar(
                    androidx.compose.ui.res.stringResource(
                        if (circular) com.spacetecsolutions.meatapp.feature.catalog.R.string.image_crop_category_title
                        else com.spacetecsolutions.meatapp.feature.catalog.R.string.image_crop_product_title,
                    ),
                    onDismiss,
                )
            },
            bottomBar = { Surface(shadowElevation = 6.dp) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(AppSpacing.small),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    TextButton(onDismiss, Modifier.weight(1f), enabled = !saving) {
                        Text(androidx.compose.ui.res.stringResource(com.spacetecsolutions.meatapp.feature.catalog.R.string.ui_cancel_77dfd21))
                    }
                    TextButton(
                        onClick = {
                            val bitmap = image ?: return@TextButton
                            saving = true
                            saveError = false
                            scope.launch {
                                val croppedUri = try {
                                    saveCrop(context, bitmap, viewport, zoom, offset)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: OutOfMemoryError) {
                                    Log.e(CROP_LOG_TAG, "Not enough memory to save cropped image")
                                    null
                                } catch (error: Exception) {
                                    Log.e(CROP_LOG_TAG, "Could not save cropped image (${error.javaClass.simpleName})")
                                    null
                                } finally {
                                    saving = false
                                }
                                if (croppedUri == null) saveError = true else onCropped(croppedUri)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = image != null && viewport.width > 0 && !saving,
                    ) {
                        if (saving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Text(androidx.compose.ui.res.stringResource(com.spacetecsolutions.meatapp.feature.catalog.R.string.ui_use_photo_47e9d5b))
                    }
                }
            } },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(AppSpacing.medium),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(androidx.compose.ui.res.stringResource(com.spacetecsolutions.meatapp.feature.catalog.R.string.ui_drag_to_reposition_pinch_to_80644f5),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (cropState is CropBitmapState.Failed) {
                    Spacer(Modifier.height(AppSpacing.small))
                    Text(androidx.compose.ui.res.stringResource(com.spacetecsolutions.meatapp.feature.catalog.R.string.image_crop_preview_failed),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (saveError) {
                    Spacer(Modifier.height(AppSpacing.small))
                    Text(androidx.compose.ui.res.stringResource(com.spacetecsolutions.meatapp.feature.catalog.R.string.image_crop_save_failed),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(AppSpacing.medium))
                val shape = if (circular) CircleShape else RoundedCornerShape(20.dp)
                Box(
                    Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(1f).clip(shape)
                        .border(2.dp, MaterialTheme.colorScheme.primary, shape)
                        .onSizeChanged { viewport = it }
                        .pointerInput(cropState, viewport) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val current = image ?: return@detectTransformGestures
                                val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                                val bounds = panBounds(current, viewport, nextZoom)
                                zoom = nextZoom
                                offset = Offset(
                                    (offset.x + pan.x).coerceIn(-bounds.x, bounds.x),
                                    (offset.y + pan.y).coerceIn(-bounds.y, bounds.y),
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    when (val state = cropState) {
                        is CropBitmapState.Ready -> Image(
                            state.bitmap.asImageBitmap(), null,
                            Modifier.fillMaxSize().graphicsLayer {
                                scaleX = zoom; scaleY = zoom
                                translationX = offset.x; translationY = offset.y
                            },
                            contentScale = ContentScale.Crop,
                        )
                        CropBitmapState.Loading -> CircularProgressIndicator()
                        CropBitmapState.Failed -> Text(
                            androidx.compose.ui.res.stringResource(com.spacetecsolutions.meatapp.feature.catalog.R.string.image_crop_preview_failed),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

private sealed interface CropBitmapState {
    data object Loading : CropBitmapState
    data object Failed : CropBitmapState
    data class Ready(val bitmap: Bitmap) : CropBitmapState
}

private const val CROP_LOG_TAG = "ImageCrop"

private suspend fun loadCropBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val edge = max(info.size.width, info.size.height)
            if (edge > MAX_CROP_IMAGE_EDGE) {
                val scale = MAX_CROP_IMAGE_EDGE.toFloat() / edge
                decoder.setTargetSize(
                    (info.size.width * scale).toInt().coerceAtLeast(1),
                    (info.size.height * scale).toInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > MAX_CROP_IMAGE_EDGE && sample <= Int.MAX_VALUE / 2) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }
}

private const val MAX_CROP_IMAGE_EDGE = 2048

private fun panBounds(bitmap: Bitmap, viewport: IntSize, zoom: Float): Offset {
    if (viewport.width == 0) return Offset.Zero
    val base = max(viewport.width / bitmap.width.toFloat(), viewport.height / bitmap.height.toFloat())
    return Offset(
        ((bitmap.width * base * zoom - viewport.width) / 2f).coerceAtLeast(0f),
        ((bitmap.height * base * zoom - viewport.height) / 2f).coerceAtLeast(0f),
    )
}

private suspend fun saveCrop(
    context: Context, bitmap: Bitmap, viewport: IntSize, zoom: Float, offset: Offset,
): String = withContext(Dispatchers.IO) {
    val base = max(viewport.width / bitmap.width.toFloat(), viewport.height / bitmap.height.toFloat())
    val scale = base * zoom
    val cropSize = (viewport.width / scale).toInt().coerceIn(1, minOf(bitmap.width, bitmap.height))
    val originX = (viewport.width - bitmap.width * scale) / 2f + offset.x
    val originY = (viewport.height - bitmap.height * scale) / 2f + offset.y
    val left = (-originX / scale).toInt().coerceIn(0, bitmap.width - cropSize)
    val top = (-originY / scale).toInt().coerceIn(0, bitmap.height - cropSize)
    var cropped: Bitmap? = null
    var file: File? = null
    var completed = false
    try {
        cropped = Bitmap.createBitmap(bitmap, left, top, cropSize, cropSize)
        val directory = File(context.cacheDir, "cropped_images").apply { mkdirs() }
        if (!directory.isDirectory) throw IOException("Crop cache directory is unavailable")
        file = File(directory, "${UUID.randomUUID()}.png")
        file.outputStream().buffered().use { stream ->
            if (!cropped.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                throw IOException("Cropped image could not be encoded")
            }
        }
        completed = true
        Uri.fromFile(file).toString()
    } finally {
        cropped?.let { if (!it.isRecycled) it.recycle() }
        if (!completed) file?.delete()
    }
}
