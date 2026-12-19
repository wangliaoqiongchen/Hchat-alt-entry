# 8.0.81 逆向参考（dexsql 查询结论沉淀）

本文沉淀社区适配微信 8.0.81 (3240) 过程中用 dexsql 核实过的锚点与结论，避免重复查询。基线对照版本为 8.0.76 (3140，社区确认全功能正常的最后版本)。查询时间：2026-12-19。

## 已核实可用的 8.0.81 锚点

### 聊天分组（conversationgroup）

- `ConversationClickHelper`：字符串 `MicroMsg.ConversationClickHelper` 在 8.0.81 唯一命中
  `Lcom/tencent/mm/ui/conversation/z2;->b(Landroid/app/Activity;Landroid/view/View;Lcom/tencent/mm/storage/m4;ILcom/tencent/mm/ui/conversation/u2;)Z`
  （静态、返回 boolean、5 参：Activity/View/storage 行/int/回调）。8.0.76 对应为 `u2#b(...k4...)`，行对象类每版漂移，签名校验器不写死。
- 8.0.81 首页行包装类 `zt5.a0`，会话存于 `com.tencent.mm.storage.*` 嵌套字段，点击/长按解析需递归读取。

### 防撤回（antirecall / WeChatLocalMessageApi）

- 系统消息时间工具：字符串 `[oneliang] fix recv msg db create time, last:%s` 在 8.0.81 唯一命中
  `Lo61/ba;->p(Ljava/lang/String;J)J`（静态 `(String,long)->long`）。8.0.76 为 `Le01/x9;->m`，8.0.80 为 `w41.ba#o`——类名每版漂移，必须走字符串锚点动态定位。
- 8.0.81 的 `message.createTime` 为毫秒；防撤回提示插入成功后需延迟约 350ms 重建 `ChattingUI` 让 MVVM 列表重读。

### 指定骰子（gameemoji）

三条发送入口在 8.0.81 均存在且签名 `void(String, EmojiInfo, ...)`：
- `Lm70/e;->Sj`（4 参：String, EmojiInfo, i9, MsgIdTalker）
- `Ldb2/h;->a0`（5 参：String, EmojiInfo, i9, af5.d, I）
- `Lcom/tencent/mm/feature/emoji/b0;->ok`（6 参）
8.0.80 为 `j60.e#Fj` / `i82.h#Z` / `b0#Vj`；8.0.79 为 `c60.e#zj` / `q72.h#Y` / `b0#Pj`。只 hook 单条会失效。

### 表情收藏上限（emojilimit）

- 字符串 `CustomEmojiMaxSize` 在 8.0.81 唯一静态命中 `Lcs/b0;->a()I`（public static，返回 int，无参）。
- 8.0.76 中该字符串命中 `Ljr/z;->a()I`（76 的 `tr.a0` 不是上限 getter，注意不要按类名猜）。

### 旧版聊天输入框（legacychatinput）

- 8.0.81：配置管理类 `cs.b0`（同表情上限类），基类/布局链经 `LegacyChatInputPolicy` 版本表切换；`tc2.e` 在 8.0.81 已不存在。
- `com.tencent.mm.repairer.config.chatting.RepairerConfigInputBarVoiceInput` 在 8.0.81 仍存在（明文类）。

### 公众号信息流广告（subscribe）

8.0.81 版本表（`SubscribeAdsHostPolicy`）全部核实存在：
- JNI 桥：`com.tencent.wechat.mm.biz.n1`，方法 e/f/g/h 返回 boolean（8.0.80 为 `biz.m1`）
- 卡片列表：`Ldy/e;->Sj(I)Ljava/util/List;`
- 广告卡服务：`Lky/p0;` 的 `jk()Z` / `kk(J,String,String)V` / `qk(I,String)V` / `sk(String,String)V` / `Zj(I)Lky/i1;`
- 基类：`Lky/w1;` 的 `hk()Z`（静态 `Rj`）
- 事件出口：`Lky/i1;->G1(String,String)V`，兜底 `Lbw0/i;->G1`
- 取数/帧任务：`Lky/m0;->run()V`、`Lky/v1;->run()V`
- ZIDL 明文类 8.0.81 未变：`com.tencent.wechat.mm.biz.ZIDL_fvl8iIsEB`、`com.tencent.wechat.mm.finder_box.ZIDL_ql26v1FcB`
- 8.0.76 实际服务类为 `Lfx/f0;`（构造串 `MagicAdBrandService`），证明这些类名逐版漂移、版本表方案必要。

### 公众号文章广告（articleads）

- 控制器：8.0.81 为 `Ly85/f3;`（构造含 `MMWebView`，3/5/7 参三个重载）；8.0.80 为 `com.tencent.mm.plugin.webview.core.f3`；8.0.76 同 80。
- `com.tencent.mm.ui.widget.MMWebView`、`com.tencent.mm.plugin.webview.ui.tools.WebViewUI` 明文类稳定。

### 滑动手势（swipequote）

