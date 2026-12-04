package com.custom.parentguard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val PSG_RELEASES_PAGE =
    "https://github.com/r3379722985-arch/ParentSuperGuard/releases/latest"

@Composable
fun UpdateEntryCard() {
    val context = LocalContext.current
    val (versionName, versionCode) = remember { currentAppVersion(context) }

    NativeCard {
        Text(
            text = "版本与更新",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = UiTokens.TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "当前版本 v$versionName（versionCode $versionCode）",
            fontSize = 13.sp,
            color = UiTokens.TextSecondary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "本应用物理级零联网，不会自动联网检查更新。可点下方按钮用系统浏览器打开发布页，有新版直接下载覆盖安装，数据与权限均会保留。",
            fontSize = 12.5.sp,
            color = UiTokens.TextSecondary,
            lineHeight = 18.sp
        )
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = {
                if (!openReleasesPage(context)) {
                    Toast.makeText(
                        context,
                        "没找到可用浏览器，请手动访问：\n$PSG_RELEASES_PAGE",
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, UiTokens.CardBorder)
        ) {
            Text(
                text = "打开 GitHub 发布页",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = UiTokens.AccentBlue
            )
        }
    }
}

private fun currentAppVersion(context: Context): Pair<String, Int> {
    return try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
        (info.versionName ?: "9.2") to code
    } catch (_: Exception) {
        "9.2" to 0
    }
}

private fun openReleasesPage(context: Context): Boolean {
    return try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(PSG_RELEASES_PAGE)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        true
    } catch (_: Exception) {
        false
    }
}
