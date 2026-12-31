# 分组壁纸与分组编辑弹窗

- 微信 8.0.76 的 ConversationListView.getEmptyFooter() 创建了 ID 为 2131300414 的白色 LinearLayout，并根据剩余空间自动增高。筛选未读或公众号后，该占位区遮住全屏壁纸。
- WallpaperUnderlay 现在单独管理该占位区的背景；显示壁纸时透明，隐藏或释放时沿用现有所有权机制恢复原背景。不改变列表高度，不覆盖会话卡片。
- 添加/编辑分组复用 InteractionGlass.Card 与 SheetGlassSurface，采样下层 Activity；清除原生面板底色及窗口压暗，保留输入、类型、成员选择、保存和取消监听。
- 验证：壁纸隔离检查 55 项、release 构建及 APK 签名/结构检查通过；实机确认未读、公众号末尾与底栏壁纸完整、添加分组玻璃显示及输入可用。测试未保存分组草稿。
- 构建版本：1.0.0-20261230.group-wallpaper12，versionCode 612301530。
