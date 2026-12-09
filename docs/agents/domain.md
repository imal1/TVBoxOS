# 领域文档约定

`TVBoxOS_O` 目前按单一上下文处理。迁入时根目录尚无 `CONTEXT.md`、`CONTEXT-MAP.md` 和 `docs/adr/`。探索业务时可直接查当前源码、相关 GitHub 票据和维护者已经确认的决策。

- 根目录出现 `CONTEXT.md` 后，议题、测试和设计沿用其中的术语。存在 `CONTEXT-MAP.md` 时按映射读取相关上下文。
- 若有 `docs/adr/`，阅读与当前改动直接相关的 ADR。多上下文项目也检查对应模块中的 `docs/adr/`。提案与既有决策冲突时列出 ADR 编号、冲突点和重新讨论的理由。
- 使用 `domain-modeling` 记录已厘清的领域词或决策时再创建相应文档。旧版 Compose 的票据和取舍可从[历史交接](../history/pr-32/README.md)查到，采纳到当前项目需要单独核对。
