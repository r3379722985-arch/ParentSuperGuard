package com.custom.parentguard

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Environment
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class CleanMediaCategory {
    LARGE_VIDEO,
    SCREENSHOT
}

data class CleanMediaItem(
    val absolutePath: String,
    val fileName: String,
    val folderHint: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val category: CleanMediaCategory
)

object LargeMediaCleaner {

    const val LARGE_VIDEO_MIN_BYTES = 50L * 1024L * 1024L

    private val VIDEO_EXTENSIONS = setOf("mp4", "mov", "mkv", "avi", "3gp", "webm", "flv")
    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")

    private val VIDEO_DIRS = listOf(
        "DCIM/Camera" to "相机录像",
        "Movies" to "影片目录",
        "Download" to "系统下载",
        "Download/WeiXin" to "微信下载",
        "Download/Weixin" to "微信下载",
        "Pictures/WeiXin" to "微信保存",
        "Pictures/Weixin" to "微信保存"
    )

    private val SCREENSHOT_DIRS = listOf(
        "Pictures/Screenshots" to "系统截屏",
        "DCIM/Screenshots" to "相册截屏"
    )

    fun normalizePathKey(path: String): String = path.trim().lowercase()

    private fun normalizePathKey(file: File): String {
        val raw = try { file.canonicalPath } catch (_: Exception) { file.absolutePath }
        return normalizePathKey(raw)
    }

    fun isLargeVideoCandidate(
        fileName: String,
        sizeBytes: Long,
        minBytes: Long = LARGE_VIDEO_MIN_BYTES
    ): Boolean {
        if (sizeBytes < minBytes) return false
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in VIDEO_EXTENSIONS
    }

    fun isScreenshotImage(fileName: String): Boolean {
        val trimmed = fileName.trim()
        if (trimmed.startsWith(".")) return false
        val ext = trimmed.substringAfterLast('.', "").lowercase()
        return ext in IMAGE_EXTENSIONS
    }

    suspend fun scanLargeVideos(): List<CleanMediaItem> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, CleanMediaItem>()
        try {
            val root = Environment.getExternalStorageDirectory()
            if (!root.exists() || !root.canRead()) return@withContext emptyList()
            for ((rel, hint) in VIDEO_DIRS) {
                val dir = File(root, rel)
                if (dir.exists() && dir.isDirectory && dir.canRead()) {
                    walkFiles(dir, depth = 0, maxDepth = 2) { f ->
                        val size = f.length().coerceAtLeast(0L)
                        if (isLargeVideoCandidate(f.name, size)) {
                            found.putIfAbsent(
                                normalizePathKey(f),
                                CleanMediaItem(
                                    absolutePath = f.absolutePath,
                                    fileName = f.name,
                                    folderHint = hint,
                                    sizeBytes = size,
                                    lastModifiedMs = f.lastModified(),
                                    category = CleanMediaCategory.LARGE_VIDEO
                                )
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        found.values.sortedByDescending { it.lastModifiedMs }
    }

    suspend fun scanScreenshots(): List<CleanMediaItem> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, CleanMediaItem>()
        try {
            val root = Environment.getExternalStorageDirectory()
            if (!root.exists() || !root.canRead()) return@withContext emptyList()
            for ((rel, hint) in SCREENSHOT_DIRS) {
                val dir = File(root, rel)
                if (dir.exists() && dir.isDirectory && dir.canRead()) {
                    walkFiles(dir, depth = 0, maxDepth = 1) { f ->
                        if (isScreenshotImage(f.name)) {
                            val size = f.length().coerceAtLeast(0L)
                            found.putIfAbsent(
                                normalizePathKey(f),
                                CleanMediaItem(
                                    absolutePath = f.absolutePath,
                                    fileName = f.name,
                                    folderHint = hint,
                                    sizeBytes = size,
                                    lastModifiedMs = f.lastModified(),
                                    category = CleanMediaCategory.SCREENSHOT
                                )
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        found.values.sortedByDescending { it.lastModifiedMs }
    }

    /** P3-1 纯函数：校验目标文件规范路径是否严格落在允许清理的白名单目录内（防止路径前缀碰撞如 Download vs Download2） */
    fun isPathWithinAllowedDirs(canonicalFilePath: String, allowedDirCanonicalPaths: List<String>): Boolean {
        val normFile = normalizePathKey(canonicalFilePath).replace('\\', '/')
        if (normFile.isEmpty()) return false
        return allowedDirCanonicalPaths.any { dir ->
            val normDir = normalizePathKey(dir).replace('\\', '/').trimEnd('/')
            normDir.isNotEmpty() && normFile.startsWith("$normDir/")
        }
    }

    private fun resolveCanonicalDirs(relList: List<Pair<String, String>>): List<String> {
        val root = try { Environment.getExternalStorageDirectory() } catch (_: Exception) { return emptyList() }
        return relList.mapNotNull { (rel, _) ->
            try { File(root, rel).canonicalPath } catch (_: Exception) { null }
        }
    }

    suspend fun deleteSelectedMedia(context: Context, paths: Set<String>): Pair<Int, Long> = withContext(Dispatchers.IO) {
        var deletedCount = 0
        var freedBytes = 0L
        val deletedPaths = mutableListOf<String>()
        val allowedVideoDirs = resolveCanonicalDirs(VIDEO_DIRS)
        val allowedShotDirs = resolveCanonicalDirs(SCREENSHOT_DIRS)
        for (p in paths) {
            try {
                val f = File(p)
                if (f.exists() && f.isFile) {
                    val canon = try { f.canonicalPath } catch (_: Exception) { continue }
                    val isSafeShot = isScreenshotImage(f.name) && isPathWithinAllowedDirs(canon, allowedShotDirs)
                    val isSafeVideo = isLargeVideoCandidate(f.name, f.length(), minBytes = 1L) &&
                        isPathWithinAllowedDirs(canon, allowedVideoDirs)
                    if (isSafeShot || isSafeVideo) {
                        val size = f.length().coerceAtLeast(0L)
                        if (f.delete()) {
                            deletedCount++
                            freedBytes += size
                            deletedPaths.add(f.absolutePath)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        if (deletedPaths.isNotEmpty()) {
            try {
                MediaScannerConnection.scanFile(
                    context.applicationContext ?: context,
                    deletedPaths.toTypedArray(),
                    null,
                    null
                )
            } catch (_: Exception) {
            }
        }
        Pair(deletedCount, freedBytes)
    }

    fun openPreviewSafely(context: Context, item: CleanMediaItem): Boolean {
        return try {
            val f = File(item.absolutePath)
            if (!f.exists()) return false
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            val mime = if (item.category == CleanMediaCategory.LARGE_VIDEO) "video/*" else "image/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun walkFiles(dir: File, depth: Int, maxDepth: Int, onFile: (File) -> Unit) {
        if (depth > maxDepth) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isFile) {
                onFile(child)
            } else if (child.isDirectory && depth < maxDepth && !child.name.startsWith(".")) {
                walkFiles(child, depth + 1, maxDepth, onFile)
            }
        }
    }
}
