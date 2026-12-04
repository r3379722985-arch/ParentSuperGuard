package com.custom.parentguard

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 长辈首页「日常工具」2×2 原生网格（v9.0 去 AI 味版）：
 * - 严格满足工信部适老化规范：每枚按钮高度 ≥ 82dp、文字 18sp 高对比、矢量图标无花哨渐变与 Emoji。
 */
@Composable
fun ElderRescueToolboxCard(
    torchOn: Boolean,
    onRestoreVolume: () -> Unit,
    onCheckNetwork: () -> Unit,
    onToggleTorch: () -> Unit,
    onOpenFamilyCard: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "日常工具",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = UiTokens.TextSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NativeToolTile(
                iconRes = R.drawable.ic_ui_volume,
                label = "恢复音量",
                active = false,
                modifier = Modifier.weight(1f),
                onClick = onRestoreVolume
            )
            NativeToolTile(
                iconRes = R.drawable.ic_ui_wifi,
                label = "网络检查",
                active = false,
                modifier = Modifier.weight(1f),
                onClick = onCheckNetwork
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NativeToolTile(
                iconRes = R.drawable.ic_ui_torch,
                label = if (torchOn) "关闭手电筒" else "手电筒",
                active = torchOn,
                modifier = Modifier.weight(1f),
                onClick = onToggleTorch
            )
            NativeToolTile(
                iconRes = R.drawable.ic_ui_card,
                label = "家庭信息卡",
                active = false,
                modifier = Modifier.weight(1f),
                onClick = onOpenFamilyCard
            )
        }
    }
}

@Composable
private fun NativeToolTile(
    @DrawableRes iconRes: Int,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = if (active) UiTokens.WarnSoft else UiTokens.CardBg
    val borderColor = if (active) UiTokens.WarnBorder else UiTokens.CardBorder
    val iconWellColor = if (active) Color(0xFFFDE6CC) else UiTokens.NeutralWell
    val iconTint = if (active) UiTokens.Warn else UiTokens.TextPrimary
    val textColor = if (active) UiTokens.Warn else UiTokens.TextPrimary

    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 84.dp),
        shape = RoundedCornerShape(UiTokens.CardRadius),
        color = bgColor,
        border = BorderStroke(if (active) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconWellColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = label,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

@Composable
fun WechatCleanGuideDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = UiTokens.CardBg,
        title = {
            Text(
                text = "微信空间清理",
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = UiTokens.TextPrimary
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "按下面 3 步操作，只清微信缓存，照片和聊天记录一条都不会少：",
                    fontSize = 16.sp,
                    color = UiTokens.TextSecondary,
                    lineHeight = 23.sp
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "1. 打开微信，点右下角「我」，再点「设置」\n\n" +
                        "2. 点「通用」，再点「存储空间」\n\n" +
                        "3. 只点「缓存」旁边的绿色「清理」按钮",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UiTokens.TextPrimary,
                    lineHeight = 26.sp
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    context.packageManager.getLaunchIntentForPackage("com.tencent.mm")?.let {
                        try { context.startActivity(it) } catch (_: Exception) {}
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Brand)
            ) {
                Text("打开微信", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("关闭", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = UiTokens.TextSecondary)
            }
        }
    )
}

