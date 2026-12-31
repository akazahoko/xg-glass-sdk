# Blind Helper（`xg-glass-sdk`）隊友中文進度指南

> **更新日期：** 2026-12-31  
> **適用對象：** HKUST ECE FYP **MZ02** 隊友（CHAU Sai Fung、CHEUNG Chin Ho、FONG Ka Po）  
> **指導教授：** Prof. Zili Meng（`zilim@ust.hk`）  
> **Git Repository：** `https://github.com/akazahoko/xg-glass-sdk.git`（*本文件不含任何 API Key 或密碼*）

---

## 1. 專案總覽與目前進度

**Blind Helper** 係我哋基於 **`xg.glass` 統一智能眼鏡開發 SDK** 製作嘅參考 App，專為視障及低視力人士設計，支援**香港廣東話＋英文雙語**，採用**離線優先（On-device ML）＋ HKUST GenAI（免 VPN）**混合架構。

**一句話總結目前狀態：**  
所有 Proposal 功能、Group A/B/C 升級、5 項免視覺 UX 升級、OV70 模型修復、**AI 優先準確度升級、中英文介面一鍵切換、實機室內防模糊、必出綠框 `ObstaclePolicy` 避障策略同雲端 JSON 融合（`349f831`）**、全面 QA 測試（**0 崩潰**），以及跟足**官方 HKUST ECE 模板**嘅中期報告 `.docx` 同**直版 A0（`841×1189 mm`）`.pptx` 海報**初稿**全部已完成**，而家準備好做**實機測試同 1 月中提交**。

### 2026-12-31 最新更新重點（`349f831`）
- **每個避障警報必有綠框：** 新增 `pinnedAlertBoxRef`（保持 `2.5 秒`）並將畫面綠框有效時間延長至 `2.6 秒`，確保全部 **4 條警報路徑**（本地 TTC、本地空間偵測、MiDaS 深度、雲端 VLM）都會同步喺預覽畫面畫出 `#00E676` 綠框。
- **只報危險／大件阻擋物（`ObstaclePolicy`）：** 喺 `kotlin/core` 新增純 Kotlin 過濾策略，只對會撞倒／受傷嘅危險或大面積阻擋通道物件（人、車、樓梯、落差、門、牆、檯等）發出警報；若唔肯定係乜就簡短報「**障礙物**」，唔再亂估細小物件。
- **雲端 JSON 融合加速：** 雲端避障提示改為單行 JSON（含 `0..1000` 座標框 `[ymin,xmin,ymax,xmax]`），檢查間隔改為**行路 `1.0 秒`／靜止 `3.5 秒`**，並只於 **`1.8 秒` 內同方向已有明確本地警報**時略過重複播報（容許雲端即時補充說明深度偵測嘅「障礙物」警報）。

### 2026-12-30 更新重點（`b5300cc`）
- **一鍵切換繁體中文介面：** 主畫面右上角新增 **`中文` / `EN`** 按鈕（設定頁亦有 `介面語言` 選項），即時切換所有 16 個指令、系統狀態徽章、提示欄及設定頁。
- **AI 優先大幅提升準確度：** `Find Object` 尋物雷達、`Read Text` 混合 OCR、`Enlarge View` 目標／指物放大均改為**聯網時優先使用雲端 Vision AI**，離線或失敗時自動退回本地模型；尋物期間鏡頭畫面持續即時更新。
- **測試相片切換回鏡頭：** 揀選測試相片後會顯示橙黃色提示欄與**「改用即時相機」**按鈕；重開 App、重新連線或啟動避障／尋物時亦會自動清除舊測試相片。
- **實機室內影相修復：** 放寬室內 `TOO_BLURRY` 門檻並改為重拍一次後以最清晰相片繼續交俾 AI 識別（唔再硬性阻擋）。
- **避障播報更精簡＋門優先過雪櫃：** 縮短避障播報字數（只報方向／物件及近距離米數）、只對前方走廊目標觸發快速靠近警告（側面路人保留立體聲「咇咇」），並提高 `door` / `closed door` / `glass door` 權重同時壓低 `refrigerator` 誤報。

