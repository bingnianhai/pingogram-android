# Stage 10.0：两轮审计全修（分支 fix/audit-all-20261231）

日期：2026-12-31。特皮决定：保修起见，先创分支然后全修。main 不动，未推送，待核报告后推分支 CI。

## 基点与回退点

- 本地分支 `fix/audit-all-20261231`，基点本地 HEAD `b1d4046`（Stage 4.0，detached）；工作树在创分支时即 9.8 现状（远端 main `797eb420` 内容，483 个文件与本地旧 HEAD 不同，属既有状态非本次改动）。
- 本次改动以创分支时全仓哈希基线对账：改 324 文件、新增 2（SessionClearGuard.kt、GlassTimePickerDialog.kt）、删除 1（RoundMenuButton.kt 死代码）。清单见 `~/workspace/pingogram/audit/fix10-changed-files.txt`（326 行含新增；删除项单列于此）。
- 回退：整包回退 = 不推此分支 / 推后 revert 本分支提交，main 与 9.8 包不受影响；单路回退按各 fix10 报告文件清单逐文件还原 9.8 版。

## 修复范围（两轮审计 257 条）

六路并行 + 三路跨界收尾，逐条状态见 `~/workspace/pingogram/audit/fix10-*.md`（core/proxy/media/glass/ui/regress/mopup-a/b/c）。各路计数有重叠（收尾路修的是首轮跨界跳过项），不直接相加：

- 核心数据/转圈：修 39、跳 13（后由收尾路补大半）
- 代理/保活/通知/安全：修 31、部分 11、跳 5
- 媒体/音乐/手势：修 35、部分 6、跳 14（收尾补聊天音乐等）
- 玻璃/性能/core-ui：完全修 23、部分 15、跳 10
- UI 统一 feature 层：修 29、跳 29（收尾补 core/app 落点）
- 9.6 回归/未覆盖：修 10、核查 1、跳 8（R35/R40 已由核心/代理路修）
- 收尾 A/B/C：修 29+19+17、部分 3、核实已修多项

重点落地：CUSTOM 只勾本应用不全机 TUN、切号引擎跟新账号、内置代理不自启不抢 NekoBox、supersede 原子化防双取消、R37 本地编辑串人、R35 users 流去重、R40 旧改写数据清理、壁纸解码 OOM 上限、GlassSlider 无障碍、R8 libcore keep、通知 intent 防伪造、CI 版号递增、评论抽屉暗色适配（白底保留）。

铁标准守住：canonicalGlass 薄 tint 真折射零描边、悬浮底栏源码未动、对话行液态玻璃、有消息不全屏转圈、错误吐司 fail-closed、9.6 保留、9.7 零残留（grep 仅剩旧键清理代码）。

## 跳过清单（需特皮拍板，未自行决定）

1. 正式签名/包名/应用名：签名密钥公开仅代码侧缓解（release 不默认用公开 debug 密钥+警告注释，未生成新密钥）；换签名需特皮定名与保管方式。
2. 刷视频预取策略：只做硬上限/取消泄漏缓解，移动数据是否预取待拍板。
3. 本地编辑收窄（带本地标签、bot/官方禁用、头像简介降级、通知用原名、进备份）：9.6 形态原样保留。
4. 评论抽屉玻璃化：与特皮此前「白底不用玻璃」冲突，只修暗色/硬编码色/圆角，玻璃化待拍板。
5. Half 采样默认翻转、清缓存删文档、R32 改名后真名搜索、GLOBAL 模式本应用纳入 TUN（需真机验 protect 回环）、备份损坏 fail-closed 锁死、UI-37 全仓返回钮统一专轮、硬编码中文剩余约 190 处（VM/引擎/日志）单独排期。
6. 真机验收项（R41 等）与视觉变化点（按钮层级、Switch/勾选新外观、行 tint 变薄、音乐队列玻璃化、对话框 tint、Auth/CatchUp veil 对比度、FAB 触控、Snackbar 变高）待真机看。

## 自查

- 改动 .kt 重复 import 全仓脚本核：0。括号平衡各路脚本/人工核。冗余判空无新增（各路报告）。
- 本机无 Java，未本地编译；CI 重点验：编辑器 VM flow 类型推断、TdlibStorageRepository 新注入 DI、Router route 引用、PlaybackAccount 新字段 DI、本地身份 repository Context 注入 Hilt 图、PredictiveBackHandler 分发顺序、Saver Float?、菜单 provider ColumnScope、AiEditor Popup 锚点、通讯录纯色录制层。
- 推送注意：push-files 不能删文件，RoundMenuButton.kt 删除需 Git Trees API 或接受残留死代码；326 文件推送量大，建议按清单分批或 Trees API 一次提交。
