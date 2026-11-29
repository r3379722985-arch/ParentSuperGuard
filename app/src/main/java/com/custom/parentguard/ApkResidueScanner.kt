package com.custom.parentguard

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ApkResidueItem(
    val absolutePath: String,
    val fileName: String,
    val folderHint: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long
)

object ApkResidueScanner {

    private val SCAN_DIRS = listOf(
        "Download" to "系统下载",
        "Download/WeiXin" to "微信下载",
        "Download/Weixin" to "微信下载",
        "tencent/MicroMsg/Download" to "微信旧版下载",
        "QQBrowser" to "QQ浏览器下载",
        "UCDownloads" to "UC浏览器下载",
        "Quark/Download" to "夸克下载",
        "Android/data/com.tencent.mm/MicroMsg/Download" to "微信文件下载"
    )

    fun normalizePathKey(path: String): String = path.trim().lowercase()

    private fun normalizePathKey(file: File): String {
        val raw = try { file.canonicalPath } catch (_: Exception) { file.absolutePath }
        return normalizePathKey(raw)
    }

    fun isSafeRemovableApkFileName(fileName: String): Boolean {
        val trimmed = fileName.trim()
        if (trimmed.length <= 4) return false
        return trimmed.lowercase().endsWith(".apk")
    }

    suspend fun scanResidueApks(): List<ApkResidueItem> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, ApkResidueItem>()
        try {
            val root = Environment.getExternalStorageDirectory()
            if (!root.exists() || !root.canRead()) return@withContext emptyList()
            for ((rel, hint) in SCAN_DIRS) {
                val dir = File(root, rel)
                if (dir.exists() && dir.isDirectory && dir.canRead()) {
                    walkApkFiles(dir, hint, depth = 0, maxDepth = 3, out = found)
                }
            }
        } catch (_: Exception) {
        }
        found.values.sortedByDescending { it.lastModifiedMs }
    }

    private fun resolveAllowedApkCanonicalDirs(): List<String> {
        val root = try { Environment.getExternalStorageDirectory() } catch (_: Exception) { return emptyList() }
        return SCAN_DIRS.mapNotNull { (rel, _) ->
            try { File(root, rel).canonicalPath } catch (_: Exception) { null }
        }
    }

    suspend fun deleteSelectedApks(context: Context, paths: Set<String>): Pair<Int, Long> = withContext(Dispatchers.IO) {
        var deletedCount = 0
        var freedBytes = 0L
        val deletedPaths = mutableListOf<String>()
        val allowedDirs = resolveAllowedApkCanonicalDirs()
        for (p in paths) {
            try {
                val f = File(p)
                if (f.exists() && f.isFile && isSafeRemovableApkFileName(f.name)) {
                    val canon = try { f.canonicalPath } catch (_: Exception) { continue }
                    if (!LargeMediaCleaner.isPathWithinAllowedDirs(canon, allowedDirs)) continue
                    val size = f.length().coerceAtLeast(0L)
                    if (f.delete()) {
                        deletedCount++
                        freedBytes += size
                        deletedPaths.add(f.absolutePath)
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

    private fun walkApkFiles(
        dir: File,
        hint: String,
        depth: Int,
        maxDepth: Int,
        out: MutableMap<String, ApkResidueItem>
    ) {
        if (depth > maxDepth) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isFile && isSafeRemovableApkFileName(child.name)) {
                val dedupKey = normalizePathKey(child)
                if (dedupKey !in out) {
                    out[dedupKey] = ApkResidueItem(
                        absolutePath = child.absolutePath,
                        fileName = child.name,
                        folderHint = hint,
                        sizeBytes = child.length().coerceAtLeast(0L),
                        lastModifiedMs = child.lastModified()
                    )
                }
            } else if (child.isDirectory && depth < maxDepth && !child.name.startsWith(".")) {
                walkApkFiles(child, hint, depth + 1, maxDepth, out)
            }
        }
    }
}