### 重要死線（Deadlines）

| 日期 | 交付內容 |
|---|---|
| **2027 年 1 月 13 日 23:59** | 提交 **Progress Report**（Canvas + FYPMS）及 **Mid-Term Poster**（FYPMS） |
| **2027 年 1 月 25 日** | LTK & LTJ 公共區域擺設海報架 |
| **2027 年 1 月 27 日 1:00 PM 前** | 列印並張貼海報（最多可報銷 HKD 200） |
| **2027 年 1 月 27 日 1:45 PM** | Mid-term Progress Day 報到，**2:00–5:30 PM** 進行約 **5 分鐘 Pitch**（LTK） |

---

## 2. 系統架構（4 層設計）

我哋跟足跨裝置 SDK 原則分層，確保將來移植上實體眼鏡唔使重寫 App 邏輯：

1. **`kotlin/core`（純 Kotlin / KMP，零 Android/Java 依賴）**
   - 意圖解析（`IntentParser` 中英文指令、多輪追問、靜音／靈敏度語音控制）
   - 空間 5 方位同距離估算（`SpatialMath`）、深度懸崖／落差偵測（`DepthAnalyzer`）、**危險／阻擋物過濾與雲端 JSON 解析（`ObstaclePolicy`）**
   - 逼近速度與碰撞時間 TTC（`ApproachTracker`）、靜止省電偵測（`StillnessDetector`）
   - YOLO / SSD 解碼器、手勢指物數學（`HandPointerMath`）、尋物雷達（`ObjectFinderMath`）
   - 多輪對話記憶（`ConversationContext`）、文件對位（`DocumentFramingMath`）、12 色 HSV 分類（`ColorIdentifierMath`）、立體聲提示音 PCM（`SpatialAudioPcm`）
2. **`kotlin/core-android`（可重用 Android / ML 執行層）**
   - 本地 TFLite 模型：`YOLOE-26n 70 類 OV70`、`EfficientDet-Lite0 / Lite2 INT8`、`MiDaS-small` 單目深度
   - MediaPipe 21 點手指指向偵測（`hand_landmarker.task`；缺失 x86_64 `.so` 時自動優雅退回中央裁切）
   - ML Kit 中英 OCR 同物件偵測備援
   - HKUST GenAI 視覺 API 客戶端（支援多輪對話歷史）
   - 廣東話／英文 TTS（`AndroidMultilingualTts`）、語音辨識、免提喚醒詞（`AndroidWakeWordListener`）、震動回饋、立體聲「咇咇」提示音
3. **`devices/*`（4 款裝置適配器）**
   - `Simulator`（手機／模擬器 CameraX `ImageAnalysis` 實時串流，自動處理前置鏡像）、`Rokid`、`RayNeo`、`INMO` 已全部接通相同 SDK API（`ocrExtract`、`detectorExtraction`、`estimateDepth`）
4. **`samples/blind-helper`（薄參考 App）**
   - 核心業務邏輯集中喺 `xgglass_app_logic/BlindHelperEntry.kt`（16 個指令），UI 喺 `app/`（`MainActivity` + `SettingsActivity` + `SettingsManager`）

---

## 3. 全部 16 個功能（Commands）一覽表

主畫面以 **8 行 × 2 欄** 整齊排列所有 16 個指令按鈕：

