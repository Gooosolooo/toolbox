# 实用工具（Toolbox）

一个 Android 工具箱，提供悬浮时钟、搜索直达和时间沙漏等工具。工具首页和搜索页使用 Kotlin 与 Jetpack Compose，悬浮窗及桌面组件使用原生 Android API。最低支持 Android 8.0（API 26）。

## 悬浮时钟

从工具首页进入「悬浮时钟」，按提示开启「显示在其他应用上层」，再点击「开启悬浮时钟」。Android 13 及以上也可能提示授予通知权限。

- 显示 `HH:mm:ss.S`，自动跟随手机时区并显示 UTC 偏移及代表地区，无需定位权限。
- 每分钟最后三秒显示进度条。
- 拖动窗体移动位置，拖动右下角把手等比例缩放，位置和大小会自动保存。
- 可设置背景颜色和透明度，透明度范围为 20%–100%，默认 70%。
- 点击悬浮窗左上角关闭按钮即可停止悬浮时钟。

## 搜索直达

从工具首页进入「搜索直达」，或在 Android 桌面添加「搜索直达」小组件。组件默认占 2×2 格，卡片宽高比为 4∶5。点击组件会打开搜索页并弹出键盘。

输入关键词后，点击目标 App。入口以每行 5 列的图标网格显示，两个分类可独立折叠并记住上次状态。也可以在页面空白处下滑收起键盘，已输入的关键词会保留。

| 分类 | 支持的 App |
| --- | --- |
| 购物 | 淘宝、京东、拼多多、抖音商城 |
| 社交与网页 | 小红书、抖音、bilibili、Chrome Beta |

Chrome Beta 直接打开 Google 搜索。其余入口使用「辅助搜索」尝试在目标 App 中填写关键词，并通过键盘提交。首次使用时可按提示前往系统无障碍设置开启服务，也可以选择手动搜索。自动搜索取决于 Android 版本及目标 App 的界面支持。识别或提交失败时，可留在目标 App 内手动继续。

辅助搜索仅在用户选定目标后处理本次搜索，不保存搜索历史。Debug 版可在 Logcat 中按 `ToolboxSearchPermission` 过滤，区分系统开关状态和服务连接状态。权限日志不包含搜索词。

## 时间沙漏

从工具首页进入「时间沙漏」，点「社媒」「游戏」等模块开始计时。可以添加自定义模块，名称为 1–4 个汉字。桌面也可以添加「时间沙漏」小组件，为四格选择常用模块，点模块名称即可打开时间沙漏并开始计时。

- 点「结束」或熄屏会结束本次计时。切换模块时，先保存上一段，再开始新一段。再次解锁后需要手动选择模块。
- 授予悬浮窗权限后，胶囊显示「本次 12:35 | 社媒 48分钟」这类信息，右侧为当前模块当天的累计时长，包含正在计时的这一段。没有悬浮窗权限也能计时和查看统计。
- 拖动胶囊可调整并保存位置。原地长按只隐藏胶囊，计时继续。可在页面点击「显示胶囊」，开始新的计时也会显示胶囊。
- 「统计数据」按天显示总时长。点开某天可查看各模块的用时柱状图和占比饼图。跨零点的计时按日期拆分，记录保存在本机。
- 从旧版升级时，时间沙漏的旧解锁记录会清除。购买清单、补货和购买专注记录仍由购买工具独立管理。

## 饮食

从工具首页进入「饮食」，在「食品库」和「菜谱」之间切换。数据保存在本机，无需联网或额外权限。

- 食品库保存食品名称、分量（g）、该份食品的总蛋白质 P / 脂肪 F / 碳水 C、热量及可选的常见份量说明。热量未填时按 P×4＋C×4＋F×9 估算，并标记“估算”。数值对应所填分量，不默认按 100 g 计算。
- 每种食品只有一个 tag，可添加、改名、按 tag 筛选。删除 tag 时保留食品，转为“未分类”或迁移到另一个 tag。
- 「导入食品」支持粘贴文本，每行格式为 `食物名称|分量g|P 30g|F 10g|C 30g`，末尾可以追加 `|tag|kcal 330`。前五列必填；只填热量时保留空 tag 列。每批最多 500 行；先预览，修正错误后确认导入。同名同分量的食品会更新营养量和 tag，保留原有份量说明。
- 菜谱只有名称和备注，可搜索、编辑和删除，没有完成勾选或计时功能。编辑后点击「保存」；返回时如有未保存内容会提示。
- 本阶段不包含每日饮食记录、摄入量反馈和动物蛋白计算；tag 仅用于整理食品。食品库初始为空，通过添加或导入建立自己的常用库。

## 导出备份

在工具箱首页点「导出备份」，选择保存位置。一次导出生成一份 JSON，包含购买清单、补货清单、商品备注、购买专注记录，以及时间沙漏的自定义模块和计时记录。正在进行的计时保存截至导出时的进度，并继续运行。目前支持导出。

食品库、tag 和菜谱也包含在导出的 JSON 的 `foodCatalog` 字段中。

## 本地运行

1. 用 Android Studio 打开项目根目录 `Toolbox`。
2. 安装 Android SDK Platform 35，按仓库中的 Gradle Wrapper 和 Gradle JVM 配置完成同步。
3. 选择 `app` 运行配置，在真机或模拟器上运行。

项目使用 Gradle 9.6、Android Gradle Plugin 9.4.1，Gradle 守护进程使用 JDK 25，Java 源码兼容级别为 17。验证搜索直达时，测试设备需安装对应的目标 App。

## 主要代码

- [MainActivity.kt](app/src/main/java/com/example/floatingclock/MainActivity.kt) — 工具首页和主题。
- [ClockActivity.java](app/src/main/java/com/example/floatingclock/ClockActivity.java) — 悬浮时钟设置和权限引导。
- [FloatingClockService.java](app/src/main/java/com/example/floatingclock/FloatingClockService.java) — 悬浮窗、前台服务和位置、尺寸管理。
- [SearchActivity.kt](app/src/main/java/com/example/floatingclock/SearchActivity.kt) — 搜索页、目标选择和权限引导。
- [SearchAccessibilityService.java](app/src/main/java/com/example/floatingclock/SearchAccessibilityService.java) — 目标 App 内的关键词填写、键盘提交和连接日志。
- [SearchWidgetProvider.java](app/src/main/java/com/example/floatingclock/SearchWidgetProvider.java) — 桌面搜索组件。
- [HourglassActivity.kt](app/src/main/java/com/example/floatingclock/HourglassActivity.kt) — 模块选择、计时操作和统计入口。
- [HourglassService.kt](app/src/main/java/com/example/floatingclock/HourglassService.kt) — 前台计时、胶囊更新和熄屏处理。
- [HourglassWidgetProvider.kt](app/src/main/java/com/example/floatingclock/HourglassWidgetProvider.kt) — 桌面四格组件及模块配置。
- [HourglassCharts.kt](app/src/main/java/com/example/floatingclock/HourglassCharts.kt) — 单日用时和占比图表。