- 旧版引用组件接口：8.0.76 为 `rb4.i1`（8.0.81 已删除该类）；8.0.81 组件管理器为
  `Lcom/tencent/mm/ui/chatting/manager/c;`，其 `a(Class) → po.e`。
- 完整链路：`ChatFooter.getChattingContext() → com.tencent.mm.pluginsdk.ui.chat.x5#a() → sp5.d`（字段 `c` 为 manager）→ `manager#a(Class)`。
- `po.e` 为接口（access 1537），136 个实现类；`rb4.i1` 修复方式为按候选列表 `["po.e","rb4.i1"]` 依次加载。
- 原生引用方法：字符串 `invalid quote msg id:%s` 在 8.0.81 唯一命中 `ChatFooter;->v2(String,J,Laf5/i;)V`，与 `isNewQuoteCandidate`（(String,long,Object)→void）匹配。注意 DEX 中完整串带 `:%s`，DexKit `usingStrings` 是子串匹配所以代码里的 `invalid quote msg id` 可命中。
- `ChatFooter#setMsgQuoteRlVisibility(I)` 在 8.0.81 仍存在；`ChatFooter` 明文类稳定（superclass 链不变）。
- 刷新方法 `M0()V`：8.0.81 相册组件包内命中 `com.tencent.mm.ui.chatting.component.me`（引用组件，含 `ChatFooter` 字段 e 与两个 long 字段 D/F）。

### 自动抢红包（payment）

- 静默拆包类定位不受影响：字符串 `cgi-bin/mmpay-bin/openwxhb`（8.0.81 完整串为 `/cgi-bin/mmpay-bin/openwxhb`，DexKit 子串匹配可命中）。
- UI 启动路径：8.0.81 删除旧启动器（76 的 `nk4.l`/`qm4.l`/`um4.l` 等 10 个混淆类只有 3 个还在，且不再有 `A~D(Context,String,String,Intent)` 签名的静态方法）；`LuckyMoneyReceiveUI` 已删除，`LuckyMoneyNewReceiveUI` / `LuckyMoneyNotHookReceiveUI` 仍在且有 `onCreate(Bundle)`。修复方式：显式 Intent + `setClassName` 直启。
- 接收页 Intent key `key_native_url`、`key_way`、`scene_id` 在 8.0.81 各接收页 onCreate 仍读取。
- `MMApplicationContext` 类在 8.0.81 已删除，但日志串 `MicroMsg.MMApplicationContext` 仍命中 `Lcom/tencent/mm/sdk/platformtools/y2;`；`getSharedPreferences` 兜底走宿主 Context 即可。

### 自动勾选原图（autooriginal）

- 8.0.81 聊天发图先经 **`GalleryEntryUI` 中转**：`onResume()` 打日志 `doRedirect %s`，读取 `query_source_type` / `GalleryUI_ToUser` / `key_send_raw_image` / `GalleryUI_FromUser` / `key_is_raw_image_button_disable` / `key_force_show_raw_image_button` / `max_select_count` 等 32 个 key 后重建 Intent 透传到相册页。
- 该中转页 8.0.76 也已存在（同结构），但 76 旧路径直接进 AlbumPreviewUI 仍生效；8.0.81 必须同时 hook `GalleryEntryUI.onResume` 在转发前写入 `key_send_raw_image=true` + `send_raw_img=true`。
- 相册页 `AlbumPreviewUI` / `ImagePreviewUI` 明文类与 `onCreate(Bundle)` / `initView()` 在 8.0.81 仍稳定；`AlbumPreviewUI.initView()` 读 `key_send_raw_image` 和 `send_raw_img`。
- 新版多选相册 `MediaTabPickerUI`（gallery.picker.tab 包）不读 `send_raw_img`，未适配。

### 朋友圈（moments / sns）

