package com.larkpdf.app.data

import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Tunggu Task Play Services / ML Kit tanpa pustaka tambahan. */
internal suspend fun <T> Task<T>.tunggu(): T = suspendCancellableCoroutine { k ->
    addOnSuccessListener { k.resume(it) }
    addOnFailureListener { k.resumeWithException(it) }
    addOnCanceledListener { k.cancel() }
}
