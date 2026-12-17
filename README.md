# 物理治療電療室 — Android 黑屏持續震動警報 App

本專案為原生 Android（Kotlin）接收端 App，直接連線雲端後端：
`https://electrotherapy-console.rehab-electro-console.workers.dev`

## 功能特色
- **黑屏／背景持續震動**：透過前景監控服務每 1.5 秒檢查 `/api/state`，一旦有任一儀器轉為紅色警示，立即以鬧鐘層級震動（`USAGE_ALARM`）**持續循環震動**，直到解除警示或按下靜音。
- **鎖屏自動亮屏彈出全螢幕警訊**：顯示所有發生警示的儀器名稱（例如 `• 中頻干擾波 2`、`• TENS 1`）。
- **內建中控台畫面**：App 內直接嵌入主控台網頁，點擊「前往中控台解除警示」即可直接操作儀器狀態。
- **內建 4 秒鎖屏測試鈕**：可點擊「🧪 4秒鎖屏測試」後立刻按電源鍵鎖屏，實測黑屏喚醒與持續震動效果。

## 如何打包成 APK 檔（兩種方式）

### 方式一：使用 Android Studio（本機）
1. 下載並安裝 Android Studio。
2. 開啟此資料夾：`C:\Users\User\.gemini\antigravity\scratch\electrotherapy-android`。
3. 等待 Gradle 同步完成後，點選上方選單 **`Build` → `Build Bundle(s) / APK(s)` → `Build APK(s)`**。
4. 完成後即可取得 `app/build/outputs/apk/debug/app-debug.apk` 安裝到手機。

### 方式二：使用 GitHub Actions（免裝 Android Studio）
1. 將本資料夾上傳到 GitHub Repository。
2. 進入該 Repository 的 **`Actions`** 分頁，執行 **`Build Android APK`**（或 push 後自動執行）。
3. 執行完成後即可在 Artifacts 下載 `electrotherapy-alert-debug-apk`（內含 `app-debug.apk`）。

## 手機端安裝後建議設定
開啟 App 後，若上方出現黃色提示列，請依序點擊授權以確保鎖屏彈窗與持續震動正常運作：
1. **允許通知**
2. **關閉電池限制**（避免手機休眠後停止背景監控）
3. **允許上層彈窗**
4. **允許全螢幕警報**（Android 14+）