@Composable
fun AutoPayCheckGuideDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = UiTokens.CardBg,
        title = {
            Text(
                text = "查扣费与自动续费",
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = UiTokens.TextPrimary
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "微信查扣费",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = UiTokens.BrandDark
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "1. 打开微信 →「我」→「服务」→「钱包」\n" +
                        "2. 点下方「支付设置」→「自动续费 / 扣费服务」\n" +
                        "3. 不认识的保险、会员、短剧扣费点进去关闭",
                    fontSize = 16.5.sp,
                    color = UiTokens.TextPrimary,
                    lineHeight = 24.sp
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "支付宝查扣费",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = UiTokens.AccentBlue
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "1. 打开支付宝 → 右下角「我的」→ 右上角「设置」\n" +
                        "2. 点「支付设置」→「免密支付 / 自动扣款」\n" +
                        "3. 不认识的代扣项目逐个关闭",
                    fontSize = 16.5.sp,
                    color = UiTokens.TextPrimary,
                    lineHeight = 24.sp
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            context.packageManager.getLaunchIntentForPackage("com.tencent.mm")?.let {
                                try { context.startActivity(it) } catch (_: Exception) {}
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, UiTokens.CardBorder)
                    ) {
                        Text("打开微信", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            context.packageManager.getLaunchIntentForPackage("com.eg.android.AlipayGphone")?.let {
                                try { context.startActivity(it) } catch (_: Exception) {}
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, UiTokens.CardBorder)
                    ) {
                        Text("打开支付宝", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Brand)
            ) {
                Text("知道了", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    )
}

@Composable
fun AntiScamHelpDialog(
    emergencyName: String,
    emergencyPhone: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = UiTokens.CardBg,
        title = {
            Text(
                text = "防诈骗与紧急求助",
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = UiTokens.DangerDark
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (emergencyPhone.isNotBlank()) {
                    Button(
                        onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$emergencyPhone")))
                            } catch (_: Exception) {}
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Danger)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ui_phone),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("打给$emergencyName（$emergencyPhone）", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    Spacer(Modifier.height(10.dp))
                }
                OutlinedButton(
                    onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:96110")))
                        } catch (_: Exception) {}
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, UiTokens.DangerBorder)
                ) {
                    Text("拨打 96110（全国反诈专线）", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = UiTokens.DangerDark)
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "防骗 3 条提醒",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = UiTokens.TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "1. 凡是让下载陌生软件、开启「屏幕共享」的，都是骗子，立刻挂断。\n\n" +
                        "2. 凡是说银行卡涉案、要转到「安全账户」或念短信验证码的，都是骗子。\n\n" +
                        "3. 遇到催着转账、客服退款或说亲人出事的，先挂电话找家人核实。",
                    fontSize = 16.5.sp,
                    color = UiTokens.TextPrimary,
                    lineHeight = 24.sp
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Brand)
            ) {
                Text("关闭", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    )
}

@Composable
fun NetworkDiagnosisDialog(
    report: NetworkDiagReport,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = UiTokens.CardBg,
        title = {
            Text(
                text = report.headline,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = if (report.isHealthy) UiTokens.BrandDark else UiTokens.Danger
            )
        },
        text = {
            Text(
                text = report.detail,
                fontSize = 17.sp,
                color = UiTokens.TextPrimary,
                lineHeight = 25.sp
            )
        },
        confirmButton = {
            if (report.action != NetworkFixAction.NONE) {
                Button(
                    onClick = {
                        onDismiss()
                        ElderRescueTools.openNetworkFixSettings(context, report.action)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Brand)
                ) {
                    Text(report.actionLabel, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("知道了", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = UiTokens.TextSecondary)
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
        containerColor = UiTokens.CardBg,
        title = { Text("已恢复媒体声音 · 发现开启了勿扰", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = UiTokens.TextPrimary) },
        text = { Text(message, fontSize = 16.5.sp, color = UiTokens.TextSecondary, lineHeight = 24.sp) },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    try { context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) } catch (_: Exception) {}
                },
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Warn)
            ) {
                Text("去关勿扰模式", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("知道了", fontSize = 16.sp, color = UiTokens.TextSecondary)
            }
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
    hideChildTabOnHome: Boolean = true,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hasAnyInfo = emergencyPhone.isNotBlank() || homeAddress.isNotBlank() || wifiName.isNotBlank() || medicalNote.isNotBlank()

    // 打开家庭信息卡自动调至 100% 满亮度（户外打车给司机看地址/看病清晰），关闭自动还原
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val prevBrightness = window?.attributes?.screenBrightness
        if (window != null) {
            try {
                val lp = window.attributes
                lp.screenBrightness = 1.0f
                window.attributes = lp
            } catch (_: Exception) {
            }
        }
        onDispose {
            if (window != null && prevBrightness != null) {
                try {
                    val lp = window.attributes
                    lp.screenBrightness = prevBrightness
                    window.attributes = lp
                } catch (_: Exception) {
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = UiTokens.CardBg,
        title = {
            Text(
                text = "家庭信息卡",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = UiTokens.TextPrimary
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (!hasAnyInfo) {
                    Text(
                        text = if (hideChildTabOnHome) {
                            "暂未填写家庭信息。\n\n请让孩子滑到首页最底部，连续点击灰色版本号 5 次进入「子女管理 → 设置 → 家庭信息卡」填好住址、电话与家里 Wi-Fi。"
                        } else {
                            "暂未填写家庭信息。\n\n请让孩子进入「子女管理 → 设置 → 家庭信息卡」填好住址、电话与家里 Wi-Fi。"
                        },
                        fontSize = 17.sp,
                        color = UiTokens.TextSecondary,
                        lineHeight = 25.sp
                    )
                } else {
                    if (homeAddress.isNotBlank()) {
                        BigCardField(title = "家庭住址", value = homeAddress, accent = UiTokens.BrandDark)
                        Spacer(Modifier.height(12.dp))
                    }
                    if (emergencyPhone.isNotBlank()) {
                        BigCardField(title = "紧急联系（$emergencyName）", value = emergencyPhone, accent = UiTokens.Danger)
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$emergencyPhone")))
                                } catch (_: Exception) {}
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Danger)
                        ) {
                            Text("拨打给$emergencyName", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (medicalNote.isNotBlank()) {
                        BigCardField(title = "医疗备忘（血型/过敏/慢病）", value = medicalNote, accent = UiTokens.DangerDark)
                        Spacer(Modifier.height(12.dp))
                    }
                    if (wifiName.isNotBlank()) {
                        val wifiText = if (wifiPassword.isNotBlank()) {
                            "名称：$wifiName\n密码：$wifiPassword"
                        } else {
                            "名称：$wifiName"
                        }
                        BigCardField(title = "家里 Wi-Fi", value = wifiText, accent = UiTokens.AccentBlue)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = UiTokens.Brand)
            ) {
                Text("关闭", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    )
}

@Composable
private fun BigCardField(title: String, value: String, accent: Color) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = UiTokens.PageBg,
        border = BorderStroke(1.dp, UiTokens.CardBorder)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = accent)
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                color = UiTokens.TextPrimary,
                lineHeight = 31.sp
            )
        }
    }
}
