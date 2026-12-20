# SenseVoice 语音识别

在「SenseVoice 资源与设置 → 识别资源」点「下载识别模型」，即可从[魔搭官方仓库](https://modelscope.cn/models/iic/SenseVoiceSmall-onnx)获取最新的量化模型，约 241 MB。安装后可离线识别普通话、粤语、英语、日语和韩语。再次点击可更新模型。

下载失败会保留原模型。手动导入的模型单独存放，重新导入即可切回。

KIGTTS的SenseVoice 语音识别独立仓库。本仓库采用 **GPL-3.0-only**，完整文本见[LICENSE](LICENSE)，来源与第三方许可见[NOTICE.md](NOTICE.md)。SDK的许可不会覆盖插件的许可。

## 构建

需要JDK17、Android SDK36、PowerShell7。克隆时获取已固定版本的SDK及共享组件，不需要克隆主程序。

```powershell
git clone --recurse-submodules https://github.com/KIGTTS/plugin-sensevoice-asr.git
cd plugin-sensevoice-asr
./gradlew.bat testDebugUnitTest assembleDebug
./Package.ps1 -SigningKey /path/to/publisher-private.der -AndroidSdk /path/to/android-sdk
```

Linux/macOS使用`./gradlew`。编译产物在`build/outputs/aar`，签名插件包在`build/plugin-packages`。发布私钥始终由维护者保管，不提交到本仓库；正式更新沿用既有发布者签名、插件ID与Appdata范围。已发布版本不可覆盖，发行新内容须增加版本号。

[SDK与接口](https://github.com/KIGTTS/plugin-sdk) · [官方源](https://modelscope.cn/datasets/LHTSTUDIO/KIGTTS-Official-Plugins)