| # | 英文按鈕 | 中文意思 | 離線 / AI 機制 | 重點特色 |
|---:|---|---|---|---|
| 1 | `Speak Welcome` | 測試語音 | 離線 TTS | 即時測試廣東話／英文語音輸出，同時寫入最近回覆（可用 `Repeat Last` 重播） |
| 2 | `Describe Scene` | 描述前方環境 | Vision AI＋離線備援 | 描述前方環境同主要障礙；斷網自動退回離線 OV70 前 3 物件播報 |
| 3 | `Read Text` | 讀出文字 | AI 優先混合 OCR | 聯網優先使用雲端 Vision AI 提高準確度，離線或失敗自動退回 ML Kit；可選開啓**語音文件對位引導**（影前 3.5 秒提示上下左右／近啲／遠啲） |
| 4 | `Enlarge View (2.2x)` | 2.2 倍放大 | AI 優先定位＋放大 | 支援**語音指定目標放大**、**手指指物放大**（聯網 AI 優先，離線退回 MediaPipe＋OV70），配合 **5 種低視力濾鏡**（`Normal / Sharpen / High Contrast / Invert / Yellow-on-Black`） |
| 5 | `Find Object (Radar)` | 尋物雷達 | AI 優先＋OV70 備援 | 語音講想搵任何物件，聯網時 AI 優先定位並顯示綠框（畫面持續即時更新），配合**左右立體聲「咇咇」聲**引導對準目標；離線或失敗自動退回本地 OV70 |
| 6 | `Ask Question (Voice)` | 語音問答 | STT＋Vision AI | 支援廣東話／英文提問、**3 輪／60 秒免重拍多輪追問**（例如「追問：咩顏色？」）、語音指令控制靈敏度／靜音模式／語音說明（`"help"`／`"有咩功能"`） |
| 7 | `Traffic Light / Crosswalk` | 交通燈／斑馬線 | 高細節 Vision AI | 檢查紅燈／綠燈／閃綠公仔、斑馬線及來車，**強制附帶過馬路安全提醒**（唔會取代聽車聲同個人判斷） |
| 8 | `Banknote / Price Tag` | 銀紙／八達通／價錢牌 | 高細節 Vision AI＋OCR | 識別港幣 `$10/$20/$50/$100/$500/$1,000`、八達通餘額畫面、貨架價錢牌，**睇唔清絕不亂估**，斷網自動改用離線中文 OCR |
| 9 | `Expiry / Medicine Label` | 到期日／藥物標籤 | 高細節 Vision AI＋OCR | 檢查 `EXP / Best Before / 此日期前最佳`、產品名及服藥劑量指示，睇唔清絕不亂估，斷網自動轉離線 OCR |
| 10 | `Identify Item / Color` | 近距離識別物件與顏色 | 中央裁切＋AI＋離線備援 | 裁切畫面中央 55% 近距離識別物件；離線亦可用 **12 色 HSV 顏色分類**（黑／白／灰／紅／橙／黃／綠／淺藍／藍／紫／粉紅／啡）＋OV70 |
| 11 | `Repeat Last Answer` | 重讀上一個答案 | 離線快取 | 即時重播最近一次語音回覆（包括歡迎語、放大描述、AI 答案），毋須重新影相 |
| 12 | `Retry / Retake` | 重試／重拍 | 離線＋AI | 手動重跑上一個動作（包括多輪追問）；影相過暗／過曝／太矇時亦會自動提示並重拍一次 |
| 13 | `Toggle Wake Word` | 開關免提喚醒詞 | 離線／系統語音 | 講 `"Hey Glass"` 或 `"你好眼鏡"` 即可免按鍵啟動語音問答，播音時自動暫停避免自己喚醒自己 |
| 14 | `Start Obstacle Mode` | 啟動即時避障模式 | 本地＋深度＋異步 AI | **核心安全功能：** 5 方位（左邊／左前／正前／右前／右邊）＋估算距離、逼近速度 **TTC 緊急插播**（1.25× 語速＋急促雙震）、**落差／落樓梯警告**、側面立體聲「咇咇」提示、**靜止自動省電**、畫面實時**綠色偵測框**、可選**靜音純震動模式** |
| 15 | `Stop Obstacle Mode` | 停止避障模式 | 系統控制 | 安全停止鏡頭串流、深度、雲端檢查同感測器，釋放模型資源 |
| 16 | `Stop Speaking` | 即時中斷語音 | 系統控制 | 即時打斷 TTS 播放同停止尋物雷達 |

