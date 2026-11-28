@echo off
chcp 65001 >nul
title 安心超级卫士 v7.5.1 - 一键开启无感自动清理权限（免 Root · 重启永久有效）

echo ============================================================
echo   安心超级卫士 v7.5.1 · 一键 ADB 无感清理授权脚本
echo ============================================================
echo.
echo [使用前请确认]
echo   1. 家长手机已打开「开发者选项」和「USB 调试」
echo      (小米/红米还需顺手打开「USB 调试(安全设置)」)
echo   2. 手机已用数据线连接电脑，并在手机屏幕上点了「允许 USB 调试」
echo   3. 手机上已安装「安心超级卫士 v7.5.1」
echo.
pause

where adb >nul 2>nul
if errorlevel 1 (
    echo [错误] 当前电脑未检测到 adb 命令！
    echo 请先安装 Android Platform-Tools 并将其加入 PATH，或把本脚本放到 platform-tools 文件夹内双击运行。
    pause
    exit /b 1
)

echo.
echo [1/3] 正在检测已连接的安卓手机...
adb devices
echo.
echo [2/3] 正在授予 WRITE_SECURE_SETTINGS（无感自动开关无障碍，重启不失效）...
adb shell pm grant com.custom.parentguard android.permission.WRITE_SECURE_SETTINGS
if errorlevel 1 (
    echo [失败] 授权未成功！请检查：
    echo   - 小米/红米必须在开发者选项里开启「USB 调试（安全设置）」
    echo   - vivo 必须在开发者选项里开启「USB 调试」与「允许通过 USB 模拟点击/修改权限」
    pause
    exit /b 1
)

echo [3/3] 顺手授予使用情况统计权限（免手动去设置找）...
adb shell appops set com.custom.parentguard GET_USAGE_STATS allow

echo.
echo ============================================================
echo   大功告成！现在可以拔掉数据线了。
echo   以后家长在桌面点一下「手机一键安全清理」小组件：
echo   自动静默开无障碍 -> 自动清缓存 -> 清完自动关无障碍！
echo   不弹 10 秒警告，也不惹银行 App 风控，重启永久有效！
echo ============================================================
pause
