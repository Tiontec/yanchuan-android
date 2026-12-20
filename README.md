# 言川输入法 · Android

[免登录下载最新 APK](https://github.com/Tiontec/yanchuan-android/releases/latest/download/Yanchuan.apk) · [可选多语增强包](https://github.com/Tiontec/yanchuan-android/releases/download/voice-v1/SenseVoice.zip) · [自动构建](https://github.com/Tiontec/yanchuan-android/actions)

Android 8.0 起，支持 ARM32、ARM64 和 x86_64。当前是测试构建，使用 CI 的临时签名。若提示签名冲突，请先另存短语和需要保留的日记，再卸载旧版，安装后重新启用。卸载会清除本地数据。正式分发前需配置持久签名。

## 快速开始

打开言川，启用输入法、切换到言川、允许麦克风。点击首页试写框或聊天输入框，直接点键盘「语音」，再点「完成」，也可以长按语音松开结束。右上角「收起」隐藏键盘。切换输入框会中止当前听写，避免写入其他应用。希望保留整句时请先点完成。

### 没有系统语音服务也能用

- 普通话和英文已随包安装，默认普通话。言川直接采集 16 kHz 单声道 PCM，使用 sherpa-onnx Zipformer 在手机上流式解码，不依赖 Android SpeechRecognizer、Google 服务、VPN 或在线账号。输入框支持组合文本时会原位更新。首字、修正频率与准确率取决于声音、手机及编辑器。
- 初次用建议试普通话，低内存机优先保持默认。暂停停止麦克风采集，继续可恢复。连续模式在停顿时分句，长句也会分段。只回改未提交的片段。可选停顿结束、句首语气词整理、数字串转换和语音指令。命令需单独说出「换行」「分段」「删除上一句」。指令默认关闭。
- 手工添加的拼音词条可选用于本机普通话热词增强，最多 64 个词，每个 2–10 个模型支持的汉字。不会把词库发给云端。
- 可选增强包 SenseVoiceSmall 约 155 MB，支持粤语和中英日韩混合校准。选择该模式后，由普通话模型先预览，停顿时再用增强模型重识别整段，前期预览可能与最终结果相差很大。运行内存需求明显高于普通话。可下载或从本机导入原始 ZIP，导入时校验模型和词表 SHA-256。手机空间不足或增强包下载失败，不影响内置中英文。
- 云端是可选项。使用阿里云百炼 Qwen3-ASR-Flash-Realtime，需自行持有对应地域开通权限的 API Key，部分账户还需业务空间 ID。北京和新加坡凭据分开保存。保存密钥后仍需选择线路并同意联网。自动模式用先就绪的已授权线路发送本句，不同时向两个区域发送音频。音频可能跨境和产生费用。网络故障、服务拒绝或超时使用同步运行的本地结果，下一句再选路。不会改变系统代理或 VPN。没有授权时仅本地运行。
- 选中文字后可在「更多」请求润色、翻译、回复。显式确认后向对应地域的百炼 qwen-plus 发送选中文字，自动模式有北京授权时优先北京。再次点击「替换」才应用。应用不含共享 API Key。真实云服务可用性取决于地域、账号和网络。

### 手写与键盘

手写区左下角切换连写、叠写、竖写。「连写」支持一行多个字和连笔，字间稍留空，停顿后上屏，或点候选和完成。「叠写」在同一位置写，短暂停顿让上一字上屏后再写下一个。「竖写」从上往下，字间留白。「展开」增加书写高度。潦草、粘连、重叠、上下结构的分割可能不准，设置中可以改为手动选字。识别使用本机 PP-OCRv5 移动端行识别和笔画候选。

全拼、九键、英文、数字符号、模糊音、个人词库、单手、主题、滑动空格移光标。仅点开剪贴板时读取。可固定到短语，或打开临时历史，保留最近 8 条非敏感短文本，最后一次记录约 5 分钟后清空。新闻在浏览器打开中国新闻网。

### 运行日记

首页点「运行日记」，或在键盘「更多 → 日记」。复现问题后可点「复制全部」或「下载全部」。Android 10 以上保存到下载目录，旧系统使用系统文件选择器。仅主动导出的 TXT 会出现在公共目录，请核对后分享。可以关闭或清空本机日记，已导出的文件需单独删除。

本地日志采用两个轮换文件，每个约 80 KB。记录机型、系统、时间、功能动作、操作计数、模型启动、首字延迟、线路切换和异常类型等。不会主动记录按键内容、录音、识别正文、剪贴板正文、密钥或聊天对象，不自动上传。原生崩溃或系统强杀可能只留下中断之前的记录。Android 11 以上尝试在下次启动时补充进程退出原因。

## 构建与测试

JDK 17、Gradle 8.9、Android SDK 35。先执行 `tools/assets.sh` 下载并校验模型与 sherpa-onnx AAR，再运行 `gradle --no-daemon assembleRelease`。测试音频按工作流复制到 androidTest/assets，使用 Android API 31 x86_64 模拟器运行 `tools/device.sh`。主分支推送会自动构建、运行设备测试并发布至 Releases，匿名下载比对最新 APK。测试音频只用于设备测试。

## 来源和许可

- [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 与 icefall Zipformer zh-14M、en-20M，Apache 2.0。
- [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) 和 [RapidOCR](https://github.com/RapidAI/RapidOCR)，Apache 2.0。ONNX Runtime 采用 MIT 许可。
- 可选 [SenseVoiceSmall](https://github.com/FunAudioLLM/SenseVoice) 来自阿里巴巴 FunAudioLLM，由 k2-fsa/sherpa-onnx 转换。使用前请阅读随附 FunASR 模型许可。
- assets/words 来自 jieba 0.42.1 和 pypinyin 0.55.0，MIT。assets/ink 为 [Make Me a Hanzi graphics.txt](https://github.com/skishore/makemeahanzi) 归一化笔画采样，沿用 Arphic Public License。许可随 assets 分发。tools/prepare.py 在含 dict.txt 与 graphics.txt 的目录运行可重建这两项。
