@echo off
chcp 65001 >nul
title 安心超级卫士 v9.2 - 一键 10 秒全自动配机脚本（免 Root · 重启永久有效）

echo ============================================================
echo   安心超级卫士 v9.2 · 一键 10 秒全自动配机脚本 (Windows)
echo ============================================================
echo.
echo [使用前请确认]
echo   1. 家长手机已打开「开发者选项」和「USB 调试」
echo      (小米/红米还需顺手打开「USB 调试(安全设置)」)
echo   2. 手机已用数据线连接电脑，并在手机屏幕上点了「允许 USB 调试」
echo   3. 手机上已安装「安心超级卫士 v9.2」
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
echo [1/5] 正在检测已连接的安卓手机...
adb devices
echo.
echo [2/5] 授予 WRITE_SECURE_SETTINGS（无感自动开关无障碍，重启永久有效）...
adb shell pm grant com.custom.parentguard android.permission.WRITE_SECURE_SETTINGS
if errorlevel 1 (
    echo [失败] 授权未成功！请检查：
    echo   - 小米/红米必须在开发者选项里开启「USB 调试（安全设置）」
    echo   - vivo 必须在开发者选项里开启「USB 调试」与「允许通过 USB 修改权限」
    pause
    exit /b 1
)

echo [3/5] 授予使用情况统计、文件清理与受限设置解锁权限（免手动一层层找）...
adb shell appops set com.custom.parentguard GET_USAGE_STATS allow
adb shell appops set com.custom.parentguard MANAGE_EXTERNAL_STORAGE allow 2>nul
adb shell appops set com.custom.parentguard ACCESS_RESTRICTED_SETTINGS allow 2>nul

echo.
set /p SET_TIMEOUT="[4/5] 是否顺手把家长手机自动息屏时间调成 2 分钟（方便看短信验证码）？[Y/N，默认N]: "
if /i "%SET_TIMEOUT%"=="Y" (
    adb shell settings put system screen_off_timeout 120000
    echo 已将自动息屏时间设为 2 分钟！
) else (
    echo 已跳过息屏时间修改。
)

echo.
set /p SET_LONGPRESS="[5/5] 是否开启适老化防手抖（将长按触发时间调长至 1 秒，防误拖图标）？[Y/N，默认N]: "
if /i "%SET_LONGPRESS%"=="Y" (
    adb shell settings put secure long_press_timeout 1000
    echo 已将长按响应时间调长至 1 秒（防手抖）！
) else (
    echo 已跳过防手抖设置。
)

echo.
echo ============================================================
echo   大功告成！现在可以拔掉数据线了。
echo   打开「安心超级卫士」，连点首页主卡片说明文字或最底部版本号 5 次进入「子女管理」，
echo   把桌面组件加到首页，顺手填好紧急联系电话和家庭信息卡即可放心交机！
echo ============================================================
pause
