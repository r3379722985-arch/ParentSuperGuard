package com.custom.parentguard

enum class PermissionActionStep {
    USAGE_STATS,
    RESTRICTED_SETTINGS,
    CLEAN_ACCESSIBILITY,
    EXTERNAL_FILES,
    ALL_DONE
}

enum class ChainResumeDecision {
    IDLE,
    ADVANCE_TO_NEXT,
    PAUSE_STEP_INCOMPLETE,
    COMPLETE_ALL
}

data class PermissionSnapshot(
    val hasUsageStats: Boolean,
    val isAndroid13Plus: Boolean,
    val restrictedConfirmed: Boolean,
    val cleanServiceRunning: Boolean,
    val cleanServiceZombie: Boolean,
    val hasExternalFiles: Boolean,
    val rogueServiceRunning: Boolean
) {
    val readyCount: Int
        get() = listOf(
            hasUsageStats,
            cleanServiceRunning,
            hasExternalFiles,
            rogueServiceRunning
        ).count { it }

    val essentialReady: Boolean
        get() = hasUsageStats
}

object PermissionStepPlanner {

    fun nextRecommendedStep(state: PermissionSnapshot): PermissionActionStep {
        if (!state.hasUsageStats) return PermissionActionStep.USAGE_STATS
        if (state.isAndroid13Plus && !state.cleanServiceRunning && !state.restrictedConfirmed) {
            return PermissionActionStep.RESTRICTED_SETTINGS
        }
        if (!state.cleanServiceRunning) return PermissionActionStep.CLEAN_ACCESSIBILITY
        if (!state.hasExternalFiles) return PermissionActionStep.EXTERNAL_FILES
        return PermissionActionStep.ALL_DONE
    }

    /** 统计从当前状态起，走完标准权限链还剩几步（用于一键连续授权按钮文案） */
    fun remainingChainStepsCount(state: PermissionSnapshot): Int {
        var count = 0
        if (!state.hasUsageStats) count++
        if (state.isAndroid13Plus && !state.cleanServiceRunning && !state.restrictedConfirmed) count++
        if (!state.cleanServiceRunning) count++
        if (!state.hasExternalFiles) count++
        return count
    }

    /**
     * 连续授权接力核心判定（纯函数，防死循环）：
     * - 用户开启刚跳转的那一步后返回 -> currentNextStep 已前进 -> ADVANCE_TO_NEXT；
     * - 用户没开就直接按返回 -> currentNextStep == lastLaunchedStep -> PAUSE_STEP_INCOMPLETE（立即暂停，绝不循环弹窗）；
     * - 全部就绪 -> COMPLETE_ALL。
     */
    fun decideChainOnResume(
        chainActive: Boolean,
        lastLaunchedStep: PermissionActionStep?,
        currentNextStep: PermissionActionStep
    ): ChainResumeDecision {
        if (!chainActive || lastLaunchedStep == null) return ChainResumeDecision.IDLE
        if (currentNextStep == PermissionActionStep.ALL_DONE) return ChainResumeDecision.COMPLETE_ALL
        if (currentNextStep == lastLaunchedStep) return ChainResumeDecision.PAUSE_STEP_INCOMPLETE
        return ChainResumeDecision.ADVANCE_TO_NEXT
    }

    fun shouldAutoOpenCenterOnLaunch(
        onboardingCompleted: Boolean,
        hasUsageStats: Boolean
    ): Boolean {
        return !onboardingCompleted || !hasUsageStats
    }
}
