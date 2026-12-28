package com.example.xgglassapp.logic

import android.content.Context
import java.io.File

object TestPhotoStore {
    private const val FILE_NAME = "test_photo.jpg"

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun setBytes(bytes: ByteArray) {
        val ctx = appContext ?: return
        runCatching {
            File(ctx.filesDir, FILE_NAME).writeBytes(bytes)
        }
    }

    fun clear() {
        val ctx = appContext ?: return
        runCatching {
            val file = File(ctx.filesDir, FILE_NAME)
            if (file.exists()) file.delete()
        }
    }

    fun hasPhoto(): Boolean {
        val ctx = appContext ?: return false
        return runCatching {
            val file = File(ctx.filesDir, FILE_NAME)
            file.exists() && file.length() > 0L
        }.getOrDefault(false)
    }

    fun loadBytesOrNull(): ByteArray? {
        val ctx = appContext ?: return null
        return runCatching {
            val file = File(ctx.filesDir, FILE_NAME)
            if (file.exists() && file.length() > 0L) file.readBytes() else null
        }.getOrNull()
    }
}
