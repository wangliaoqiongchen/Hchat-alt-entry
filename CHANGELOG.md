# 更新日志

本仓库是 [Hchat-dev/Hchat-alt-entry](https://github.com/Hchat-dev/Hchat-alt-entry)（原 ljh520134/Hchat-alt-entry）的社区延续版。作者停更后依据 MIT 协议与作者公开声明（允许二改、只要不售卖原版）继续维护。本仓库只保留并维护 `alt-entry` 单频道。

## 5.5.7-local (2026-12-19)

面向微信 8.0.81 (3240) 的社区适配版本。

### 新增

- **适配微信 8.0.81**：防撤回提示、指定骰子结果、聊天分组（含群聊归拢）、公众号信息流/文章广告拦截、表情收藏上限、旧版聊天输入框均按 8.0.81 锚点适配，同时保留 8.0.80 兼容。（来自上游 PR #22）
- **实验功能分组**：设置页最底部新增「实验功能」分组，收录未充分验证或含外部请求的新功能，默认全部关闭、逐个手动开启。当前包含：
  - 主页侧滑栏：主页左缘横滑呼出卡片抽屉（天气/一言/黄金等卡片会从微信进程请求外部服务）；
  - 旧版服务号通知：服务号入口改走旧版模板消息「通知」列表。
- **主页侧滑栏**（实验）：移植自 ImmX `HomeSidebar`，84% 宽抽屉，支持长按编辑卡片、天气定位、钱包余额、实时黄金等卡片。
- **旧版服务号通知**（实验）：在 `startActivity` 层将 `BrandServiceTimelineUI` 入口改写为 `ChattingUI`，补 8.0.81 所需 `key_is_jump_from_brs_box` 标记。
- **快速测试构建**：`HCAT_FAST_RELEASE=true` 跳过 R8/资源压缩/release lint，方便真机快速验证；正式发布仍默认完整优化。（来自上游 PR #22）

### 修复

- **滑动手势**：8.0.81 将聊天组件管理器的组件接口由 `rb4.i1` 更换为 `po.e`，改为按候选列表依次加载匹配（`po.e` → `rb4.i1`），兼容 8.0.76 至 8.0.81。完整链路 `ChatFooter#getChattingContext → x5#a → sp5.d.c → manager#a(Class)` 已对照 8.0.81 DEX 核实。
- **自动抢红包（UI 启动路径）**：8.0.81 删除了旧启动器混淆类与 `LuckyMoneyReceiveUI`，移除 120 次反射暴力循环，改为显式 Intent 直接启动 `LuckyMoneyNewReceiveUI` / `LuckyMoneyNotHookReceiveUI`。静默拆包走 CGI 锚点（`cgi-bin/mmpay-bin/openwxhb`），不受影响。

### 验证

- 8.0.81 全部新增锚点已用 dexsql（DEX SQL 查询）逐条对照微信 8.0.81 (3240) APK 核实：骰子三入口（`m70.e#Sj` / `db2.h#a0` / `com.tencent.mm.feature.emoji.b0#ok`）、防撤回时间工具（`o61.ba#p`，oneliang 日志串唯一命中）、聊天分组点击 Helper（`z2#b`，签名吻合）、表情上限（`cs.b0#a`）、文章广告控制器（`y85.f3`）、公众号广告全套（`ky.*` / `biz.n1`）。
- 全量扫描：代码中 112 个微信明文类引用仅 15 个在 8.0.81 消失，逐个溯源确认均为字符串锚点仍命中、DexKit 动态定位自动适配的软引用，无需改码。
- `:app:testDebugUnitTest` 70 项全部通过；`assembleRelease` 构建成功。
- 部分功能（防撤回提示、指定骰子、主页侧滑栏、文章广告 8.0.81 DOM 规则）仍需真机复测，欢迎反馈 LSPosed 日志。

### 说明

- 签名证书与上游发布版不同（本地测试证书），包名 `h.Hchat` 不变；CorePatch 等工具可覆盖安装，模块配置不受影响。
- 群聊归拢与旧版服务号通知已由上游贡献者在 8.0.81 真机验证；其余适配基于静态逆向核对，未逐一真机复测的项目见「验证」一节。
