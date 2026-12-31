package com.xgglass.core.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import java.io.Closeable
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Short-lived shared JPEG decode cache for an obstacle frame.
 *
 * Detector, monocular depth and preview all consume the same compressed frame bytes during one
 * loop iteration. Decoding and EXIF-rotating the JPEG once and leasing the upright bitmap to
 * those consumers removes repeated full-frame decodes without letting any consumer recycle a
 * bitmap another consumer still holds.
 *
 * Keys are based on the byte-array identity plus size/edge bytes (the same array instance flows
 * through the obstacle loop), so the lookup stays O(1) instead of hashing the whole JPEG.
 */
object AndroidFrameDecodeCache {
    const val DEFAULT_MAX_DIM = 640
    private const val MAX_ENTRIES = 2
    private const val TTL_MS = 4_000L

    internal data class FrameKey(
        val identity: Int,
        val size: Int,
        val head: Int,
        val tail: Int,
    )

    internal class Entry(
        val key: FrameKey,
        val bitmap: Bitmap,
        var refs: Int,
        var lastUsedMs: Long,
        var evicted: Boolean = false,
    )

    class Lease internal constructor(
        val bitmap: Bitmap,
        internal val entry: Entry,
    ) : Closeable {
        private val closed = AtomicBoolean(false)

        override fun close() {
            if (closed.compareAndSet(false, true)) {
                release(entry)
            }
        }
    }

    private val lock = Any()
    private val entries = ArrayDeque<Entry>()

    /**
     * Returns a lease on the upright decoded frame, decoding it at [maxDim] on a cache miss.
     * Callers must close the lease; they must not recycle [Lease.bitmap] themselves.
     */
    fun acquire(jpegBytes: ByteArray, maxDim: Int = DEFAULT_MAX_DIM): Lease? {
        if (jpegBytes.isEmpty()) return null
        val key = keyFor(jpegBytes)
        val now = System.currentTimeMillis()
        synchronized(lock) {
            pruneExpiredLocked(now)
            val hit = entries.firstOrNull { it.key == key && !it.evicted && !it.bitmap.isRecycled }
            if (hit != null) {
                hit.refs += 1
                hit.lastUsedMs = now
                return Lease(hit.bitmap, hit)
            }
        }

        val decoded = decodeUpright(jpegBytes, maxDim) ?: return null
        synchronized(lock) {
            val existing = entries.firstOrNull { it.key == key && !it.evicted && !it.bitmap.isRecycled }
            if (existing != null) {
                existing.refs += 1
                existing.lastUsedMs = now
                if (decoded !== existing.bitmap) runCatching { decoded.recycle() }
                return Lease(existing.bitmap, existing)
            }
            val entry = Entry(key, decoded, refs = 1, lastUsedMs = now)
            entries.addFirst(entry)
            while (entries.size > MAX_ENTRIES) {
                evictLocked(entries.removeLast())
            }
            return Lease(decoded, entry)
        }
    }

    /** Returns a lease only if this exact frame is already cached (no decode on miss). */
    fun acquireIfPresent(jpegBytes: ByteArray): Lease? {
        if (jpegBytes.isEmpty()) return null
        val key = keyFor(jpegBytes)
        val now = System.currentTimeMillis()
        synchronized(lock) {
            pruneExpiredLocked(now)
            val hit = entries.firstOrNull { it.key == key && !it.evicted && !it.bitmap.isRecycled }
                ?: return null
            hit.refs += 1
            hit.lastUsedMs = now
            return Lease(hit.bitmap, hit)
        }
    }

    /**
     * Returns an independent bitmap copy for callers that own/recycle their bitmap (preview
     * rendering). Returns null when the frame is not already cached so the caller can fall back
     * to a normal sampled decode without polluting the cache.
     */
    fun copyIfPresent(
        jpegBytes: ByteArray,
        maxDim: Int,
        mutable: Boolean = false,
    ): Bitmap? {
        val lease = acquireIfPresent(jpegBytes) ?: return null
        return try {
            val src = lease.bitmap
            if (src.isRecycled) return null
            val longest = maxOf(src.width, src.height)
            if (longest > maxDim && maxDim > 0) {
                val ratio = maxDim.toFloat() / longest.toFloat()
                val outW = (src.width * ratio).toInt().coerceAtLeast(1)
                val outH = (src.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(src, outW, outH, true)
            } else {
                src.copy(Bitmap.Config.ARGB_8888, mutable)
            }
        } finally {
            lease.close()
        }
    }

    fun clear() {
        synchronized(lock) {
            while (entries.isNotEmpty()) {
                evictLocked(entries.removeLast())
            }
        }
    }

    private fun keyFor(bytes: ByteArray): FrameKey {
        val n = bytes.size
        var head = 0
        var tail = 0
        val edge = minOf(n, 8)
        for (i in 0 until edge) {
            head = head * 31 + bytes[i]
            tail = tail * 31 + bytes[n - 1 - i]
        }
        return FrameKey(
            identity = System.identityHashCode(bytes),
            size = n,
            head = head,
            tail = tail,
        )
    }

    private fun pruneExpiredLocked(nowMs: Long) {
        val iter = entries.iterator()
        val expired = ArrayList<Entry>()
        while (iter.hasNext()) {
            val e = iter.next()
            if (nowMs - e.lastUsedMs > TTL_MS || e.bitmap.isRecycled) {
                iter.remove()
                expired.add(e)
            }
        }
        for (e in expired) evictLocked(e)
    }

    private fun release(entry: Entry) {
        synchronized(lock) {
            entry.refs = (entry.refs - 1).coerceAtLeast(0)
            if (entry.evicted && entry.refs == 0) {
                entries.remove(entry)
                runCatching { entry.bitmap.recycle() }
            }
        }
    }

    private fun evictLocked(entry: Entry) {
        entry.evicted = true
        if (entry.refs <= 0) {
            runCatching { entry.bitmap.recycle() }
        }
    }

    private fun decodeUpright(jpegBytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        if (maxDim > 0) {
            while (bounds.outWidth / (sample * 2) >= maxDim &&
                bounds.outHeight / (sample * 2) >= maxDim
            ) {
                sample *= 2
            }
        }
        val decoded = BitmapFactory.decodeByteArray(
            jpegBytes,
            0,
            jpegBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        val rotationDeg = AndroidImageProcessor.readExifRotationDegrees(jpegBytes)
        if (rotationDeg == 0) return decoded
        val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) runCatching { decoded.recycle() }
        return rotated
    }
}
