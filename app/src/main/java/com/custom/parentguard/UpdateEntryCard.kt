package com.custom.parentguard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 「版本与更新」入口卡片。
 *
 * 本应用坚持物理级零联网（刻意不申请 INTERNET），因此**不会自己联网检查更新**。
 * 这里只做两件事：显示当前版本号，以及用系统浏览器打开 GitHub 发布页——
 * 联网动作交给浏览器，应用自身依旧没有任何网络能力。
 */
private const val PSG_RELEASES_PAGE =
    "https://github.com/r3379722985-arch/ParentSuperGuard/releases/latest"

@Composable
fun UpdateEntryCard() {
    val context = LocalContext.current
    val (versionName, versionCode) = remember { currentAppVersion(context) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = "🔄 版本与更新",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "当前版本 v$versionName（versionCode $versionCode）",
                fontSize = 13.sp,
                color = Color(0xFF475569)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "本应用物理级零联网，不会自己联网检查更新。点下面的按钮用浏览器打开发布页，" +
                    "看有没有新版；有就下载 APK 覆盖安装，原有数据与设置都会保留。",
                fontSize = 12.5.sp,
                color = Color(0xFF64748B)
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    if (!openReleasesPage(context)) {
                        Toast.makeText(
                            context,
                            "没找到可用浏览器，请手动访问：\n$PSG_RELEASES_PAGE",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1D4ED8))
            ) {
                Text(
                    text = "打开 GitHub 发布页",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

private fun currentAppVersion(context: Context): Pair<String, Int> {
    return try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            info.versionCode
        }
        (info.versionName ?: "") to code
    } catch (e: Exception) {
        "" to 0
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
    } catch (e: Exception) {
        false
    }
}
