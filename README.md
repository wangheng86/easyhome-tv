# EasyHome TV · 轻桌面

为索尼 X9500G 开发的轻量 Android TV 桌面。打开电视，首页只留一行「继续观看」，把大部分画面留给风景。

- **方向键就能逛完整个桌面**。左右挑节目，按确定接着看。向上欣赏全屏风景，向下展开常用应用，再按一次下键查看全部应用。长按确定还能固定应用、调整顺序。
- **动画跟着焦点走**。选中的卡片轻轻放大，屏幕两侧的卡片渐隐。进入沉浸播放时，列表滑出，风景标题和时钟同步放大，默认停留 10 秒后淡出，也可分别设为始终显示。按下键，文字缩回原位，列表随之回到眼前。
- **一键直达 EasyTV 直播**。在第一张卡片上按左键，背景原地淡至黑色，卡片向右滑出。EasyTV 随即打开，继续播放上次收看的频道。
- **跨设备同步观看记录，按原进度续播**。哔哩哔哩、酷喵、腾讯视频和小米盒子 5 的节目按最近观看时间排在一起。配对后，选中带小米标识的节目按确定，电视自动切换 HDMI 输入，盒子从自己保存的位置继续播放。
- **把资源留给正在看的节目**。切到其他应用时，桌面立即释放背景播放器和解码器，后台由独立服务接收观看记录。在线视频不写入磁盘缓存，封面缓存最多 10 张、合计不超过 2 MiB。

## 索尼 X9500G 实机演示

