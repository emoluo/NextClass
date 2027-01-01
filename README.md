# NextClass

[下载签名 APK](https://github.com/xzsxhcs/NextClass/releases/download/v3.1.0/NextClass-v3.1.0.apk) · [全部版本](https://github.com/xzsxhcs/NextClass/releases) · [SHA-256](https://github.com/xzsxhcs/NextClass/releases/download/v3.1.0/SHA256SUMS.txt)

开发者可直接克隆本仓库，用 Android Studio 打开项目根目录。

[English](README.en.md) · [更新记录](CHANGELOG.md) · [数据与隐私](docs/Privacy.md) · [回归测试](docs/Testing.md)

把每周的课和临时安排放到同一条时间轴上。打开「今日」就能看见正在进行的安排，切到「课表」查看下一节课和倒计时。支持 Android 8.0 及以上，界面为简体中文。

<img src="docs/Welcome.png" width="29%" alt="首次配置"> <img src="docs/Today.png" width="29%" alt="今日安排"> <img src="docs/Scale235.png" width="29%" alt="深色模式下的放大时间轴">

## 两分钟试用

1. 安装 APK 后，填写第一周的周一和常用上课时间。暂时只记个人日程可以跳过。
2. 选择「预览虚构示例」，完成引导后核对导入内容。示例从本周开始，周二有星图绘制，双周周四有模型搭建。
3. 打开「今日」，切到周二，双指放大时间轴。长按空白新建日程，长按卡片拖动调整时间，拖动右端调整结束时间。
4. 在设置中打开课程提醒。更换手机前导出完整备份。支持 [JSON 和 ICS 导入](docs/Import.md)。

日历、单双周、临时调课、待办、桌面组件和本地提醒可以离线使用。首次启动引导可从「设置 → 使用引导」重新打开。

## 可选 AI 助手

在「设置 → AI 助手」输入可信服务的 HTTPS Base URL、自己的 API Key 和模型名称。应用在基础地址后追加 `/chat/completions`，需要支持流式响应和工具调用的兼容接口。模型列表以服务商实际提供的名称为准。保存后可测试连接，可能产生费用。

试着输入「明天上午找 45 分钟复习」。检查建议是否与课程冲突，再确认写入。更换服务前请检查对话记录并重新输入密钥。

## 构建与测试

安装 JDK 17、Android SDK 35 和 Build Tools 35，配置 ANDROID_HOME，首次构建需联网下载依赖。Windows 使用 gradlew.bat。

```sh
./gradlew testDebugUnitTest assembleDebug
./gradlew -PrenderTests testDebugUnitTest
./gradlew assembleRelease
```

调试包位于 `app/build/outputs/apk/debug/`。第二条命令增加 Android 15 Robolectric 渲染、迁移和提醒测试，图片保存到 `app/build/render/`。发布构建默认未签名。需要签名时将 NEXTCLASS_SIGNING_PROPERTIES 指向仓库外的 properties 文件，包含 storeFile 的绝对路径、storePassword、keyAlias、keyPassword。请勿提交该文件或密钥库。

[MIT](LICENSE) · [第三方声明](THIRD-PARTY.md)
