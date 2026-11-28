#!/usr/bin/env bash
set -euo pipefail

echo "============================================================"
echo "  安心超级卫士 v7.5.1 · 一键 ADB 无感清理授权脚本 (macOS/Linux)"
echo "============================================================"

if ! command -v adb >/dev/null 2>&1; then
  echo "[错误] 未找到 adb 命令，请先安装 Android platform-tools。"
  exit 1
fi

echo "[1/3] 检查设备连接..."
adb devices

echo "[2/3] 授予 WRITE_SECURE_SETTINGS（无感自动开关无障碍，重启永久有效）..."
adb shell pm grant com.custom.parentguard android.permission.WRITE_SECURE_SETTINGS

echo "[3/3] 授予使用情况统计权限..."
adb shell appops set com.custom.parentguard GET_USAGE_STATS allow

echo ""
echo "✅ 授权成功！现在可以拔掉数据线，打开「安心超级卫士 → 子女设置」把桌面小组件加到首页即可。"
