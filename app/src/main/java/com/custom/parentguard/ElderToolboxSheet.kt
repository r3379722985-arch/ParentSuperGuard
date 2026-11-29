package com.custom.parentguard

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.view.ViewParent
import android.view.Window
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider

@Composable
fun ElderRescueToolboxCard(
    torchOn: Boolean,
    onRestoreVolume: () -> Unit,
    onCheckNetwork: () -> Unit,
    onToggleTorch: () -> Unit,
    onOpenFamilyCard: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = "🧰 手机救急小工具（一按就搞定）",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A)
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ToolboxBigButton(
                    emoji = "🔊",
                    label = "恢复大音量",
                    containerColor = Color(0xFFFFF7ED),
                    contentColor = Color(0xFF9A3412),
                    modifier = Modifier.weight(1f),
                    onClick = onRestoreVolume
                )
                ToolboxBigButton(
                    emoji = "📶",
                    label = "断网查原因",
                    containerColor = Color(0xFFEFF6FF),
                    contentColor = Color(0xFF1D4ED8),
                    modifier = Modifier.weight(1f),
                    onClick = onCheckNetwork
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ToolboxBigButton(
                    emoji = "🔦",
                    label = if (torchOn) "关闭手电筒" else "打开手电筒",
                    containerColor = if (torchOn) Color(0xFFFEF08A) else Color(0xFFF8FAFC),
                    contentColor = if (torchOn) Color(0xFF854D0E) else Color(0xFF334155),
                    modifier = Modifier.weight(1f),
                    onClick = onToggleTorch
                )
                ToolboxBigButton(
                    emoji = "🪪",
                    label = "家庭大字卡",
                    containerColor = Color(0xFFECFDF5),
                    contentColor = Color(0xFF065F46),
                    modifier = Modifier.weight(1f),
                    onClick = onOpenFamilyCard
                )
            }
        }
    }
}

@Composable
private fun ToolboxBigButton(
    emoji: String,
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 66.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = containerColor),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = emoji, fontSize = 22.sp)
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = contentColor,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun NetworkDiagnosisDialog(
    report: NetworkDiagReport,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = report.headline,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (report.isHealthy) Color(0xFF15803D) else Color(0xFFDC2626)
            )
        },
        text = {
            Text(
                text = report.detail,
                fontSize = 16.sp,
                color = Color(0xFF1E293B)
            )
        },
        confirmButton = {
            if (report.action != NetworkFixAction.NONE) {
                Button(
                    onClick = {
                        onDismiss()
                        ElderRescueTools.openNetworkFixSettings(context, report.action)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                ) {
                    Text(report.actionLabel, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("知道了", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun VolumeDndGuideDialog(
    message: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("已恢复媒体声音 · 发现开启了勿扰", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = { Text(message, fontSize = 15.5.sp, color = Color(0xFF334155)) },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    try { context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) } catch (_: Exception) {}
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEA580C))
            ) {
                Text("去关勿扰模式", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("知道了", fontSize = 15.sp) }
        }
    )
}

@Composable
fun FamilyBigCardDialog(
    emergencyName: String,
    emergencyPhone: String,
    homeAddress: String,
    wifiName: String,
    wifiPassword: String,
    medicalNote: String = "",
    hideChildTabOnHome: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hasAnyInfo = emergencyPhone.isNotBlank() || homeAddress.isNotBlank() || wifiName.isNotBlank() || medicalNote.isNotBlank()

    // v8.2：打开家庭大字卡自动调至 100% 满亮度（户外打车给司机看地址/看病极清晰），关闭自动还原
    // 注意：AlertDialog 是独立 Window，只改 Activity 窗口在部分 ROM 上不生效，必须两个窗口一起调
    val rootView = LocalView.current
    DisposableEffect(Unit) {
        val activityWindow = (context as? Activity)?.window
        val dialogWindow = findDialogWindow(rootView)
        val prevActivity = activityWindow?.attributes?.screenBrightness
        val prevDialog = dialogWindow?.attributes?.screenBrightness
        applyWindowBrightness(activityWindow, 1.0f)
        applyWindowBrightness(dialogWindow, 1.0f)
        onDispose {
            if (prevActivity != null) applyWindowBrightness(activityWindow, prevActivity)
            if (prevDialog != null) applyWindowBrightness(dialogWindow, prevDialog)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "🪪 家庭常用大字卡",
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF0F172A)
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (!hasAnyInfo) {
                    Text(
                        text = if (hideChildTabOnHome) {
                            "还没填写家庭信息哦！\n\n请让孩子在主页顶部连点「手机安心清理」5 次进「子女设置 → 设置与锁 → 家庭大字卡」填好家庭住址、电话和家里 Wi-Fi，以后打车或亲戚连网点开就能直接看大字！"
                        } else {
                            "还没填写家庭信息哦！\n\n请让孩子进「子女设置 → 设置与锁 → 家庭大字卡」填好家庭住址、电话和家里 Wi-Fi，以后打车、找人帮忙或亲戚连 Wi-Fi 点开就能直接看大字！"
                        },
                        fontSize = 16.sp,
                        color = Color(0xFF475569)
                    )
                } else {
                    if (homeAddress.isNotBlank()) {
                        BigCardField(title = "🏠 家庭住址", value = homeAddress, accent = Color(0xFF065F46))
                        Spacer(Modifier.height(12.dp))
                    }
                    if (emergencyPhone.isNotBlank()) {
                        BigCardField(title = "📞 紧急联系（$emergencyName）", value = emergencyPhone, accent = Color(0xFFDC2626))
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$emergencyPhone")))
                                } catch (_: Exception) {}
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                        ) {
                            Text("一键拨打给$emergencyName", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (medicalNote.isNotBlank()) {
                        BigCardField(title = "🏥 医疗备忘（血型/过敏/慢病）", value = medicalNote, accent = Color(0xFFB91C1C))
                        Spacer(Modifier.height(12.dp))
                    }
                    if (wifiName.isNotBlank()) {
                        val wifiText = if (wifiPassword.isNotBlank()) {
                            "名称：$wifiName\n密码：$wifiPassword"
                        } else {
                            "名称：$wifiName"
                        }
                        BigCardField(title = "📶 家里 Wi-Fi", value = wifiText, accent = Color(0xFF1D4ED8))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D))
            ) {
                Text("关闭大字卡", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    )
}

@Composable
private fun BigCardField(title: String, value: String, accent: Color) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC))
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = accent)
            Spacer(Modifier.height(4.dp))
            Text(text = value, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0F172A), lineHeight = 30.sp)
        }
    }
}

/** 安全地设置窗口亮度覆盖值（-1 表示跟随系统），失败静默忽略 */
private fun applyWindowBrightness(window: Window?, value: Float) {
    if (window == null) return
    try {
        val lp = window.attributes
        lp.screenBrightness = value
        window.attributes = lp
    } catch (_: Exception) {
    }
}

/** 从 Compose 视图向上找承载 Dialog 的窗口（AlertDialog 与 Activity 不是同一个 Window） */
private fun findDialogWindow(view: View): Window? {
    var parent: ViewParent? = view.parent
    while (parent != null) {
        if (parent is DialogWindowProvider) {
            return try { parent.window } catch (_: Exception) { null }
        }
        parent = parent.parent
    }
    return null
}
