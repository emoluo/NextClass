# NextClass 3.1.0

一款离线可用的 Android 课表和日程应用。每周课程、临时调课和个人安排共用一条时间轴。支持 Android 8.0 及以上。

[下载签名 APK](./NextClass-v3.1.0.apk?raw=true) · [完整源码 ZIP](./NextClass-v3.1.0-source.zip?raw=true) · [校验值](./SHA256SUMS.txt) · [更新说明](./CHANGELOG.md) · [MIT](./LICENSE)

## 快速开始

1. 首次启动可填写第 1 周周一、教学周数和常用上课时间。跳过引导即可使用空白日历。
2. 选择手动添加、导入 JSON / ICS，或预览虚构课表。示例从本周开始，可以在周二看到星图绘制。
3. 双指缩放时间轴，长按空白处新建日程，拖动卡片右端调整时长。短日程或重叠项目以左侧色条为准。
4. 在设置里配置通知，或重新打开使用引导。卸载前请导出 JSON 备份。

AI 助手默认关闭。使用时自行填写可信的 HTTPS Base URL、API Key 和模型名。接口需要支持流式响应和工具调用。请求可能包含日程上下文，服务商可能计费。导出的日历文件为明文，不含 AI 密钥。请勿在 Issues 中分享私人课表或密钥。

## 构建

下载上方完整源码并解压，进入含 gradlew 的目录。准备 JDK 17、Android SDK 35，配置 ANDROID_HOME 后运行以下命令。

```sh
./gradlew testDebugUnitTest assembleDebug
./gradlew -PrenderTests testDebugUnitTest
```

Windows 请使用 gradlew.bat。源码内含中英文 README、应用截图、导入格式、隐私说明、回归测试和第三方许可。

## English

NextClass is an offline-first timetable and planner for Android 8+. The UI is in Simplified Chinese. The AI assistant is optional and requires your own provider credentials. Download the [signed APK](./NextClass-v3.1.0.apk?raw=true) or extract the [full Android project](./NextClass-v3.1.0-source.zip?raw=true) and open README.en.md for build instructions. Verify downloads against SHA256SUMS.txt.
