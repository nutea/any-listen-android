# Any Listen Android · 非官方客户端

这是作者主要为自用开发的 Android 客户端，围绕**使用自建 [Any Listen Web Server](https://github.com/any-listen/any-listen-web-server) 管理个人本地音乐文件**这一场景，方便在手机上浏览音乐库、播放歌曲、查看歌词，以及下载后离线收听。

音乐文件由 Any Listen 服务端管理，客户端连接服务端使用这些资源，并保存需要离线收听的副本。功能取舍和维护节奏以作者的实际使用需求为主，公开源码供有相似需求的用户使用和交流。

> 本项目由作者独立开发和维护，**不是 Any Listen 官方客户端**，与官方团队不存在隶属或背书关系。应用图标来自上游，仅用于说明来源与兼容性。

## 界面预览

以下截图来自 [v0.1.5-beta.1 测试版](https://github.com/nutea/any-listen-android/releases/tag/v0.1.5-beta.1)，使用虚拟曲库、原创演示歌词、示例存储数据和服务器地址。封面由测试代码绘制。

| 音乐库 | 智能曲库 | 专辑 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/library.png" width="250" alt="常用入口和自定义歌单" /> | <img src="docs/screenshots/smart.png" width="250" alt="本机听歌统计、智能精选与搜索历史" /> | <img src="docs/screenshots/albums.png" width="250" alt="按封面浏览专辑" /> |

| 歌曲清单 | 正在播放 | 全屏歌词 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/playlist.png" width="250" alt="当前歌曲和歌单操作" /> | <img src="docs/screenshots/player.png" width="250" alt="经典封面与播放控制" /> | <img src="docs/screenshots/lyrics.png" width="250" alt="跟随播放进度高亮当前句" /> |

| 流光绸缎 | 本地音乐 | 深色主题 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/silk.png" width="250" alt="流光绸缎音波环绕圆形封面" /> | <img src="docs/screenshots/local.png" width="250" alt="存储统计、下载与缓存" /> | <img src="docs/screenshots/settings.png" width="250" alt="主题、播放页风格和存储设置" /> |

也可以查看[沉浸封面](docs/screenshots/immersive.png)和[截图生成方法](docs/screenshots/README.md)。

## 功能

| 模块 | 已实现能力 |
| --- | --- |
| 音乐库 | 我喜欢、最近播放、自定义歌单；全局／歌单范围搜索、搜索历史、拼音／首字母、下载筛选、常听／久未听／随机探索 |
| 歌曲操作 | 播放、稍后播放、队列拖动排序；联网时收藏、添加／移除／批量移动曲目、保存歌单顺序及复制歌单 |
| 播放 | 后台播放、系统媒体通知、顺序/随机/循环、进度恢复；定时停止、音频信息、均衡器、保音高倍速及桌面小组件 |
| 封面与歌词 | 八种播放页风格，含六种音波效果。支持双语、罗马音、逐字歌词、时间偏移、候选匹配、LRC 导入、本机覆盖与服务器保存 |
| 下载与离线 | 下载歌曲时一并保存服务端可提供的封面和歌词；已下载歌曲和完整的播放缓存可离线使用 |
| 本地管理 | 已下载、已缓存、任务三个标签均支持多选；批量播放、稍后播放、删除，任务批量重试、取消、移除 |
| 设置 | 歌曲自动缓存开关、存储统计、清理播放缓存，以及浅色/深色/跟随系统主题 |

播放时边读取边缓存音频，完整保存后可离线使用。音乐库通过服务端推送自动同步歌单变化，断线重连后自动补齐。已有资源在联网空闲时后台检查更新；播放或缓冲期间优先保证收听，延后执行缓存维护。更新失败时保留旧副本。关闭歌曲自动缓存不会删除已有缓存，封面与歌词仍会默认缓存；封面或歌词缺失时不影响音频播放。

## 开始使用

1. 准备 **Android 8.0 及以上**的手机，部署 Any Listen 服务，并在服务端添加自己的本地音乐文件。
2. 从 [最新正式版](https://github.com/nutea/any-listen-android/releases/latest) 下载并安装 APK，填写手机可访问的 HTTPS 服务器地址和访问凭据。当前正式版为 [v0.1.4](https://github.com/nutea/any-listen-android/releases/tag/v0.1.4)。已安装本仓库自 v0.1.1-beta.2 起发布的签名包的用户可直接覆盖升级。v0.1.0 和旧签名包需先卸载，卸载会清除应用内的下载和登录状态。签名与分发见 [发布说明](docs/RELEASE.md)。
3. 同步音乐库后即可播放；提前下载歌曲，可在断网时继续收听。

当前适配 **Any Listen Web Server v0.11.0-beta.1**，其他版本的兼容性以实际测试为准。更多操作见[使用说明](docs/USER_GUIDE.md)。

本项目不提供音乐资源或公共服务器。本地页管理的是手机上的缓存及下载副本，删除这些副本不会删除服务端的音乐文件。

## 维护与反馈

这是一个以作者自用为主的个人项目，维护重点是现有功能的稳定性，以及使用 Any Listen 管理和播放本地音乐文件的体验。

[Issues](https://github.com/nutea/any-listen-android/issues) 主要用于反馈 Bug。请尽量提供应用版本、Android 版本、服务端版本、复现步骤，以及预期和实际表现；日志与截图请先移除访问凭据等私人信息。

新功能建议可以交流，但不会作为日常维护的重点，也不承诺采纳或排期。是否实现会结合作者自身需求、项目定位和维护精力决定，反馈与修复也无法保证固定时限。

欢迎针对明确问题提交修复 PR；涉及较大功能扩展时，建议先通过 Issue 说明用途和方案，确认方向后再投入开发。构建与调试见[开发指南](docs/DEVELOPMENT.md)，页面与动效见[界面与交互约定](docs/UI_DESIGN.md)，签名与分发见[发布说明](docs/RELEASE.md)。

## 许可证与致谢

本项目**源码公开**，沿用上游的自定义许可证：**基于 AGPL v3.0，附加禁止商业使用条款**。它不是标准 AGPL，也不是 OSI 认可的开源许可证。使用、修改和分发须遵守完整 [LICENSE](LICENSE)；商业使用须取得相应权利人的明确书面许可。

感谢 [Any Listen](https://github.com/any-listen/any-listen)、[message2call](https://github.com/lyswhut/message2call) 及 Android/Kotlin 生态开发者。图标和第三方组件保留各自版权与许可，详见 [NOTICE](NOTICE) 和[第三方声明](docs/THIRD_PARTY.md)。软件许可不包含音乐、封面或歌词的授权。

Copyright (c) 2026 Any Listen Android contributors.