---

## 4. 進階無障礙與免視覺 UX 設定（Settings）

所有設定統一由 `SettingsManager` 管理（`blind_helper_settings`），無障礙與日常使用功能齊全：

- **AI 與語言：** 雙語切換（English / 廣東話）、HKUST GenAI API URL / Key（**絕不寫死喺 repo**）、預設模型 `gemini-2.5-flash-lite`（另支援 6 款預設同 **`Custom` 自訂輸入**）。
- **偵測與效能模式（3 檔全部連異步 MiDaS 深度）：**
  - `Fast (Lite0 INT8 + Depth)`：速度最快，適合入門裝置。
  - `Balanced (Lite2 INT8 + Depth)`：速度與準確度平衡（預設）。
  - `High Accuracy (70-Class Open-Vocab 320px + Depth)`：專為香港／校園盲人導航挑選 70 類（門、玻璃門、關上的門、樓梯、扶手電梯、路壆、柱、小心地滑牌等）。
- **避障靈敏度：** `0.5×–2.0×` 滑桿（預設 `1.0×`），亦可用語音即時加減，運行中即時生效（已修復以前重啟先讀新值同小數點地區格式 bug）。
- **放大濾鏡：** 5 種低視力濾鏡（`Sharpen` / `Normal` / `High Contrast` / `Invert` / `Yellow on Black`）。
- **語音體驗：** 語速 `0.8×–2.0×`、回答詳簡度 `Brief / Normal / Detailed`、操作音效 **Earcons**（就緒／影相／思考／聆聽／錯誤）。
- **實體音量鍵快捷鍵：**
  - **音量上 / 耳機鍵：** 打斷語音或啟動語音問答
  - **音量下（短按）：** 打斷語音或描述前方環境
  - **音量下（長按）：** 開／關即時避障模式
- **安全與省電開關：**
  - **斷網自動離線備援（預設開）：** 雲端失敗自動轉本地 OV70 / ML Kit OCR
  - **靜止省電（預設開）：** 企定唔郁超過 5 秒自動降低深度同檢測頻率
  - **啟動自動連線（預設關）：** 開 App 自動檢查權限並連線
  - **靜音／純震動避障（預設關）：** 喺寧靜場合或圖書館關閉避障語音，只保留立體聲「咇咇」聲同震動回饋
  - **語音文件對位引導（預設關）：** 影 `Read Text` / `Banknote` / `Expiry` 前先用 3.5 秒語音幫你對準文件
- **TalkBack 完整適配：** 已修正所有 `Switch` 讀屏標籤問題（以前自訂 `contentDescription` 蓋過咗喚醒詞同按鍵說明，而家完整讀出），加大所有 Dropdown / SeekBar 點擊範圍至 `>= 48dp`，並加設醒目安全免責提示橫幅（輔助工具，**不能取代白手杖或導盲犬**）。

---

## 5. 最新測試成績與 Benchmark 數據

### A. 全面自動化測試與 QA 結果（2026-12-31，`349f831`）
- **自動化測試全部通過（`0` 失敗）：**
  - Root SDK Gradle：`:core` **83/83**、`:app-contract` **4/4**、`:core-android` **19/19**（全部裝置模組編譯通過，另 `:device-rokid` 21/21）
  - Blind Helper 邏輯單元測試：`:xgglass_app_logic` **`13 / 13`**（`BlindHelperLogicTest` 9 + `LanguageHelperTest` 4），`:core-android`（修改檔案）、`:xgglass_app_logic` 及 `:app` **0 Kotlin 警告**
  - Python CLI（`tools/`）：**`132 passed, 2 skipped`**（Windows symlink 測試）
