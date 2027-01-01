# Stage 10.2 — UI 全局同步统一液态玻璃 + 极光彻底删除 + 壁纸白遮挡修复

范围：全仓逐文件逐组件审计（清单 ~/workspace/pingogram/audit/ui-global-sync-2027-01-02.md 及 ui102-*.md 六份分路清单），所有UI容器/控件/浮层统一canonicalGlass（薄tint真折射零描边，GlassSettings全局同步），评论抽屉玻璃化。
极光：绘制层/函数/参数/设置控件/字符串/预览/fallback全删；仅留gp_background_strength死键清理行。有壁纸只壁纸，无壁纸纯主题色。
壁纸bug：卸载重装首进主页/外观页白遮挡、拉壁纸模糊条才透、设壁纸后突然变白——根因为uri/failed/bitmap三状态分开写与cache未订阅；改为单一快照原子状态+解码提前+透明判定看bitmap在屏。
例外：内容本身（照片视频头像贴纸）、黑胶盘面、语义色点、媒体scrim、QR框、系统面（widget/splash）、AMOLED纯黑，逐项见清单。
铁标准：底栏未改、对话行玻璃、有消息不全屏转圈、吐司fail-closed、代理不自启、9.6保留9.7不恢复、预测返回未动。
回退点：分支 fix/audit-all-20261231 上一提交 173721f（Stage 10.1）。
