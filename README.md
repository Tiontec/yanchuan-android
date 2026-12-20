# 言川输入法 · Android 0.1

[免登录下载最新安卓测试版 APK](https://github.com/Tiontec/yanchuan-android/releases/latest/download/Yanchuan.apk)

Android 8.0+ 早期测试版。打开言川，启用并切换输入法，允许录音。在下方试写框或聊天输入框点「语音」，再点「结束」请求最终结果。系统检测到停顿也可能提前结束。请先在非敏感文本中测试。

- 设备端语音默认开启，要求 Android 12+ 且手机提供对应的本地识别服务和语言模型。可在设置切换到系统服务，可能联网处理音频。普通话、英文、粤语为请求语言，实际支持由设备决定。言川没有自带语音包。缺少系统识别服务时语音不可用。
- 中间结果通过 Android composing text 更新，结束时提交。取决于识别服务是否返回中间结果和编辑器是否支持组合文本。切换输入框结束会话。输入法不保存录音，不主动收集输入记录。不要在听写期间移动光标。
- 全拼、九键按词输入，候选横滑，空格选首项。支持平翘舌兼容、英文、数字符号、常用表情、空格滑动移光标。手写按标准笔顺逐笔写一个汉字，点候选或停顿上屏，再接着写下一个；展开可加大书写区。
- 更多包含当前剪贴板粘贴、手工保存的本地短语、浏览器打开中国新闻网、切换键盘及编辑器撤销。设置提供配色、大小、单手和手写延时。语音整理仅有句首语气词和句尾标点规则。

## 构建

JDK 17、Gradle 8.9、Android SDK 35。运行 `gradle --no-daemon assembleDebug`。GitHub Actions 在主分支推送或手动运行后上传 Yanchuan-Android-apk。调试签名可能随构建变化，换签安装需先卸载旧版，会丢失本地设置。

## 数据与测试

assets/words 来自 jieba 0.42.1 词频和 pypinyin 0.55.0 注音。assets/ink 为言川修改的归一化笔画采样，源自 [Make Me a Hanzi graphics.txt](https://github.com/skishore/makemeahanzi)，衍生笔画数据沿用 Arphic Public License。许可及来源随 assets 分发。tools/prepare.py 在含 jieba dict.txt 与 graphics.txt 的目录运行可重建两项。运行 tools/Check.java 需与 Engine.java 一同编译，以 assets 为工作目录。

## 后续计划

优先真机验证中间结果时延、回改、内存和功耗，再加入独立离线包与方言、流式云端服务、多字连笔叠写、长时间听写及语音编辑。其余计划包括可关闭的润色翻译、个人热词、剪贴板固定及历史、更多主题与无障碍选项。当前版本未实现这些计划项。