- `enableFlutterSNSPage` 字符串在 8.0.81 唯一命中 `Lhn4/b;->c()Z`（无参返回 boolean，isEnableFlutterSnsPageMethod 校验器匹配）。
- SnsInfo 存储层：`getSnsInfoStorage` 字符串在 8.0.81 唯一命中 `Lcom/tencent/mm/plugin/sns/model/m4;->Fk()→f2`；`getCursorByUserName` 命中 `f2;->F3(Z,String,I,Z,String,II)Cursor`；`getAdCursorForTimeLine` 命中 `f2;->n2(String,II)Cursor`；`replaceUserBySnsId` 命中 `f2;->r5(J,SnsInfo)Z`；`getCDAboveIncludeSeq` 命中 `f2;->u3(String)String`。全部落在新存储类 `Lcom/tencent/mm/plugin/sns/storage/f2;`（76 的 `SnsInfoStorage` 已被 `f2` 取代，字符串锚点+包名前缀校验器自动适配）。
- rawQuery 锚点命中 `Lcom/tencent/mm/plugin/sns/storage/q2;->C(String,[String)Cursor`（q2 为新 SnsSqliteDB 等价物）。
- 媒体下载：`addDownLoadSns` 命中 `sns/model/n0;->g(...)`（7 参 boolean 版本与 isImageDownload 匹配）；`getSnsDownManager` 命中 `m4;->Ck()→n0`；`getSnsVideoService` 命中 `m4;->Pk()→z7`；`addSnsVideoTask` 命中 `z7;->m(...)`（7 参 boolean，isVideoDownload 匹配）；`getSnsVideoFullPath have flag` 命中 `q7;->o(String,tu4)String`；`isDownloadFinish` 命中 `q7;->w(String,tu4)String`。`sns.model.` 包名前缀校验器全部自动适配。
- 本地媒体：`getAccSnsPath` 命中 `m4;->Yj()String`；`getMediaFilePath` 命中 `sns/model/g6;->d(String,String)String`（`SnsPathHelper` 类已不存在，锚点+签名自动适配）。
- 时间线：字符串 `com.tencent.mm.plugin.sns.ui.SnsTimeLineBaseAdapter` / `SnsSelfAdapter` 仍存在于 DEX（类本体已删，但内部类 `$1`~`$14` 等还引用这些字符串），`createView`/`measure`/`getItem` 组合锚点可定位；新版 item 类为 `fp4.o2`（superclass `fp4.d2` → LinearLayout），`measure` 锚点命中 `fp4.o2;->d(p16.s0,lp4.b,I)Z` 与 `isImproveTimelineBindMethod`（View 子类、(?,?,int)→boolean）匹配。
- `SnsTimeLineUI` / `ImproveSnsTimelineUI` / `SnsUserUI` 明文 Activity 在 8.0.81 仍在；`SnsRouter`、`SnsSqliteDB`、`SnsInfoStorage`、`SnsSelfAdapter`、`SnsTimeLineBaseAdapter`、`ImproveTimelineItemMeasure`、`sns.model.SnsCore/DownloadManager/SnsVideoService/SnsPathHelper/SnsVideoLogic`、`MMApplicationContext` 类本体均已删除，全部依赖字符串锚点自动适配（这是 15 个消失类的完整清单）。
- `MvvmSelectContactUI` 已删除（转发限制的 CONTACT_PAGE_CLASSES 是列表型引用，`mapNotNull` 容错自动跳过）；`MvvmContactListUI` 仍在。旧版设置页 `plugin.setting.ui.setting.SettingsUI` 已删除（合并进 setting_new），双类容错。
- 钱包：`com.tencent.mm.wallet_core.model.j1` 与 `m1` 在 8.0.81 均存在，`j1#i(v3,Object)→Object` 与侧滑栏 `walletBalanceFen` 链匹配；`USERINFO_NEW_BALANCE_LONG_SYNC` 字符串存在；`com.tencent.mm.plugin.wxpay.g`、`dn5.n0`、`ni5.n0` 均存在。

## 明文类引用全量核查结论（112 个）

代码中引用的 `com.tencent.mm.*` 明文类 112 个，8.0.81 中 **97 个仍在**，15 个消失的已在上面列出。消失类全部属于：SNS 存储层重构（`f2`/`q2` 取代旧类）、旧设置页合并、`MMApplicationContext` 下沉到 `y2`、`MvvmSelectContactUI` 下线、`SnsRouter` Flutter 化。无一个导致硬崩溃，全部被字符串锚点+签名校验器+列表容错消化。

## dexsql 使用要点（本机实际踩过的坑）

- `methods` 表列名是 `descriptor`（类描述符）/`name`/`return_descriptor`/`param_descriptors`/`access_flags`/`param_count`，不是 `class_descriptor`；`classes` 表是 `descriptor`/`superclass_descriptor`/`interface_count`。`method_strings` 是宽视图（method/method_class/method_name/value）。
- 查接口实现：`classes JOIN class_interfaces ON file_id+class_idx`，接口列是 `interface_descriptor`。
- access_flags：接口 512 位置位（1537=interface+abstract）；字段查 `fields` 表（class_descriptor/type_descriptor）。
- 字符串查询先 `strings`（value 列）确认存在，再 `method_strings`（value 直接可查）找引用方法；`method_strings` 的 value 不含 `%s` 后缀差异不影响（DexKit usingStrings 是子串语义）。
- offset 分页必须带 ORDER BY 或用精确 WHERE（大表 offset 会重算，查询超时会**关闭整个 dataset**，需要重新 open_dataset）。
- 双开数据集对比两版本可行（dataset-1/2/3…），注意 close_dataset 释放。

## 版本漂移规律（适配新版本的检索策略)

1. 明文 UI 类（`*UI`）、protobuf、storage/emotion 包：跨版本稳定，优先直接查类是否存在。
2. 混淆业务类：**必然逐版漂移**（f0→wx.p0→ky.p0；e01.x9→w41.ba→o61.ba；u2→z2）。不要硬编码，用日志串/常量串锚点 + DexKit 动态定位，校验器只看包名前缀、静态性、参数签名。
3. 字符串锚点是最可靠的跨版本资产：oneliang 时间串、MagicAd 系列串、invalid quote、getSnsInfoStorage、enableFlutterSNSPage、CustomEmojiMaxSize、CGI 路径——76/80/81 三版全部命中。
4. Intent extra key（`key_send_raw_image`、`GalleryUI_ToUser` 等）跨版本稳定。
