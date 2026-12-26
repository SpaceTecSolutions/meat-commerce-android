package com.spacetecsolutions.meatapp.feature.catalog

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns

internal const val MAX_SOURCE_IMAGE_MB = 8
private const val MAX_SOURCE_IMAGE_BYTES = MAX_SOURCE_IMAGE_MB * 1024L * 1024L

internal fun validateSelectedImage(context: Context, uri: Uri): String? {
    return try {
        val resolver = context.contentResolver
        val type = resolver.getType(uri)
        if (type != null && !type.startsWith("image/", ignoreCase = true)) {
            return context.getString(R.string.image_selection_invalid_type)
        }
        val queriedSize = resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
        }
        val size = queriedSize ?: resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        if (size != null && size > MAX_SOURCE_IMAGE_BYTES) {
            context.getString(R.string.image_selection_too_large, MAX_SOURCE_IMAGE_MB)
        } else null
    } catch (_: Exception) {
        context.getString(R.string.image_selection_unreadable)
    }
}
