# 全盘检索 · Omni File Search

按条件检索**整台设备**里的文件（图片 / 视频 / 音频 / TXT / 文档 / 压缩包 / APK / EXE 等），
命中后可**看内容、看真实位置**，并选择**移到回收站（可恢复）**或**永久删除**。

手机（Android）和电脑（Windows）两端功能对齐，都是本地工具：不联网、不上传任何文件内容。

## 目录结构

```
android/            Android 端完整 Gradle 工程（Java，只依赖 appcompat + recyclerview）
  app/src/main/java/com/omni/filesearch/   源码
  app/src/main/res/                        资源、图标
release/            成品安装包
  全盘检索-1.3.apk                         Android 1.3（已签名，可直接安装）
windows/            Windows 端源码与成品
  Main.cs                                  C# / WinForms 单文件源码
  全盘检索.exe                              单文件程序（≈48 KB，无需安装；属性里可看文件版本 1.2.0.0）
  使用说明.txt
docs/               两端使用说明
```

## 两端功能对照

| 能力 | Android | Windows |
| --- | --- | --- |
| 检索范围 | 全部可读存储卷，可指定目录 | 全部磁盘或指定目录，可选包含系统目录 |
| 关键词 | 文件名 / 路径 | 文件名 / 路径 |
| 类型 | 全部 / 图片 / 视频 / 音频 / TXT文本 / 文档 / 压缩包 / APK / EXE·程序 / 其他 | 同左（安装包为 msi/apk 等） |
| 其他筛选 | 大小档 / 时间档 / 排序 | 大小档 / 时间档 / 点表头排序 |
| 预览 | 图片、视频首帧、TXT/文本前 4000 字、zip/apk 包内目录、exe/so 文件头 | 图片、TXT/文本前 6000 字、zip 条目、exe 版本与位数 + 文件头 |
| 删除 | 自建回收站（可恢复原位置）/ 永久删除 | Windows 回收站（可还原）/ 永久删除 |
| 批量 | 长按多选 | Ctrl / Shift 多选 + 右键菜单 |

## TXT 文本类说明（v1.1 起）

两端都把纯文本单独分成「TXT文本」一类，扩展名为
`txt / text / log / md / nfo / readme`；
原来的「文档」类只保留 pdf / doc / xls / pptx / json / xml / 代码等。

## Android 编译

```bash
# 需要 JDK 11+ 与 Android SDK（platform 33 / build-tools 33.0.2）
cd android
gradle assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

签名：仓库不含自签名密钥库（`android/filefinder.jks`，不入库）。
本地放了该文件就用它签名（可用环境变量 `FF_STORE_PASS` / `FF_KEY_ALIAS` / `FF_KEY_PASS` 覆盖口令），
没有该文件时自动回退到 debug 签名。

## Windows 编译

不依赖 .NET SDK，用系统自带编译器即可：

```bat
C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe /nologo /target:winexe ^
  /platform:anycpu /win32icon:icon.ico /out:全盘检索.exe ^
  /r:System.dll /r:System.Core.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll ^
  /r:Microsoft.VisualBasic.dll Main.cs
```

> 该 csc 只支持 C# 5：不要用插值字符串、`?.`、`nameof`；也没有 .NET 参考程序集，
> 所以压缩包解析是手写的（`Main.cs` 里的 ZipLite），不要引用 `System.IO.Compression`。

## 版本记录

- **v1.3** 手机端视频、音频改为**应用内直接播放**：视频用系统解码器 + 自带播放控件（暂停/拖动/全屏），音频带进度条与播放/暂停；多个播放器共用同一详情页，切走或退出自动停播释放。
- **v1.2** 修复文本预览的类型误判：`.doc / .docx / .xls / .xlsx` 等二进制文档曾被当成「文本」读，预览显示乱码
  （Android 端是扩展名子串匹配的毛病，改为按空格分隔的整词匹配；Windows 端同源判断一并收紧）。
  Windows 版补上文件版本信息（属性里可看 1.2.0.0）。
- **v1.1** Android / Windows 同步：类型筛选新增独立的「TXT文本」类；Windows 版修正 `.txt` 预览只显示信息不显示正文的问题。
- **v1.0** 首版：双端全盘检索 + 预览 + 回收站 / 永久删除。

## 自测记录（v1.3）

Windows 端实跑：造 11 个文件（png/mp4/mp3/txt/pdf/doc/zip/exe/apk/未知扩展名）后按类型逐项筛选，
命中数与类型列均正确（`.doc` 归「文档」且预览显示文档信息而非乱码、「TXT文本」只出 txt）；
「移到回收站」→ 文件进系统回收站可还原，「永久删除」→ 文件消失，列表即时刷新、状态栏显示「已删除 N 个」。
Android 端为编译 + aapt2/apksigner 静态校验通过（云主机无 KVM，未跑真机）：v1.3 已核对 versionCode=4 / versionName=1.3、签名证书与旧版一致（可覆盖升级）、dex 内含「内嵌播放中」「⏸ 暂停」等新字符串。

## 安全边界

- 只读本地文件系统，不联网、不上传内容。
- 删除是真实删除：永久删除不可恢复，操作前有二次确认；建议默认用回收站。
- 手机端个别目录（`Android/data`、`Android/obb`）属于其他应用私有空间，系统不允许读写，不会出现在结果里。