- **模擬器（`emulator-5554`）實機級 E2E 驗證：**
  - `349f831` 兩次連續避障實測（`25.0 秒`＋`17.2 秒`，本地約 `3.2 FPS`，**14/14 有效雲端 JSON 回應**，已目視確認 `drop_off 85% · 1.0m` 綠框同「正前有落差」同步顯示），**`0` 次 `SIGSEGV`、`0` 次崩潰**。
  - `b5300cc` 中英文 UI 一鍵切換、設定頁中文顯示、測試相片橙黃色提示欄與自動切換回即時鏡頭、室內模糊相片不硬擋並由 AI 優先成功辨識（`Read Text 1975 ms`、`Currency 1401 ms`、`Expiry 1395 ms`）、`Find Object` 語音流程全數通過。
- **程式碼衛生：** `kotlin/core/src/commonMain` 零 `java.*`/`android.*` import、零 API Key 外洩、零手機品牌／型號名稱。

### B. 6 款 Vision AI 模型實測（60/60 calls，HKUST GenAI 免 VPN）
詳細報告：[`benchmarks/results/benchmark_summary.md`](../benchmarks/results/benchmark_summary.md)

| 模型 | 平均延遲 | 廣東話表現 | 餐牌 OCR 表現 | 結論 |
|---|---:|---|---|---|
| **`gemini-2.5-flash-lite`** | **1537 ms** | 非常自然 | 準確、**0 亂作價錢** | **預設最佳選擇** |
| **`gemini-3.8-flash`** | 5792 ms | 最佳 | 雙欄密文 OCR 最準 | 適合超複雜文件 |
| **`qwen-vl`** | **516 ms** | 生硬 | **會亂作價錢** | 避障極快，**切勿用於 OCR** |
| `gpt-4.1-mini` | 2297 ms | 唔錯 | 偶有價錢誤差 | 後備方案 |
| `gpt-4o-mini` | 2864 ms | 偏書面語 | 會亂作價錢 | 不建議 |
| `gemini-2.5-flash` | 3444 ms | 自然 | Thinking token 耗盡截斷 | 需提高 `max_tokens` |

### C. 3 條影片 × 4 種離線避障模式實測（`emulator-5554` x86_64 CPU）
詳細報告：[`benchmarks/results/obstacle_benchmark_summary.md`](../benchmarks/results/obstacle_benchmark_summary.md)

| 模式 | 平均 FPS | 本地耗時 (ms) | 深度耗時 (ms) | 緊急警報 | TTC 警報 | 側面提示 | 錯誤 |
|---|---:|---:|---:|---:|---:|---:|---:|
| **Fast (Lite0 INT8 + Depth)** | **3.40** | 113.7 | 316.3 | 8 | 2 | 12 | 0 |
| **Balanced (Lite2 INT8 + Depth)** | 2.50 | 343.3 | 352.7 | 7 | 2 | 8 | 0 |
| **High Accuracy (OV70 + Depth)** | 2.13 | 404.7 | 340.0 | **14** | 2 | **18** | 0 |
| **ML Kit (Offline + Depth)** | 3.13 | **81.3** | 337.3 | 14 | 4 | 25 | 0 |

> *修復 YOLO/OV70 tensor 分類 bug 後，`OV70` 由 0 個警報提升到 **14 個緊急警報 + 18 個側面提示**，而且語意明顯勝過 COCO／ML Kit（能認出 `escalator`、`traffic sign`、`closed door`、`shelf`，唔會將關上嘅門認做雪櫃或火車）。**注意：以上係模擬器 CPU 數字，交最終版報告前要喺真實 ARM64 手機重跑。***

