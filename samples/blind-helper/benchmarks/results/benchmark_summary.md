# Blind Helper — Multi-Model Vision AI Benchmark Summary

- **Generated:** 2026-12-27 12:26 UTC
- **Endpoint:** `https://hkust.azure-api.net/hkust-genai/v1/chat/completions`
- **Runs per model × task × image:** `2`
- **Total API calls:** `60`

## 1. Overall Per-Model Summary

| Model | Success | Avg Latency (ms) | Min / Max (ms) | Avg Completion Tokens |
|---|---:|---:|---:|---:|
| `gemini-2.5-flash-lite` | 10/10 | 1537 | 1186 / 1884 | 47 |
| `gemini-2.5-flash` | 10/10 | 3444 | 1531 / 5827 | 602 |
| `gemini-3.8-flash` | 10/10 | 5792 | 3121 / 10083 | 453 |
| `gpt-4o-mini` | 10/10 | 2864 | 2171 / 3336 | 44 |
| `gpt-4.1-mini` | 10/10 | 2297 | 1142 / 3561 | 54 |
| `qwen-vl` | 10/10 | 516 | 103 / 1275 | 60 |

## 2. Per-Task Latency & Sample Responses

### Describe Scene (EN) (`describe_en`)

| Model | Image | Success | Avg ms | Sample Output (or Error) |
|---|---|---:|---:|---|
| `gemini-2.5-flash-lite` | `20261227_200744.jpg` | 2/2 | 1323 | In front of you is a desk with a computer monitor, a keyboard, and several anime figurines. There are no immediate obstacles. |
| `gemini-2.5-flash` | `20261227_200744.jpg` | 2/2 | 2551 | A computer desk is in front of you with a monitor, keyboard, and mouse. Several anime figurines are displayed around the monitor, so be mindful of them. |
| `gemini-3.8-flash` | `20261227_200744.jpg` | 2/2 | 3383 | Directly in front of you is a desk with a keyboard and wooden wrist rest, flanked by a mouse on the right and a power plug on the far left. Behind the keyboard sits a computer monitor, with numerous small figurines and loose cables crowded… |
| `gpt-4o-mini` | `20261227_200744.jpg` | 2/2 | 3090 | You have a computer setup in front of you, with a keyboard and monitor prominently displayed. There are several figures and collectibles arranged around the keyboard, with some small obstacles like cables and personal items on the desk. |
| `gpt-4.1-mini` | `20261227_200744.jpg` | 2/2 | 3030 | In front of you is a desk with a mechanical keyboard featuring white and red keys on a wooden wrist rest, a large mouse pad with anime character art, and an MSI monitor displaying code. Surrounding the keyboard and monitor are several anim… |
| `qwen-vl` | `20261227_200744.jpg` | 2/2 | 572 | In front of you is a desk with a keyboard on a wooden wrist rest, surrounded by various figurines and cables. A monitor displays text, and there's a mouse pad with anime illustrations to the right. The desk surface appears cluttered with i… |

### Describe Scene (Cantonese) (`describe_yue`)

| Model | Image | Success | Avg ms | Sample Output (or Error) |
|---|---|---:|---:|---|
| `gemini-2.5-flash-lite` | `20261227_200744.jpg` | 2/2 | 1450 | 你前面見到一張書檯，上面有電腦、鍵盤、幾件擺設公仔，右邊有一張動漫風格嘅墊。 |
| `gemini-2.5-flash` | `20261227_200744.jpg` | 2/2 | 5068 | 你前面係張擺滿嘢嘅電腦枱，正前方有部螢幕同鍵盤，周圍放咗好多公仔擺設，郁手時要小心呀。 |
| `gemini-3.8-flash` | `20261227_200744.jpg` | 2/2 | 8072 | 你正前面係一個電腦鍵盤同木手枕，右邊有滑鼠，左邊立住一個黑色充電器。鍵盤後面排滿咗動漫模型公仔同雜亂電線，再後面係電腦螢幕，伸手向前時要小心避免撞跌啲公仔。 |
| `gpt-4o-mini` | `20261227_200744.jpg` | 2/2 | 3310 | 你面前有一部顯示器，下面有一個鍵盤，旁邊擺放著多個手辦和一些配件。桌面上有些雜物，可能會影響操作空間。 |
| `gpt-4.1-mini` | `20261227_200744.jpg` | 2/2 | 2471 | 你面前有一部電腦屏幕，鍵盤擺喺桌中央，鍵盤上面同側邊擺滿多個動漫公仔，右邊有滑鼠墊同滑鼠，桌面有線纜同小物件，可能會有啲阻礙鍵盤操作。 |
| `qwen-vl` | `20261227_200744.jpg` | 2/2 | 509 | 你前面有隻鍵盤，上面放咗幾個玩偶，電腦顯示器喺後面，邊度有條線條。 |

### Smart OCR / Menu (Cantonese) (`ocr_yue`)

