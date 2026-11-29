package com.custom.parentguard

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Environment
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

enum class CleanMediaCategory {
    LARGE_VIDEO,
    SCREENSHOT,
    DUPLICATE
}

data class DuplicateFileGroup(
    val sha256: String,
    val sizeBytes: Long,
    val keeper: CleanMediaItem,
    val duplicates: List<CleanMediaItem>
)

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
    const val DUPLICATE_MIN_BYTES = 5L * 1024L * 1024L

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


    /** 纯函数：对同体积文件按内容哈希分组，每组保留最新修改的一份，其余作为可删重复副本 */
    fun groupDuplicatesByHash(
        items: List<CleanMediaItem>,
        hashProvider: (CleanMediaItem) -> String?
    ): List<DuplicateFileGroup> {
        val bySize = items.groupBy { it.sizeBytes }.filterValues { it.size >= 2 }
        val groups = mutableListOf<DuplicateFileGroup>()
        for ((size, sameSizeList) in bySize) {
            val byHash = LinkedHashMap<String, MutableList<CleanMediaItem>>()
            for (item in sameSizeList) {
                val h = hashProvider(item)?.takeIf { it.isNotBlank() } ?: continue
                byHash.getOrPut(h) { mutableListOf() }.add(item)
            }
            for ((hash, list) in byHash) {
                if (list.size >= 2) {
                    val sorted = list.sortedByDescending { it.lastModifiedMs }
                    groups.add(
                        DuplicateFileGroup(
                            sha256 = hash,
                            sizeBytes = size,
                            keeper = sorted.first(),
                            duplicates = sorted.drop(1)
                        )
                    )
                }
            }
        }
        return groups.sortedByDescending { it.sizeBytes * it.duplicates.size }
    }

    private fun computeSha256(file: File): String? {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(64 * 1024)
            FileInputStream(file).use { fis ->
                while (true) {
                    val n = fis.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun scanDuplicateLargeFiles(): List<DuplicateFileGroup> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, CleanMediaItem>()
        try {
            val root = Environment.getExternalStorageDirectory()
            if (!root.exists() || !root.canRead()) return@withContext emptyList()
            for ((rel, hint) in VIDEO_DIRS) {
                val dir = File(root, rel)
                if (dir.exists() && dir.isDirectory && dir.canRead()) {
                    walkFiles(dir, depth = 0, maxDepth = 2) { f ->
                        val size = f.length().coerceAtLeast(0L)
                        if (isLargeVideoCandidate(f.name, size, minBytes = DUPLICATE_MIN_BYTES)) {
                            found.putIfAbsent(
                                normalizePathKey(f),
                                CleanMediaItem(
                                    absolutePath = f.absolutePath,
                                    fileName = f.name,
                                    folderHint = hint,
                                    sizeBytes = size,
                                    lastModifiedMs = f.lastModified(),
                                    category = CleanMediaCategory.DUPLICATE
                                )
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        groupDuplicatesByHash(found.values.toList()) { item ->
            computeSha256(File(item.absolutePath))
        }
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
            val mime = if (item.category == CleanMediaCategory.SCREENSHOT) "image/*" else "video/*"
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
