# Yousj Nrfr

简洁版 SIM 国家码 / 运营商修改工具（Android 8.0–17），通过 Shizuku 免 Root 修改
SIM 国家码与运营商信息，解决 TikTok 等应用的「无网络连接」地区检测，不用拔卡。

包名 `cc.yousj.nrfr`，纯原生 Java，APK 约 120KB，无 Gradle。

## v1.2.0 更新

- **双卡同步默认开**：一次设置，两张 SIM 卡同设置同时生效，自检逐卡对比读数；
  关掉同步才只改选中的一张。还原 / 关闭总开关时双卡都清。
- **地区伪装总开关**：首页状态卡内。关掉即清空全部覆写恢复真实 SIM 信息，
  地区 / IP 联动 / 高级设置置灰，状态持久化；关着开机不提醒重新应用，
  Shizuku 就绪后自动清掉残留覆写。打开开关即启用并应用当前选择。

## v1.1.0 更新

- 夜城双页签界面（首页 / 通用），信息架构参考 GlobalKit，视觉为 Yousj 夜城
  （暖墨黑 + 琥珀），可切浅色。
- 地区伪装加城市预设与 GPS 坐标记录；IP 国家联动（按出口 IP 自动匹配国家）。
- 当前伪装值读数：SIM / 网络国家码、运营商、语言、时区、GPS 预设；
  IMSI / ICCID / IMEI 无 root 读不到，如实标注不可读。
- 配置方案保存 / 切换 / 删除，导出 / 导入 JSON（剪贴板）。
- 重启失效提醒：开机通知点开一键重新应用；应用后自检对比期望与实际读数，
  失败分层显示。隐藏桌面图标、重置全部设置。
- 彩蛋：连点首页盾牌 5 次，皮蛋小游戏「喂皮蛋」。
- 没 root / Xposed 做不到的注入类功能（去广告、无水印下载、评论翻译、倍速、
  循环、图集 / 音频下载、界面净化、跳过登录）不做，不放假开关。

## 用法

1. 安装并启动 [Shizuku](https://github.com/RikkaApps/Shizuku)（无线调试或电脑 ADB 激活）。
2. 打开本应用：检测到 Shizuku 运行后会**自动弹出授权申请**，点「允许」即进入设置页；
   Shizuku 没运行时页面会提示并持续检测，你一启动 Shizuku 它就自动弹申请。
3. 地区伪装总开关保持打开（双卡同步默认开，一次设置两张卡）→ 选择国家码 → 运营商（美国 / 日本 / 新加坡 / 香港等 15 个地区预设），
   点「保存生效」。页面下方有当前读数（国家码 / SIM 运营商 / 网络国家码），可直接验证。
4. 点「还原设置」恢复原始配置（首次应用前会自动备份原始 MCC/MNC 与运营商名）。
5. 改完建议开关一次飞行模式，或重启目标应用再看。

## 原理

与直接在 shell 里跑命令不同，本工具走的是「Shell 身份委派 + 进程内隐藏 API」通道：

1. 经 Shizuku 的 Binder 封装以 Shell 身份调用
   `IActivityManager.startInstrumentation`（`INSTR_FLAG_NO_RESTART` 免重启），
   在本应用进程内拉起 Instrumentation。
2. Instrumentation 内调用 `startDelegateShellPermissionIdentity`，
   把 Shell 权限身份委派给本应用 UID。
3. 以该身份分三层覆写：
   - `ITelephony.setCarrierTestOverride`：覆写 SIM 的 MCC/MNC 与 SPN/PNN
     （只改这三项，不动 IMSI/ICCID/APN）；
   - `CarrierConfigManager.overrideConfig`：覆写 `sim_country_iso_override_string`
     国家码、运营商名、PNN/OPL、SPDI/EHPLMN 与防漫游配置
     （Android 15+ 系统限制持久化覆写，自动降级为运行时覆写）；
   - `ITelephony.setOperatorBrandOverride`：覆写网络显示品牌名。
4. 执行完 `stopDelegateShellPermissionIdentity` 归还身份，并回读读数验证。

## 注意

- **重启手机后覆写失效**（Android 15+ 运行时覆写），重新打开本应用点一次「保存生效」即可。
- 基站广播的网络国家码（netIso）由物理信号塔决定，本工具改不了；
  如需连基站项也清零，开启飞行模式 + Wi-Fi。
- 修改的是系统对应用报告的 SIM 信息，不改变真实入网与计费；
  请勿用于违反运营商条款或当地法规的用途，后果自负。

## 编译

需要 JDK 11+ 与 Android SDK build-tools（aapt2 / d8 / apksigner）：

```bash
bash build.sh
```

脚本默认读取 `ANDROID_SDK`、`KEYSTORE`、`PASS_FILE` 环境变量，
产物为项目根目录下的 `YousjNrfr-v<版本>.apk`。

## 开源致谢与许可

本项目为独立重写的简洁版，核心思路源自开源项目，特此致谢：

- [Ackites/Nrfr](https://github.com/Ackites/Nrfr)（原作者 Antkites，Apache-2.0）——
  首创免 Root CarrierConfig 修改 SIM 国家码方案；
- [ken-0819/NRFR-Pro](https://github.com/ken-0819/NRFR-Pro)（Apache-2.0）——
  Android 14–17 适配与 Shell 身份委派通道的参考实现；
- [RikkaApps/Shizuku-API](https://github.com/RikkaApps/Shizuku-API)（MIT）——
  内嵌的 Shizuku 客户端代码（`src/rikka/`、`src/moe/`）；
- [LSPosed/AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass)
  （Apache-2.0）—— 内嵌的隐藏 API 豁免代码（`src/org/lsposed/`）。

本项目以 [Apache License 2.0](LICENSE) 开源，第三方组件许可见 [NOTICE](NOTICE)。
