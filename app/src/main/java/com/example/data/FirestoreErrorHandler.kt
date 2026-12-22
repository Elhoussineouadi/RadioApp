package com.example.data

import android.util.Log
import com.example.BuildConfig
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    // Never log user emails, UIDs, or sensitive document identifiers in release builds.
    val safeMessage = rootError.message ?: rootError.javaClass.simpleName
    if (BuildConfig.DEBUG) {
        val redactedPath = path?.substringBeforeLast("/") ?: "unknown"
        Log.e("FirestoreError", "op=${operationType.value} path=$redactedPath error=$safeMessage")
    }
    return safeMessage
}