| Model | Image | Success | Avg ms | Sample Output (or Error) |
|---|---|---:|---:|---|
| `gemini-2.5-flash-lite` | `20261227_200744.jpg` | 2/2 | 1874 | 畫面有一個電腦螢幕，螢幕下方有一張印有動漫圖案嘅滑鼠墊，上面寫住「Flachiware」。鍵盤前面有一塊木製嘅腕托，鍵盤上面同後面放咗幾個人偶公仔，其中一個係身穿藍色裙嘅少女。鍵盤下面仲有一張寫住「ITTORI GOTOH」同「IKUYO KITA」嘅卡。 |
| `gemini-2.5-flash-lite` | `menu_wagyu.jpg` | 2/2 | 1785 | 呢個係「熊本和牛夏至饗宴」一人份套餐。套餐包括熊本水果蕃茄沙律、牡丹蝦刺身、午魚一夜干、熊本和牛厚燒或者薄燒，仲有高菜山椒魚苗炒飯、炒野菜味噌湯同埋白桃奶凍。價錢方面，原價係港幣一千一百八十蚊，而家有優惠，特價七百八十蚊，會員 redemption 價係六百八十蚊。另外可以加一百十八蚊享三杯梅酒。 |
| `gemini-2.5-flash` | `20261227_200744.jpg` | 2/2 | 3658 | 畫面入面，鍵盤前面有張卡，上面寫住「HITORI GOTOH」同埋「IKUYO KITA」。鼠標墊上面見到「Hachiware」嘅字樣，而顯示器就係「msi」牌子。成個畫面都冇任何價錢資訊。 |
| `gemini-2.5-flash` | `menu_wagyu.jpg` | 2/2 | 4384 | 呢個係櫻田嘅「熊本和牛夏至饗宴」，一人前套餐。菜式主要包括熊本水果蕃茄沙律、牡丹蝦刺身、高菜山椒 |
| `gemini-3.8-flash` | `20261227_200744.jpg` | 2/2 | 5686 | 呢度係一張電腦枱，前面嘅動漫小卡印有英文人名 HITORI GOTOH 同埋 IKUYO KITA，電腦螢幕牌子係 msi，滑鼠墊寫住 Hachiware。螢幕入面嘅細字太遠睇唔清楚，相入面亦都冇價錢。你可以用語音再問我其他細節。 |
| `gemini-3.8-flash` | `menu_wagyu.jpg` | 2/2 | 7088 | 呢度係櫻田嘅熊本和牛夏至饗宴一人前餐牌，分左右兩款鐵板燒套餐，包牡丹蝦刺身、和牛、海鮮同炒飯等等。左邊套餐優惠價七百八十蚊，右邊多咗鮑魚同甘鯛，優惠價九百八十蚊，亦可以加一百一十八蚊配三杯梅酒。如果想知道詳細菜式，你可以用語音問我。 |
| `gpt-4o-mini` | `20261227_200744.jpg` | 2/2 | 2807 | 畫面入面睇唔到清晰文字。 |
| `gpt-4o-mini` | `menu_wagyu.jpg` | 2/2 | 2582 | 這個餐牌是「熊本和牛夏日盛宴」（一人份）。主要項目包括：  1. 熊本鮮茄沙律（HK$ 78） 2. 龍蝦刺身（1件 HK$ 198） 3. 魚火鍋（HK$ 580） 4. 炸魚片及味噌湯（HK$ 158） 5. 白桃布丁（HK$ 78）  原價 HK$ 1,150，優惠價 HK$ 580（會員則為 HK$ 580 net）。如果有任何問題可以用語音詢問。 |
| `gpt-4.1-mini` | `20261227_200744.jpg` | 2/2 | 1816 | 畫面入面睇唔到清晰文字。 |
| `gpt-4.1-mini` | `menu_wagyu.jpg` | 2/2 | 2696 | 呢張餐牌係熊本和牛夏至套餐一人份，有兩款沙律揀：蕃茄沙律同檸檬沙律。主要有牡丹蝦刺身、鐵板南非帶子、大分炸雞棒、熊本和牛三文治或者和牛壽喜燒，配搭白醋魚漬、炒野菜味噌湯同白桃奶凍。價錢原價$1,180，會員優惠價最平$680起。想知詳情可以問我。 |
| `qwen-vl` | `20261227_200744.jpg` | 2/2 | 179 | 畫面入面睇唔到清晰文字。 |
| `qwen-vl` | `menu_wagyu.jpg` | 2/2 | 1206 | 呢張相有熊本和牛夏至饗宴嘅菜單。主要項目包括熊本水果番茄沙律、牡丹蝦壽司、午夜一夜伴手指檸檬、熊本和牛牛排、熊本和牛牛排配白飯、炒蔬菜及味噌湯、白桃凍。價錢方面，熊本水果番茄沙律 HK$680，牡丹蝦壽司 HK$380，午夜一夜伴手指檸檬 HK$780，熊本和牛牛排 HK$60或 HK$80，熊本和牛牛排配白飯 HK$580，炒蔬菜及味噌湯 HK$380，白桃凍 HK$380。如果有興趣，可以喺網上購買得 Go Royal Member Redemption Price。如… |

### Obstacle Check (Cantonese) (`obstacle_yue`)

| Model | Image | Success | Avg ms | Sample Output (or Error) |
|---|---|---:|---:|---|
| `gemini-2.5-flash-lite` | `20261227_200744.jpg` | 2/2 | 1254 | SAFE |
| `gemini-2.5-flash` | `20261227_200744.jpg` | 2/2 | 1557 | SAFE |
| `gemini-3.8-flash` | `20261227_200744.jpg` | 2/2 | 4730 | SAFE |
| `gpt-4o-mini` | `20261227_200744.jpg` | 2/2 | 2534 | SAFE |
| `gpt-4.1-mini` | `20261227_200744.jpg` | 2/2 | 1470 | SAFE |
| `qwen-vl` | `20261227_200744.jpg` | 2/2 | 117 | SAFE |