[**观看演示视频**](https://raw.githubusercontent.com/wangheng86/easyhome-tv/main/docs/demo/EasyHome-Sony.mp4) · [仓库中的 MP4](docs/demo/EasyHome-Sony.mp4) · [独立中文字幕](docs/demo/EasyHome-Sony.srt)

全长 62 秒，1080p，约 22.7 MB。视频无声，已内嵌中文按键提示。点击下图打开视频。

[![轻桌面首页，格陵兰冰川背景下的跨平台继续观看列表](docs/screenshots/home.jpg)](https://raw.githubusercontent.com/wangheng86/easyhome-tv/main/docs/demo/EasyHome-Sony.mp4)

| 时间 | 画面与操作 |
| --- | --- |
| 00:00 | 左右浏览电视和小米盒子的观看记录 |
| 00:14 | 向上进入沉浸播放，再按上键打开视频来源 |
| 00:30 | 展开常用应用，长按确定查看编辑菜单 |
| 00:42 | 进入全部应用，移动焦点，从首行向上返回 |
| 00:54 | 在第一张卡片按左键，直接进入 EasyTV 直播 |

演示视频和截图录自旧版，当前可选来源见[背景视频](#背景视频)。演示中只浏览了视频来源和编辑菜单，未修改设置或应用顺序。续播操作有字幕说明，未实际打开历史节目。

## 小米盒子 5 跨设备续播

在盒子上安装[轻桌面伴侣](companion/README.md)，启用监听并与电视配对。回到 Sony 首页时，轻桌面先显示缓存，再通过局域网更新最近观看的节目。选中左上角带橙色小米标识的卡片，按确定键，盒子打开对应集数或期号，电视自动切到 HDMI 4。

- **可独立使用**。不配对也能使用电视本机的时间线。首次配对需要 ADB，日常同步和续播无需电脑或 ADB。
- **续播位置由小米播放器保存**。伴侣从启用后开始记录节目，不导入旧历史。小米卡片显示集数或日期，缺少可靠进度时不显示百分比，也不自动判断完播。
- **海报可选**。在 Sony 端[配置 TMDB](companion/README.md#tmdb-横版封面) 后按片名查找横版剧照。未配置、匹配有歧义或下载失败时显示本地山景。
- **设备限制**。当前在 X9500G 和已开机的小米盒子 5 上验证，HDMI 4 对应输入 HW5。其他电视或接口需要调整 [MiBox.java](src/main/java/com/aiyakuaile/easyhome/MiBox.java)。不自动唤醒离线盒子。

## 真机截图

以下画面取自演示原片。左上角的橙色小米标识表示节目会在盒子上续播。向右滚动后，可以看到电视上酷喵和哔哩哔哩的观看进度。

| 继续观看 · 小米标识与 TMDB 封面 | 左右浏览 · 本机播放进度 |
| --- | --- |
| ![小米盒子的云初令、后会友期、古乐风华录与酷喵的嫁金钗](docs/screenshots/home.jpg) | ![当前选中哔哩哔哩的蓝色星球第三季](docs/screenshots/timeline.jpg) |
| **沉浸播放** | **背景视频来源** |
| ![格陵兰冰川航拍，顶部显示地点与时间](docs/screenshots/immersive.jpg) | ![背景视频来源面板，焦点位于城市航拍](docs/screenshots/sources.jpg) |
| **常用应用** | **长按编辑** |
| ![居中的常用应用和末尾的系统设置](docs/screenshots/favorites.jpg) | ![酷喵的取消固定和移动位置菜单](docs/screenshots/edit.jpg) |
| **全部应用** | **EasyTV 直播** |
| ![全部应用网格，首行按上键返回常用应用](docs/screenshots/apps.jpg) | ![从首页直接打开 EasyTV 后的直播画面](docs/screenshots/live.jpg) |

更多实机画面见[本机记录](docs/screenshots/local.jpg)、[小米盒子伴侣](docs/screenshots/companion.jpg)和[未配置 TMDB 时的山景示例](docs/screenshots/fallback.jpg)。

## 遥控器操作

| 位置 | 按键 | 操作 |
| --- | --- | --- |
| 继续观看 | 左右 / 确定 | 浏览记录 / 打开选中的节目 |
| 继续观看 | 长按确定约 0.75 秒 | 移除本地卡片，保留平台历史 |
| 第一张卡片 | 左 | 背景原地淡出，卡片向右滑出，打开 EasyTV |
| EasyTV | HOME | 使用默认桌面版时回到轻桌面 |
| 首页 | 上 / 下 | 进入沉浸播放 / 展开常用应用 |
| 继续观看或常用应用 | 返回 | 回到继续观看第一张卡片。从常用应用返回时，该行也滚回首项。编辑时优先退出编辑 |
| 沉浸播放 | 左右 / 上 / 下 | 切换视频 / 打开设置 / 返回继续观看 |
| 沉浸播放 | 确定 | 唤出自动隐藏的项目并重新计时，两项都常显时返回首页 |
| 沉浸播放设置 | 上下 / 确定 / 返回 | 跨分区选择 / 切换并自动保存 / 回到沉浸播放 |
| 常用应用 | 左右 / 确定 / 上 | 选择应用 / 打开应用或系统设置 / 返回首页 |
| 常用应用 | 下 | 进入全部应用，在首行按上返回常用应用 |
| 常用应用或全部应用 | 长按确定 | 固定、取消固定或移动位置。移动时左右调整，确定保存，返回撤销 |

常用应用每屏最多显示六张完整卡片，包含末尾的系统设置。短列表居中，标题跟随首张卡片。超过一屏时左右滚动，两侧渐隐。固定顺序保存在电视本机。EasyTV 保留独立的直播入口，系统设置始终在末尾，两者不参与排序。

## 版本选择

原生 Android TV 应用，包名为 `com.aiyakuaile.easyhome`，两个版本共用包名和签名，不改遥控器映射。

- `launcher` 提供 HOME，成为默认桌面后由系统调起。开机完成、同包覆盖更新时也会启动历史服务，不主动打断 HDMI 或其他前台应用。
- `lean` 仅用于独立测试，不注册 HOME。**当贝已停用时，不要直接卸载轻桌面或用 lean、debug 覆盖桌面版。** 先恢复当贝并确认可以返回。

## 构建

使用 JDK 17、Android SDK 36 和仓库内的 Gradle Wrapper。设置 `ANDROID_HOME` 或在本地 `local.properties` 配置 `sdk.dir`。首次构建需要下载 Gradle 和依赖。

```sh
./gradlew :assembleLauncher :assembleLean
# 可选，构建小米盒子伴侣
./gradlew :companion:assembleDebug
```

`src/main/assets/72.mp4` 仅用于网络异常时的本地回退。公开分发前需确认素材授权或替换为可分发素材。

桌面版输出为 `build/outputs/apk/launcher/EasyHome-launcher.apk`，独立版为 `build/outputs/apk/lean/EasyHome-lean.apk`。lean 使用 R8 精简代码和资源，沿用本机测试签名，仅用于独立测试。开发调试可运行 `assembleDebug`，两者的运行时内存差异较大。安装到已选定的测试电视后，从应用列表打开「轻桌面」。直播入口需另装 EasyTV。各机器默认生成的调试密钥不同，仓库不包含原电视的签名密钥。不要卸载原包或尝试以不同签名覆盖。

## X9500G 默认桌面与恢复

覆盖更新桌面版后检查 HOME 候选，再运行 `adb shell cmd package set-home-activity --user 0 com.aiyakuaile.easyhome`。先实测 HOME 和设置正常，再按需运行 `adb shell pm disable-user --user 0 com.dangbei.TVHomeLauncher`。停用不删除当贝数据。

回退时在已连接电视的 Mac 上，从仓库根目录运行以下命令。设置环境变量 `ANDROID_SERIAL` 为目标电视序列号。使用自定义 ADB 服务端端口时还需设置 `ADB_SERVER_PORT`。

```sh
./tools/restore-dangbei.sh "$ANDROID_SERIAL"
```

脚本将当贝恢复为原始启用状态，设为默认 HOME，调起并校验解析结果。没有卸载、清数据或修改按键的操作。

## 观看记录与验收

首页显示四张完整卡片，左右滚动可查看更多。同一平台的不同节目可以同时出现，同一部剧只保留最近观看的一集。

- 在首页第一张卡片按左键，确认视频背景保持原位并淡至黑色，前景内容右移淡出后直接进入 EasyTV，无需再次按确定。
- 用桌面版时按 HOME 回到轻桌面，首页按返回应留在桌面。轻桌面离开前台时释放视频播放器。
- 打开一次轻桌面后启动本地前台服务，接收哔哩哔哩和酷喵的后续观看记录，默认桌面版重启后应自行恢复监听。独立版需要再次打开应用。腾讯使用系统 Watch Next，只有匹配到的卡片可补充广播进度。本机平台的记录不会同步到盒子。
- 时间线按观看时间降序，每个平台的同一剧集保留一项，最多 10 项。长按确定约 750 毫秒移除本地卡片，不删除视频平台的原记录。仅在平台提供有效时长和进度且达到片尾时判定完播。

## 数据边界

配对后，盒子只向配对电视提供最近节目的片名、节目 ID、集数或期号、记录时间。电视发回选定的节目 ID 和集数或期号。启用 TMDB 后，电视会向 TMDB 发送小米节目的片名进行搜索。配对密钥与 TMDB Token 均保存在应用私有目录，不需要写入源码。

首页直播入口通过系统启动 EasyTV，频道、节目单和播放均由 EasyTV 管理。轻桌面不再为此入口读取频道快照或预先拉取直播流。背景播放时不解码音轨。

## 腾讯进度验证（X9500G，2026-12-14）

- 只使用 Watch Next 中经校验的腾讯合集入口。无时间记录时打开合集。首次从轻桌面打开卡片后，在短时间窗口内将本地广播的不透明节目 ID 摘要与所选卡片关联，后续按摘要更新。首次关联依赖播放时序，立即改看其他节目有误配风险。不能导入当贝的私有历史。
- 腾讯广播提供毫秒位置和总时长。系统同一合集同集的空进度刷新不应抹掉已知位置。普通返回可触发离场广播，直接按 HOME 有时只取到上一次定期上报。
- 有有效进度时用全屏播放入口传入合集和毫秒时间。实测播放器能识别传入的进度，但画面可能从稍早的位置起播。短暂播放后退出，回传位置也可能比原卡片提前几秒。腾讯仍负责选择具体集数，跨集切换、长时间后重新播放未验证。

## 背景视频

在首页连续按两次上键打开「设置」。上方「视频来源」可分别开关各组视频，下方「设置选项」可分别将沉浸播放时的视频标题和时钟切换为「始终显示」或「自动隐藏」。清单共 **156 条**，只保存地址和标题。下表列出新安装时的默认值。

| 来源 | 数量 | 默认 |
| --- | ---: | --- |
| Apple · 风光航拍 | 41 | 开启 |
| Apple · 城市航拍 | 30 | 开启 |
| Apple · 水下 | 21 | 开启 |
| Apple · 地球 | 22 | 关闭 |
| Apple · macOS 屏保 | 42 | 开启 |

macOS 屏保收录 42 条独立的横屏 4K HEVC 风光片。播放器在解码前按时间层筛选，保留原时间戳，以 60 或 59.94 fps 播放。每 4 秒检查一次解码掉帧，单次丢失至少 6 帧且占比达到 5%，或解码器初始化或解码失败时，按当前位置重试 30 或 29.97 fps。仍然过载时，本次桌面会话跳过该来源，改播其他已启用的来源。只开启 macOS 时回退到本地短片。重新开关该来源可恢复全帧率尝试。降帧不减少网络流量，视频仍按原始码率从 Apple 服务器读取。

升级时城市航拍继承原航拍开关，之后可独立调整。已同时关闭风光、城市和水下的用户需手动开启 macOS 屏保。全部关闭后释放背景播放器，使用纯黑背景。仍可打开 EasyTV。

启用的影片混合随机排序，每次启动从头播放。沉浸模式左右切换，播放结束自动切换。进入沉浸播放时，左上标题和右上时钟随列表退场同步放大，按下键随列表缩回。自动隐藏模式下，放大完成或换片信息淡入完成后停留 10 秒，再用 600 毫秒隐去。按确定键可再次显示隐藏的项目，常显项目不受影响。底部的「↑ 设置」和「↓ 继续观看」提示始终会自动淡出。连续两次出错或缓冲超时（单次 9 秒）后循环本地夏威夷短片，60 秒后尝试恢复公网。切出桌面释放播放器并取消重试。

视频加载时先显示纯黑背景，首帧到达后用 1600 毫秒淡入视频。切片时旧画面用 1200 毫秒淡出至黑，再加载新片。淡出中连续按键只更新目标，导航可以继续操作。遮罩层位于视频和卡片之间，打开 EasyTV 前先暂停背景视频，背景原地淡至纯黑，卡片、标题和导航提示同步向右移动并淡出，耗时 680 毫秒，返回时用 320 毫秒滑回。

通过 `adb logcat -s EasyHome` 查看 `sky frame`，`loadMs` 为本次开始加载到首帧的耗时，包含播放器准备和解码，切片时不包含前一条的淡出时间。仅在回到前台后的第一条记录用 `sinceResumeMs` 衡量从 onResume 到首帧的时间。两个值均不含后续渐入时长。

部分 Android TV 缺少 Apple Root CA。应用仅为 `sylvan.apple.com` 补充 macOS 系统钥匙串中的 Apple Root CA，保留主机名及证书链校验。

- 在 [Scenery.java](src/main/java/com/aiyakuaile/easyhome/Scenery.java) 的 `FILMS` 中添加同类视频。新增来源时在 `Source` 中填写提供方、名称和默认开关，并在 [SourcePanel.java](src/main/java/com/aiyakuaile/easyhome/SourcePanel.java) 中添加对应图标。保留已有枚举名以兼容已保存的偏好。清单随应用更新。

## 常驻与恢复

在索尼 X9500G 上，轻桌面位于前台时，两次采样的界面进程与历史服务进程合计 PSS 分别约为 199 MiB 和 171 MiB（2026-12-15，使用 `adb shell dumpsys meminfo`）。这是前台内存快照，后台常驻占用需在切到其他应用后单独测量。

- 默认进程只负责前台服务、历史数据和私有 Timeline Provider。界面在 `:ui` 进程，通过非导出的 Provider 读取卡片、提交移除和选择、触发 Watch Next 查询。两个偏好文件和腾讯匹配窗口只在默认进程中读写。
- 暂停即释放播放器，停止时丢弃内存中的封面和不在使用的应用列表。取消原来的 20 秒强制退出，界面进程由 Android 按内存压力回收，无保活或唤醒。后台收到内存压力通知时清空图标和应用列表。应用缓存目录保存至多 10 张封面，一天后按需更新，解码后按卡片尺寸裁剪。
- 回到前台时一次 IPC 清除腾讯待匹配状态并获取时间线快照，后台同步 Watch Next。品牌图标异步读取，进入常用应用时提前查询列表。背景视频使用一个播放器，暂停或启动其他应用时释放。
- 验收需合计两进程 PSS，记录切出后界面 PID、视频解码器、历史服务及三条广播的状态。用 am start -W 调起轻桌面记录 TotalTime，另从系统 START 到播放器首帧计算背景等待。界面渲染用 dumpsys gfxinfo com.aiyakuaile.easyhome:ui 按动作分段重置，视频从 SurfaceFlinger 单独采样。
- 当前 X9500G 的 Watch Next 可补查腾讯卡片。酷喵的历史列表请求在普通应用实测中未收到对应回复，B 站没有发现可用的主动补查入口。与小米伴侣配对后，回到前台时会额外同步盒子记录。

## 电视存储

公网背景使用内存缓冲（目标 12 MiB），不写入视频文件。APK 内仅保留一段 11.65 MB 的离线视频。以下限制只针对应用私有目录 `cache/covers`，不包括安装包、Android 系统缓存、观看记录或绑定信息。

- 启动或回到前台时在工作线程清理过期封面和遗留临时文件，写入时按文件修改时间优先保留较新的封面。
- 缩略图最多 10 张，总文件长度不超过 2 MiB，单张不超过 256 KiB，有效期 24 小时。写入前为临时文件预留额度。
- 清理时若可用空间低于 512 MiB，移除本应用的封面缓存。写入会侵占预留空间时也停止写入。空间恢复后可按需重新缓存。

## 本地验证

在仓库根目录用 JDK 17 运行以下测试，无需连接电视。测试覆盖封面缓存边界、视频地址去重、五组来源的全部 32 种开关组合和随机播放顺序，以及加密通信的往返与拒绝错误报文测试。公网可达性、解码和第三方应用的续播行为需要另行验证。

```sh
src=src/main/java/com/aiyakuaile/easyhome
mkdir -p build/local-tests
javac -d build/local-tests "$src/CoverCache.java" "$src/Scenery.java" tools/CoverCacheTest.java tools/SceneryTest.java
java -cp build/local-tests com.aiyakuaile.easyhome.CoverCacheTest
java -cp build/local-tests com.aiyakuaile.easyhome.SceneryTest
javac -d build/local-tests link/src/com/aiyakuaile/link/Wire.java tools/WireTest.java
java -cp build/local-tests WireTest
```

## 开源项目与致谢

感谢以下项目的作者和贡献者。版本号见 [构建配置](build.gradle)。

| 项目 | 在轻桌面中的用途 | 上游许可或说明 |
| --- | --- | --- |
| [pengchujin/aerial-tv](https://github.com/pengchujin/aerial-tv) | 参考 Android TV 航拍播放体验，使用 [aerials.json](https://github.com/pengchujin/aerial-tv/blob/main/app/src/main/assets/aerials.json) 整理和核对 Apple 视频地址 | [MIT](docs/licenses/aerial-tv-MIT.txt) · © 2026 pengchujin |
| [zhongzachary/sonoma-screen-savers](https://github.com/zhongzachary/sonoma-screen-savers) | 参考屏保目录与分类，按素材 ID 匹配适合电视播放的版本 | 仓库未列出独立许可证，参见[作者的素材说明](https://github.com/zhongzachary/sonoma-screen-savers#macos-wallpapers) |
| [aiyakuaile/easy_tv_live](https://github.com/aiyakuaile/easy_tv_live) 与 [wangheng86/easy_tv_live](https://github.com/wangheng86/easy_tv_live) | EasyTV 直播应用及其适配分支。直播页使用分支的[电视图标](https://github.com/wangheng86/easy_tv_live/blob/cf3577e622827596c93950bdbed6797a793d1e82/android/app/src/main/res/drawable/easyiptv_startup_mark.xml)，仅重命名为 `easytv_mark.xml`，图形未改动 | [CC BY-NC-SA 4.0](https://github.com/aiyakuaile/easy_tv_live/blob/main/LICENSE) |
| [AndroidX Media3 / ExoPlayer](https://github.com/androidx/media) | 背景视频播放与内存缓冲 | [Apache 2.0](https://github.com/androidx/media/blob/release/LICENSE) |
| [AndroidX](https://github.com/androidx/androidx) | Core、Lifecycle、Annotation 和 ExifInterface 等基础依赖 | [Apache 2.0](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt) |
| [JetBrains/Kotlin](https://github.com/JetBrains/kotlin) | Kotlin 标准库 | [Apache 2.0](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt) |
| [Gradle](https://github.com/gradle/gradle) | 项目构建与 Gradle Wrapper | [Apache 2.0](https://github.com/gradle/gradle/blob/master/LICENSE) |

旧版直播预览使用 EasyTV 适配版的本地扩展 `LastLiveProvider`。当前左键直达功能无需这个接口。

### 视频素材来源

- **Apple Aerial** · 114 条 1080p H.264 视频的地址与 [Apple 官方清单](https://sylvan.apple.com/Aerials/resources-16.tar) 一致。另有 42 条来自 [macOS 屏保目录](https://github.com/zhongzachary/sonoma-screen-savers) 的 4K HEVC 地址。视频由 Apple 服务器提供，权利归 Apple 及相应创作者或权利人所有。APK 内的 [离线短片](src/main/assets/72.mp4) 截自[夏威夷海岸原片](https://sylvan.apple.com/Videos/comp_H007_C003_PS_v01_SDR_PS_20180925_SDR_2K_AVC.mov) 开头约 14 秒。

以上项目的许可信息仅说明相应项目的授权情况。视频、直播画面和第三方应用图标的使用条件请分别查阅原始来源。

### 小米盒子标识及封面

小米盒子卡片使用[小米官网图标](https://i02.appmifile.com/i18n/scm/favicon.png)标注播放来源。标识归小米所有。可在电视端[配置 TMDB](companion/README.md#tmdb-横版封面) 获取横版剧照，图片与元数据来自 [TMDB](https://www.themoviedb.org/)。

This product uses the TMDB API but is not endorsed or certified by TMDB.
