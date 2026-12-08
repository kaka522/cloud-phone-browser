# Cloud Phone Browser

一个 **21 KB** 的极简 Android 浏览器，专为 **redroid 云手机**准备。

## 为什么写这个东西

在 redroid（Android 12 / x86_64）上跑 Chromium 系完整浏览器（Chrome、Cromite 等）会一启动就崩：

```
E chromium: [ERROR:base/memory/platform_shared_memory_region_android.cc:31]
            SharedMemoryRegionGetProtectionFlags failed: Inappropriate ioctl for device (25)
E chromium: [ERROR:components/history/core/browser/history_service.cc:1551]
            HistoryService::Init() failed by way of VisitDelegate::Init failing
```

容器里缺少对应的 ashmem / 共享内存支持，进程直接死掉。而系统 WebView（`com.android.webview`，Chromium 109）在同样的环境里是正常的，所以这里做了一个"WebView 外壳"浏览器：只负责 UI 和导航，渲染交给系统 WebView。

## 功能

- 多标签页：独立 WebView 实例，后台保留状态，返回键先退网页再关标签
- 书签：收藏 / 列表 / 长按删除，存 SharedPreferences，重启不丢
- 浅色工具栏，白底圆角地址栏（深色底在低亮度屏幕上不好读）
- 地址栏双击全选，聚焦即全选，方便直接输入
- 只放行 `http` / `https`，`baiduboxapp://`、`intent://` 等一律忽略，不会白屏或跳出
- 输入含点的字符串自动补 `https://`，否则按关键词走百度搜索
- 无第三方依赖，无 AndroidX

## 构建

需要 JDK 8 + Android SDK（platform 28 / build-tools 28.0.3）：

```bash
export ANDROID_HOME=/path/to/android-sdk
gradle assembleDebug        # 本仓库用 gradle 4.10.1 + AGP 3.3.1 验证过
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

产物在 `app/build/outputs/apk/debug/app-debug.apk`。

## 截图

| 浏览 | 标签 | 书签 |
| --- | --- | --- |
| ![browse](docs/screenshots/browse.png) | ![tabs](docs/screenshots/tabs.png) | ![bookmarks](docs/screenshots/bookmarks.png) |

## 说明

- 包名 `com.doubao.minibrowser`，应用名 `LightBrowser`。
- 渲染引擎是设备自带的系统 WebView，其版权与许可证归 Chromium 项目所有；本仓库只包含外壳代码。
- 只在 redroid Android 12（x86_64，720x1280，软件渲染）上实测过。

## License

MIT

## LAN / self-hosted devices (v1.2)

Address-bar input is normalised in a LAN-friendly way, because most self-hosted
boxes do not serve HTTPS on the port you actually need:

| you type | loaded as |
| --- | --- |
| `192.168.1.15` | `http://192.168.1.15` (private IP -> http, then follow the 302 the box sends) |
| `192.168.1.15:5666` | `http://192.168.1.15:5666` (any `host:port` -> http) |
| `nas.local` | `http://nas.local` |
| `github.com` | `https://github.com` |
| `how to install apk` | Baidu search |

Fixes behind this:

- **Auto https -> http fallback.** If an `https://` URL fails to load, it is retried once over
  `http://` (tracked per host, no loops). Browsers that always prepend `https://` are the reason
  `http://ip:5666` used to be unreachable.
- **Self-signed certificates.** `onReceivedSslError` used to cancel silently (white screen).
  Private addresses are now accepted automatically, public ones ask first.
- `MIXED_CONTENT_ALWAYS_ALLOW`, and the soft keyboard now hides after navigating.

Known limitation: fnOS (FeiNiu) serves HTTP on 5666 and HTTPS on 5667, and port 80 has a 302 to
5666 — so a bare IP works, but only if the browser starts with `http://`.