### D. 2026-12-31 避障準確度 Phase 0+1 更新（`after2`）
- **主要改動：**
  1. **地面幾何校正深度（`CameraGeometry` + `DepthCalibrator`）：** 用身高（預設 170cm）同地面區域將 MiDaS 相對深度轉為米數，3 條校園片校正成功率達 **93.8%–98.6%**。
  2. **追蹤穩定與門／雪櫃修正（`ObstacleTracker` + `YoloPostProcessor`）：** 移除寫死嘅門 ×1.25 / 雪櫃 ×0.60 加權，改為合併 `door`/`closed door` → `door` + 1.5 秒投票 + 2 幀距離跳變過濾。
  3. **距離等級一致化與誠實播報：** `CLOSE`/`NEAR`/`FAR` 改跟校正後米數計算（避免出現 `dist=8.0m` 卻講 `CLOSE`）；語音以 `0.5 m` 四捨五入到最多 `3 m`（`> 3.25 m` 或大框矛盾時唔亂報數字）。
  4. **眼鏡 IMU 支援矩陣（`DeviceCapabilities.motionSensorLocation`）：**

| 裝置／來源 | 感應器來源 | 重力傾角 & 靜止省電 |
|---|---|---|
| **Simulator（即時手機鏡頭）** | `HOST_DEVICE`（手機） | ✅ 啟用 |
| **Simulator（播放 `.mp4` 影片）** | `NONE` | ❌ 停用（避免用咗桌面手機傾角；改用 `12°±12°` 自動搜尋） |
| **RayNeo / INMO Runtime（眼鏡本機 OS）** | `HOST_DEVICE`（眼鏡） | ✅ 啟用（可喺設定調較鏡頭傾斜補償 `-30°..30°`） |
| **Rokid（手機連線）** | `NONE`（CXR 未開放 IMU） | ❌ 停用（自動估算地面傾角 `10°±12°`） |

- **Baseline → After2 成績對比（200 幀 `agent-draft` 標註，詳細見 `benchmarks/results/obstacle_accuracy_baseline_vs_after2.md`）：**

| 模式 | 指標 | Baseline | After2 (stable) | 變化 |
|---|---|---:|---:|---:|
| **`high_accuracy` (OV70)** | Path-blocked F1 | 33.1% | **37.9%** | **+4.9 pp** |
| `high_accuracy` | Precision | 27.3% | **33.3%** | **+6.1 pp** |
| `high_accuracy` | True Wall Recall | 0.0% (0/11) | 9.1% (1/11) | **+9.1 pp** |
| `high_accuracy` | 側面牆面命中 | 1/11 | **4/11** | **+27.3 pp** |
| `high_accuracy` | 誤報率（暢通幀） | 37.3% | **29.3%** | **−8.0 pp** |
| `fast_depth` (Lite0) | 距離抖動（中位 `\|Δd\|`） | 0.173 m | **0.051 m** | **−71%** |

- **點樣重跑評測：**
  ```powershell
  python samples\blind-helper\benchmarks\run_obstacle_eval.py --tag test --device emulator-5554 --modes high_accuracy,fast_depth
  python samples\blind-helper\benchmarks\score_obstacle_eval.py --compare baseline test
  ```
- **隊友下一步：** (1) 抽查 `benchmarks/labels/obstacle_labels.csv`（特別係牆、門同玻璃門幀）；(2) 用拉尺影 5–6 張實測相（例如 `wall_2.0m.jpg`、`door_2.0m.jpg`、`fridge_1.5m.jpg`）傳入 `--inputs` 測真正米數誤差。

---

## 6. 隊友必睇檔案地圖

