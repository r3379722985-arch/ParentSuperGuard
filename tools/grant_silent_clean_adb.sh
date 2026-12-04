#!/usr/bin/env bash
set -euo pipefail

echo "============================================================"
echo "  安心超级卫士 v9.2 · 一键 10 秒全自动配机脚本 (macOS/Linux)"
echo "============================================================"

if ! command -v adb >/dev/null 2>&1; then
  echo "[错误] 未找到 adb 命令，请先安装 Android platform-tools。"
  exit 1
fi

echo "[1/5] 检查设备连接..."
adb devices

echo "[2/5] 授予 WRITE_SECURE_SETTINGS（无感自动开关无障碍，重启永久有效）..."
adb shell pm grant com.custom.parentguard android.permission.WRITE_SECURE_SETTINGS

echo "[3/5] 授予使用情况统计、文件清理与受限设置解锁权限..."
adb shell appops set com.custom.parentguard GET_USAGE_STATS allow
adb shell appops set com.custom.parentguard MANAGE_EXTERNAL_STORAGE allow >/dev/null 2>&1 || true
adb shell appops set com.custom.parentguard ACCESS_RESTRICTED_SETTINGS allow >/dev/null 2>&1 || true

read -r -p "[4/5] 是否顺手把自动息屏时间调成 2 分钟？[y/N]: " ans || ans="N"
if [[ "${ans:-N}" =~ ^[Yy]$ ]]; then
  adb shell settings put system screen_off_timeout 120000
  echo "已将自动息屏时间设为 2 分钟。"
else
  echo "已跳过息屏时间修改。"
fi

echo ""
read -r -p "[5/5] 是否开启适老化防手抖（将长按触发时间调长至 1 秒，防误拖图标）？[y/N]: " ans2 || ans2="N"
if [[ "${ans2:-N}" =~ ^[Yy]$ ]]; then
  adb shell settings put secure long_press_timeout 1000
  echo "已将长按响应时间调长至 1 秒（防手抖）。"
else
  echo "已跳过防手抖设置。"
fi

echo "✅ 全自动配机完成！拔掉数据线，打开「安心超级卫士」连点首页主卡片说明区或底部版本号 5 次进入「子女管理」，把桌面组件加到首页即可。"
