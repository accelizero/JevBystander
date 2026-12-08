# 旁观者 · 微信截图判读

在 Android 手机上截取一张微信单聊截图，旁观者会识别对方最近一条可见消息，交给 Jev 判读意图、情绪、着急程度和回复建议。

## 使用方法

1. 打开旁观者，点「开启截图监听」。首次使用时，粘贴 [Jev API 密钥](https://console.typesafe.ai/api-keys)，按系统提示允许访问所有照片及使用情况。要在微信里看到结果卡片，允许「旁观者」显示在其他应用上层。允许通知后，可以在通知栏停止监听。
2. 回到微信单聊页，关闭键盘，用手机的系统截屏功能截取完整页面。完整结果会在一张卡片上弹出，可点「关闭」，也会保存在旁观者首页的「最近一次结果」里。

支持 Android 10 及以上的竖屏微信单聊。请确认系统截屏里有清晰的聊天文字。

旁观者用使用情况权限确认截图时微信处于前台。图片在本机识别，判读所需的聊天文字通过 HTTPS 发送给 Jev。截图保存在系统相册，最近一次判读结果保存在手机上。

## 构建

使用 JDK 17 和 Android SDK 35。

```sh
./gradlew testDebugUnitTest assembleDebug
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 许可

[MIT](LICENSE) © Nisaka520。原项目为 [JevBystander](https://github.com/Nisaka520/JevBystander)，模型由 [TypeSafe Jev](https://typesafe.ai) 提供。
