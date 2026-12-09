# 旁观者 · 微信截图判读

旁观者用 Jev 判读聊天截图里的意图、情绪、着急程度和回复建议。默认选取最新一条清晰可读的对方消息，通常位于左侧。

## 选择或分享聊天截图

在任意聊天应用里截屏，用系统的「分享」选「旁观者」并确认，或在旁观者首页点「选择聊天截图」。首次使用时粘贴 [Jev API 密钥](https://console.typesafe.ai/api-keys)。

图片会在手机上压缩成最长边不超过 1568 像素、大小不超过 300 KiB 的 JPEG，再通过 HTTPS 发送给 Jev 直接判读。结果会在一个弹窗里显示，并保存在首页的「最近一次结果」。图片判读使用 TypeSafe 的 [实验性图片接口](https://docs.typesafe.ai/images)。

## 微信自动监听

打开旁观者，点「开启截图监听」。首次开启时按系统提示允许访问所有照片及使用情况。要在微信上看到结果卡片，再允许「旁观者」显示在其他应用上层。

回到微信单聊页，关闭键盘，用系统截屏截取完整页面。此方式在手机上识字，只把判读需要的聊天文字发送给 Jev。要直接判读这张图片，可以用分享入口。

支持 Android 10 及以上。截图保存在系统相册。

## 构建

使用 JDK 17 和 Android SDK 35。

```sh
./gradlew testDebugUnitTest assembleDebug
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 许可

[MIT](LICENSE) © Nisaka520。原项目为 [JevBystander](https://github.com/Nisaka520/JevBystander)，模型由 [TypeSafe Jev](https://typesafe.ai) 提供。
