# v0.9.0 Debug 离屏回归

仅供授权的测试设备使用。测试会重启独立 Debug 进程，不打开 Activity。正式版和 Debug 主包均保持原样。若没有可用的隔离显示，可先执行这里的检查，再按[发布清单](../../docs/RELEASE.md)安排交互验收。

## 构建

从项目根目录执行 `python3 -B tools/device-check/prepare.py <新目录>`。目标应在 `lsp/` 外，使用支持执行权限的文件系统。工具复制 Gradle 项目，向副本添加测试入口和合成手势用例。进入副本配置本机 Android SDK 及适配本机架构的 aapt2，运行

```sh
gradle --no-daemon --console=plain :app:assembleDebugAndroidTest
```

## 运行和清理

1. 确认设备已安装可信的 `me.yun.usagipass.debug`（18），且没有安装 `me.yun.usagipass.debug.test`。检查构建出的测试 APK 的包名和 instrumentation 目标。用 `apksigner verify --verbose --print-certs` 验证两个包同签，核对已装 Debug 的文件摘要与构建记录一致。任一条件不符时停止。
2. 仅安装新生成的 `app-debug-androidTest.apk`，使用 `pm install -t`。在设备 shell 执行 [Android 仪器测试](https://developer.android.com/studio/test/command-line)。

```sh
am instrument -w -r me.yun.usagipass.debug.test/me.yun.usagipass.OffscreenChecks
```

3. 记录各测试项和最终结果。六项均为 `OK`、`failures=0` 且 `INSTRUMENTATION_CODE: -1` 才算全部通过。遇到错误保留失败项，不能仅凭 shell 退出码判断。
4. 无论测试是否通过，只卸载本轮新装的 `me.yun.usagipass.debug.test`，清理本轮临时副本和暂存文件。核对测试包已移除、原应用未变。

## 覆盖范围

- `switch_light` 和 `switch_dark` 在位图上测量两端描边，检查禁用点击、切换回调、选中颜色和无障碍状态。没有检查整个设置页的布局及过渡动画。
- `events_file` 在私有临时目录写入合成事件并用导出校验器检查字节及顺序。`export_invalid` 检查空文件、截断、异常格式、读取失败和超限输入。不读取既有日志，不打开系统文件选择器。
- `remote_probe` 通过框架服务读写随机临时键，在 finally 中删除。实际用户开关不变，跨进程持久化仍需另测。
- `webview_isolated` 在断网的空白系统 WebView 中运行 Debug 内的脚本。DOM、触摸、权限和剪贴板使用模拟对象，不接触真实页面或系统剪贴板。
