package app.pdfaudio.util

import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Await a Play services Task without pulling in kotlinx-coroutines-play-services. */
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}

/** Await a Guava ListenableFuture (ML Kit GenAI) without extra dependencies. */
suspend fun <T> com.google.common.util.concurrent.ListenableFuture<T>.awaitFuture(): T = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel(true) }
    addListener({
        try {
            cont.resume(get())
        } catch (e: java.util.concurrent.ExecutionException) {
            cont.resumeWithException(e.cause ?: e)
        } catch (e: Exception) {
            cont.resumeWithException(e)
        }
    }, Runnable::run)
}
