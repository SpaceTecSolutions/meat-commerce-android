package com.spacetecsolutions.meatapp.core.data.firebase.image

import android.net.Uri
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

internal class FirebaseImageUploader @Inject constructor(
    private val storage: FirebaseStorage,
    private val processor: FirebaseImageProcessor,
    private val auth: FirebaseAuth,
) {
    suspend fun upload(localUri: String, storagePath: String, kind: ImageUploadKind) {
        var task: com.google.firebase.storage.UploadTask? = null
        var processed: ProcessedImage? = null
        val uid = auth.currentUser?.uid
        val bucket = storage.reference.bucket
        try {
            processed = processor.process(localUri, kind)
            val contentType = JPEG_CONTENT_TYPE
            Log.i(TAG, "Storage upload started uid=$uid projectId=${storage.app.options.projectId} " +
                "bucket=$bucket path=$storagePath sizeBytes=${processed.file.length()} contentType=$contentType")
            val destination = storage.reference.child(storagePath)
            val fileUri = Uri.fromFile(processed.file)
            val metadata = StorageMetadata.Builder().setContentType(contentType).build()
            task = destination.putFile(fileUri, metadata)
            try {
                task.await()
            } catch (firstError: StorageException) {
                val currentUser = auth.currentUser
                if (firstError.errorCode != StorageException.ERROR_NOT_AUTHORIZED || currentUser == null) {
                    throw firstError
                }
                Log.w(TAG, "Storage denied the first upload attempt; refreshing the user's ID token once")
                currentUser.getIdToken(true).await()
                task = destination.putFile(fileUri, metadata)
                task.await()
            }
            Log.i(TAG, "Storage upload succeeded bucket=$bucket path=$storagePath")
        } catch (cancelled: CancellationException) {
            task?.cancel()
            throw cancelled
        } catch (error: StorageException) {
            Log.e(TAG, "Storage upload failed uid=$uid bucket=$bucket path=$storagePath " +
                "sizeBytes=${processed?.file?.length()} contentType=$JPEG_CONTENT_TYPE " +
                "storageErrorCode=${error.errorCode} httpResultCode=${error.httpResultCode} " +
                "message=${error.message}", error)
            throw error
        } catch (error: Exception) {
            Log.e(TAG, "Image upload failed before Storage completion uid=$uid bucket=$bucket " +
                "path=$storagePath error=${error.javaClass.simpleName}:${error.message}", error)
            throw error
        } finally {
            processed?.file?.delete()
        }
    }

    private companion object {
        const val TAG = "FirebaseImageUpload"
        const val JPEG_CONTENT_TYPE = "image/jpeg"
    }
}
