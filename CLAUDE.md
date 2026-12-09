# TVBoxOS_O 项目约定

开发从当前工作树开始。迁入时 `main` 为 `e8c12d2`，另有 26 项本地改动。查票和读历史 PR 使用 GitHub `imal1/TVBoxOS`；引用旧版实现前先核对当前代码。

| 任务 | 项目入口 |
| --- | --- |
| 读写票据、wayfinder 子票与依赖 | [Issue tracker](docs/agents/issue-tracker.md) |
| 分诊与五类标签 | [Triage labels](docs/agents/triage-labels.md) |
| 领域词汇、设计决策与 ADR | [领域文档约定](docs/agents/domain.md) |
| Paseo 团队 | [基本团队](.agents/teams/基本团队.json)。协调器工作区名为 `TVBoxOS_O`，首次使用时在指向本目录的 Paseo 项目中选择同名工作区，或在团队编辑器中绑定实际工作区。 |
| 查旧版 Compose 票据、模拟器证据、复用夹具、还原修复 | [PR #32 验收与恢复](docs/history/pr-32/README.md) |