| 用途 | 檔案路徑 |
|---|---|
| **官方 HKUST ECE 格式中期報告 Word 初稿** | [`docs/PROGRESS_REPORT_DRAFT.docx`](PROGRESS_REPORT_DRAFT.docx)（Calibri 11/14pt、官方邊界、羅馬/阿拉伯/橫向甘特圖頁碼、References `[1]`–`[14]`、Appendices A–C 含 3 位組員各 1 頁獨立貢獻） |
| **中期報告 Markdown 原稿** | [`docs/PROGRESS_REPORT_DRAFT.md`](PROGRESS_REPORT_DRAFT.md) |
| **官方直版 A0 海報 PowerPoint** | [`docs/MIDTERM_POSTER.pptx`](MIDTERM_POSTER.pptx)（官方 HKUST ECE 直版 A0 `841×1189 mm` 模板、保留官方系徽橫額、1 頁、≥300 DPI 圖表、真實 GitHub QR Code） |
| **海報內容與 5 分鐘 Pitch 講稿** | [`docs/MIDTERM_POSTER_AND_PITCH.md`](MIDTERM_POSTER_AND_PITCH.md) |
| **圖表與 QR Code** | `samples/blind-helper/docs/figures/`（`fig1` 架構、`fig2` AI Benchmark、`fig3` 避障 Benchmark、`qr_repo.png`） |
| **2026-12-28 新功能詳細說明** | [`docs/CHANGELOG_2026-12-28_GUIDE.md`](CHANGELOG_2026-12-28_GUIDE.md) |
| **完整英文技術快照** | [`PROJECT_SUMMARY.md`](../PROJECT_SUMMARY.md) |
| **SDK API 開發文件** | [`docs/vision-assist-sdk-api.md`](../../../docs/vision-assist-sdk-api.md) |
| **最新可安裝 Debug APK** | `samples/blind-helper/app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`（實機用） / `app-x86_64-debug.apk`（模擬器用） |

---

## 7. 仲差咩未做（隊友下一步清單）

### 1 月 13 日（交報告與海報）前
1. **實機 Android 手機安裝測試：** 安裝 `app-arm64-v8a-debug.apk`，親身試勻全部 **16 個功能**（特別係 ARM64 手指指物放大、真實鏡頭速度與對焦、咪高風喚醒詞、尋物雷達、音量鍵快捷鍵、靜音震動避障）。
2. **重跑實機 Benchmark + 抽查標註／拉尺實測相：** 用 `run_obstacle_benchmark.py` 同 `run_obstacle_eval.py` 喺 ARM64 實機重跑；抽查 `labels/obstacle_labels.csv`；補影 5–6 張拉尺實測距離相（如 `wall_2.0m.jpg`、`fridge_1.5m.jpg`）測真實誤差，並喺校園收集更多透明玻璃門／樓梯樣本。
3. **補影 4 張實機截圖（`S1–S4`）放入報告與海報：**
   - `S1`：即時綠色偵測框畫面（`<物件> <信心度>% · <距離>m`）
   - `S2`：2.2× 低視力黑底黃字（`Yellow on Black`）放大畫面
   - `S3`：設定頁（**切記遮蔽 API Key！**）
   - `S4`：香港本地化示範（港幣／八達通／紅綠燈／到期日）
4. **匯出並提交：** 將更新好數字同截圖嘅**官方 HKUST ECE 格式報告**（開啟 Word 先按 `F9` 更新目錄頁碼）匯出 PDF 交 **Canvas + FYPMS**；將**官方直版 A0（`841×1189 mm`）海報**匯出列印版 PDF 交 **FYPMS**。

### 1 月 27 日（Mid-term Progress Day）前
- 列印及張貼 **直版 A0（`841×1189 mm`）海報**（1:00 PM 前完成，保留單據報銷 ≤ HKD 200）。
- 三位隊友一齊對照 `MIDTERM_POSTER_AND_PITCH.md` 綵排 **5 分鐘 Pitch**。

### 2 月 – 5 月（Phase C — Final FYP）
- 將 `BlindHelperEntry` 原封不動部署到實體 **Rokid / RayNeo / INMO** 智能眼鏡上實測（BLE/Wi-Fi、真機延遲、鏡臂手勢、開放式耳機音訊）。
- 邀請視障人士／志願者／NGO 進行正式可用性評估（延遲 CDF、準確率、誤報率、廣東話清晰度、SUS 問卷）並製作最終報告同示範影片。
