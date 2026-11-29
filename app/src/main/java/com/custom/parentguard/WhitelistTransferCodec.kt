package com.custom.parentguard

data class FamilyBackupPayload(
    val customProtected: Set<String>,
    val autoDisableCleanAccessibility: Boolean?,
    val alsoForceStopOnClean: Boolean?,
    val voiceAnnounceOnFinish: Boolean?,
    val weeklyStorageReminder: Boolean?,
    val emergencyName: String?,
    val emergencyPhone: String?,
    val hideChildTabOnHome: Boolean? = null
)

/**
 * 纯 Kotlin 零第三方依赖 JSON 编解码器（JUnit 本地单测直接可跑）：
 * 用于把家里两台手机（例如小米 + vivo）或换新机时的个人保护名单与核心开关一键导入导出。
 */
object WhitelistTransferCodec {

    private const val FORMAT_TAG = "PSG_BACKUP_V1"
    private val PKG_REGEX = Regex("^[a-zA-Z0-9._-]+$")
    private val STRING_FIELD_REGEX = Regex("\"([a-zA-Z0-9_]+)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
    private val BOOL_FIELD_REGEX = Regex("\"([a-zA-Z0-9_]+)\"\\s*:\\s*(true|false)")
    private val PROTECTED_ARRAY_REGEX = Regex("\"protected\"\\s*:\\s*\\[([^\\]]*)\\]")
    private val QUOTED_ITEM_REGEX = Regex("\"((?:\\\\.|[^\"\\\\])*)\"")

    fun encode(
        customProtected: Set<String>,
        cfg: GuardConfig,
        emergencyName: String,
        emergencyPhone: String
    ): String {
        val pkgsJson = customProtected.sorted().joinToString(",") { "\"${escapeJson(it)}\"" }
        return buildString {
            append("{")
            append("\"format\":\"$FORMAT_TAG\",")
            append("\"protected\":[$pkgsJson],")
            append("\"autoDisable\":${cfg.autoDisableCleanAccessibility},")
            append("\"forceStop\":${cfg.alsoForceStopOnClean},")
            append("\"voice\":${cfg.voiceAnnounceOnFinish},")
            append("\"weeklyRemind\":${cfg.weeklyStorageReminder},")
            append("\"hideChildTab\":${cfg.hideChildTabOnHome},")
            append("\"emergencyName\":\"${escapeJson(emergencyName)}\",")
            append("\"emergencyPhone\":\"${escapeJson(emergencyPhone)}\"")
            append("}")
        }
    }

    fun decode(rawJson: String): FamilyBackupPayload? {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
        val strings = mutableMapOf<String, String>()
        STRING_FIELD_REGEX.findAll(trimmed).forEach { m ->
            strings[m.groupValues[1]] = unescapeJson(m.groupValues[2])
        }
        if (strings["format"] != FORMAT_TAG) return null

        val bools = mutableMapOf<String, Boolean>()
        BOOL_FIELD_REGEX.findAll(trimmed).forEach { m ->
            bools[m.groupValues[1]] = (m.groupValues[2] == "true")
        }

        val protectedSet = mutableSetOf<String>()
        val arrMatch = PROTECTED_ARRAY_REGEX.find(trimmed)
        if (arrMatch != null) {
            QUOTED_ITEM_REGEX.findAll(arrMatch.groupValues[1]).forEach { item ->
                val pkg = unescapeJson(item.groupValues[1]).trim()
                if (pkg.isNotEmpty() && PKG_REGEX.matches(pkg)) {
                    protectedSet.add(pkg)
                }
            }
        }

        return FamilyBackupPayload(
            customProtected = protectedSet.toSet(),
            autoDisableCleanAccessibility = bools["autoDisable"],
            alsoForceStopOnClean = bools["forceStop"],
            voiceAnnounceOnFinish = bools["voice"],
            weeklyStorageReminder = bools["weeklyRemind"],
            emergencyName = strings["emergencyName"],
            emergencyPhone = strings["emergencyPhone"],
            hideChildTabOnHome = bools["hideChildTab"]
        )
    }

    private fun escapeJson(s: String): String {
        return buildString(s.length) {
            for (ch in s) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
        }
    }

    private fun unescapeJson(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch == '\\' && i + 1 < s.length) {
                when (val nxt = s[i + 1]) {
                    '\\' -> sb.append('\\')
                    '"' -> sb.append('"')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    else -> sb.append(nxt)
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }
}
