package com.spacetecsolutions.meatapp.core.data.firebase.image

import com.google.firebase.storage.StorageException
import com.spacetecsolutions.meatapp.core.common.result.AppError

internal fun Throwable.toImageUploadError(): AppError? {
    val storageError = this as? StorageException ?: return null
    return when (storageError.errorCode) {
        StorageException.ERROR_NOT_AUTHENTICATED -> AppError.Unauthorized
        StorageException.ERROR_NOT_AUTHORIZED -> AppError.Forbidden
        StorageException.ERROR_RETRY_LIMIT_EXCEEDED -> AppError.Timeout
        else -> null
    }
}
