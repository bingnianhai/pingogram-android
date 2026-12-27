# Stage 9.8 — 移除本地编辑他人消息文本

特皮指令（2026-12-27 16:33 原话）：「对了带有本地消息编辑的功能取消了吧」。

Stage 9.7 的本地改写他人消息文本功能全部移除，消息显示恢复真实文本；Stage 9.6 本地编辑信息（改名/头像/简介）保留不动。

## 移除了什么

- **入口**：长按菜单「本地编辑这条消息」撤除（`MessageAction.EditLocalMessageText`、actionsOf 条件、sheet 标签/图标/事件映射、`ChatEvent.EditLocalMessageText`、事件路由、`ChatMessageActions.editLocalMessageText`）。
- **弹窗与编辑器**：`LocalMessageTextEditDialog`、`LocalMessageTextEditorViewModel` 删除，ChatRoute 的弹窗宿主与 `ChatEffect.EditLocalMessageText` 分支撤除。
- **覆盖应用全部撤除，恢复真实文本**：
  - 气泡/引用：`TdlibMessageRepository.history/knownMessage/message/repliedMessage` 不再 combine 覆盖，history 回到 `store.state.mapNotNull { windows[key]?.history }` 直读；
  - 对话列表预览：`TdlibChatRepository.chatList/chat/knownChat/chats/getChat/privateChat` 的 lastMessage 不再覆盖，chatList 回到排序流直出，chat/chats 回到 `store.state.map`；
  - 搜索预览：`TdlibSearchRepository.foundMessages` 直出真实消息；
  - 预览兜底：`core/ui` 的 `messagePreviewText` 不再经 `LocalMessageTextState` 改写（引用块/置顶条/书签等一并恢复原文）。
- **存储与仓储**：`LocalMessageTextRepository`（含 `LocalMessageKey`/`LocalMessageTextState`/`withLocalText`/`localText` helper）与 `DataStoreLocalMessageTextRepository` 删除；`DataStoreModule` 绑定、`AccountDependencies.localMessageTextRepository()` 撤除；两仓储构造参数 `slot`/`localMessageText` 一并撤除（9.7 引入、无其他用途）。
- **strings**：`message_action_edit_local_message_text`（values + values-zh-rCN）删除；9.6 的 `message_action_edit_local_identity` 保留。

已存的本地改写数据不再读取：DataStore 中 `local_message_text.<slot>` 键残留无害（无代码读取），不做迁移清理。曾改过的消息自本版起一律显示原文。

未动：canonicalGlass、底栏、9.6 本地编辑信息全链路（入口/弹窗/仓储/生效面）。

## 改动文件

删除（9.7 新增四文件）：
- `core/domain/.../repository/LocalMessageTextRepository.kt`
- `core/datastore/.../DataStoreLocalMessageTextRepository.kt`
- `core/ui/.../component/LocalMessageTextEditDialog.kt`
- `feature/chat/.../ui/LocalMessageTextEditorViewModel.kt`

修改（回退到 9.6 口径）：
- `core/datastore/.../di/DataStoreModule.kt`（撤绑定）
- `core/data/.../di/AccountDependencies.kt`（撤传入）
- `core/data/.../repository/TdlibMessageRepository.kt`（history 等撤覆盖）
- `core/data/.../repository/TdlibChatRepository.kt`（lastMessage 撤覆盖）
- `core/data/.../repository/TdlibSearchRepository.kt`（搜索结果撤覆盖）
- `core/ui/.../text/MessagePreview.kt`（撤预览兜底）
- `feature/chat/.../ui/MessageActionsUiState.kt`、`ChatEvent.kt`、`ChatEffect.kt`、`ChatMessageActions.kt`、`ChatMessageEvents.kt`、`MessageActionsBottomSheet.kt`、`ChatRoute.kt`
- `feature/chat/src/main/res/values/strings.xml`、`values-zh-rCN/strings.xml`
- 新增本文档 `STAGE9.8.md`

## 回退

本版即 9.7 的回退；如需恢复 9.7，按 STAGE9.7.md 的改动文件清单反向操作（残留的 `local_message_text.*` 数据届时可被重新读回）。

## 真机验收

1. 群里/频道长按他人文本或图片消息 → 菜单无「本地编辑这条消息」，「本地编辑信息」仍在。
2. 曾在 9.7 改过的消息 → 气泡、引用块、对话列表预览、搜索结果全部显示原文。
3. 长按他人消息 →「本地编辑信息」改名/头像/简介仍可用，气泡头与列表、资料页照常生效（9.6 不受影响）。
4. 自己消息长按菜单与之前一致（真编辑等照常）。

## 未验证 / 风险

- **未编译**（本地无 SDK），靠 CI。已做推送前自查：改动 .kt 重复 import 无、括号平衡、无新增冗余判空；全仓 grep `LocalMessageText`/`withLocalText`/`localText`/`EditLocalMessageText`/`LocalMessageKey`/`local_message_text` 除 STAGE 文档外零残留。
- 风险点：两仓储构造参数撤除后 Hilt 图是否还有别处显式构造（全仓 grep 无其他引用，靠 CI 确认）；history/chatList 流改直读后的类型推断。
- DataStore 残留键不清理（无害）；若日后恢复该功能，旧改写会重新生效。
