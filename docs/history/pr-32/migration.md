# 本机迁移记录

记录于团队运行 `RB341896F`。旧 `main` 为 `2334814d93af0fb5e49d4c58efae49f87640fe68`，跟踪 `origin/main`。目标 `main` 为 `e8c12d2bf408feb129857e577803d918e613482f`，迁移时没有配置上游。两个仓库均无 stash。GitHub `origin` 对应 `imal1/TVBoxOS`；目标原有 `old` 对应 GitCode `gh_mirrors/tvb/TVBoxOSC`。各版证据见[验收索引](README.md)。

## 资产去向

以下私有归档与 `_O` 并列，目录名为 `TVBoxOS-迁移保全-RB341896F`。需要在新机器使用时，将私有保全与独立验收交付分别按需移交。公开发布的项目文档无需包含归档本身。

| 资产 | 保全、迁入或保留位置 |
| --- | --- |
| `_O` 原有 26 项改动 | `target/target.bundle` 保留修改前 HEAD 的完整可达历史；`target/changes.patch` 含二进制 wrapper JAR；`target/manifest.json` 含逐路径状态、文件模式和 SHA-256，删除项以空值表示；`target/status.z` 为迁入前的原始 Git 状态。忽略的 `app/proguardMapping.txt` 另存为 `target/proguardMapping.txt`。 |
| 旧 Git 历史与未引用对象 | `source.git/` 独立保存 `HEAD`、`refs/`、`packed-refs`、`logs/` 和完整 `objects/`。源无 alternates。`source-metadata/refs.txt` 记录 refs，`unreachable-blobs.txt` 列出 13 个仍可独立按 OID 读取的 blob。副本使用最小 bare 配置；旧远端 `origin` 为 GitHub，`upstream` 为 GitCode，分支跟踪关系见页首。 |
| 旧团队与 Matt 项目约定 | `source-metadata/` 保留原始 `.agents/teams/基本团队.json`、`CLAUDE.md` 和 `docs/agents/`。目标入口在[项目约定](../../../CLAUDE.md)。团队候选人、模型与分工保留，目标协调器工作区名调整为 `TVBoxOS_O`。Matt 技能仍由各环境提供，仓库只保存项目约定。 |
| 旧 PR #32 工作树 | 两个关联树都位于 `86ff6b54`。`source-metadata/worktrees.txt`、`worktrees/`、`index` 保留登记、两树 HEAD、索引和可用 reflog；它们作为取证副本独立存放。acceptance 树的 13 文件有最终补丁与文件哈希；python-baseline 树的已跟踪内容干净。新建还原目录的步骤见[验收索引](README.md)。 |
| 独立交付 | 同级目录 `TVBoxOS-验收交付-097c_kch/` 保留历史报告、原始夹具、最终 APK、录像与日志。`_O` 内保存 PR 交接原文、可移植夹具及最终补丁。T3 中的 `/sdcard/TVBox/Transfer/t3-allowed.mp4` 是当时设备目的路径；首测报告的临时 APK 是旧构建路径，持久目录收录的可安装包对应 T5。 |
| 运行状态、配置与生成物 | `.agents/runs/` 属于旧目录的活跃会话。`.claude/settings.local.json`、`local.properties` 留在各自机器与原位置；SDK 路径可按实际安装生成。`.gradle/`、模块 `build/` 为构建产物。acceptance 树的 `.kotlin/sessions/` 和 `pyramid/src/main/python/` 盘点时均无文件。其他旧源码可按 Git 提交还原。 |

## 离线核对

从 `_O` 根目录运行。`target.bundle` 离线提供基线；目标补丁 SHA-256 为 `db0d09496df6a679e0b63426151093f696424b358ea08d1cde16adc4a3a07e00`。补丁在 fetch 前生成，文本 hunk 的 `index` 行使用 7 位对象缩写。fetch 新对象后 Git 默认可能改用 8 位；在 `_O` 核对原补丁时用 `git diff --binary --abbrev=7`。目标原来保留的 CRLF 可能令 Git 发出空白提示，核对时保留原始字节。此过程只写新建的临时目录。

```sh
(
  set -eu
  archive="$PWD/../TVBoxOS-迁移保全-RB341896F"
  (cd "$archive" && shasum -a 256 -c SHA256SUMS >/dev/null)
  while IFS= read -r oid; do
    test "$(git --git-dir="$archive/source.git" cat-file -t "$oid")" = blob
    test "$(git --git-dir="$archive/source.git" cat-file blob "$oid" | git hash-object --stdin)" = "$oid"
  done < "$archive/source-metadata/unreachable-blobs.txt"
  dir=$(mktemp -d)
  git clone "$archive/target/target.bundle" "$dir/target"
  cd "$dir/target"
  git apply --check "$archive/target/changes.patch"
  git apply --whitespace=nowarn "$archive/target/changes.patch"
  git diff --binary --abbrev=7 | cmp - "$archive/target/changes.patch"
  git status --porcelain=v1 -z --untracked-files=all | cmp - "$archive/target/status.z"
)
```

## 后续从 `_O` 解除依赖

**当前停在第一步。** 两棵旧工作树仍登记在旧库，Paseo 协调器与成员会话仍使用旧目录。下面的检查由接手人在 `_O` 的新会话执行；后续退役操作由协调器负责。

1. **切换活动消费者。** 在新会话核对 `pwd -P` 与 `git rev-parse --show-toplevel` 均指向 `/Users/imali/Projects/TVBoxOS_O`。在 Paseo 核对旧项目、两棵树对应的会话、终端和后台任务，结束或迁走仍会访问旧路径的消费者。`lsof +D` 可分别检查三个目录的打开文件；还要核对工作区绑定、IDE、运行中的构建和夹具服务，空的 `lsof` 输出不足以单独放行。
2. **从 `_O` 重新盘点。** 以下命令只读。检查实时登记与归档 `source-metadata/worktrees.txt`，逐树复核 HEAD、暂存、未暂存、未跟踪及忽略项；旧主目录也要确认没有上次保全之后的新资产。发现新增引用、提交、锁定工作树、未归档内容或新的消费者时，保留现场，先补全对应保全与验证。

   ```sh
   old=/Users/imali/Projects/TVBoxOS
   acceptance=/private/tmp/tvboxos-acceptance-86ff6b5
   python_tree=/private/tmp/tvboxos-python-baseline-86ff6b5
   git -C "$old" worktree list --porcelain
   for tree in "$old" "$acceptance" "$python_tree"; do
     git -C "$tree" rev-parse HEAD
     git -C "$tree" status --short --ignored --untracked-files=all
   done
   ```

3. **先留下独立可用的替代目录（仅写新目录）。** 按[PR 恢复步骤](README.md)在持久目录创建无 alternates 的独立克隆（将示例中的临时 `restore_dir` 换成新建的私有持久目录）。acceptance 的 13 个文件须通过清单校验，且实时 `git -C "$acceptance" diff --binary` 与最终补丁 `cmp` 一致。需要继续使用 python-baseline 时，从归档另建独立克隆、fetch 同一提交、检出 `86ff6b54` 并保持干净。检查两树索引与 HEAD 一致；标为构建产物的目录也要复核是否混入独有文件。机器私有配置留给所有者处理。两树内仍有需保留且未安置的文件时停止。
4. **后续有副作用的操作：逐树正常解除登记。** `worktree remove` 会移除工作树目录和登记。遇到脏树先停在此处，保留原树，待所有者确认独立副本和旧树改动的处置。 协调器在确认消费者已退出、独立替代目录验过后，先对干净且其余内容已处理的 python-baseline 使用 `git -C "$old" worktree remove "$python_tree"`。acceptance 有已保全的未提交补丁：核对 `git -C "$acceptance" diff --cached --quiet` 成功、当前差异与最终补丁逐字节相同，并取得丢弃旧树该副本的授权后，仅对旧 acceptance 先 `git apply --reverse --check` 再 `git apply --reverse` 同一补丁（用 `git -C "$acceptance"` 并传入补丁绝对路径）。确认它恢复干净后使用 `git -C "$old" worktree remove "$acceptance"`。任一步拒绝解除或出现未知文件均保留该树；不要强制移除。每次操作后用 `git -C "$old" worktree list --porcelain` 核对剩余登记。
5. **最后退役并复验。** 只剩旧主目录一项、无活动消费者且私有归档和独立交付核验通过时，由协调器从 `_O` 或父目录通过 Finder 仅将 `/Users/imali/Projects/TVBoxOS` 移到废纸篓，保留废纸篓内容。然后仍从 `_O` 重跑本页离线检查和 PR 恢复，核对 `main` 的 HEAD、无上游跟踪、`origin`/`old` 可读、原始 26 项差异和项目入口。

**回退。** 如果移入废纸篓后复查失败，停止后续清理，保留校验失败记录。由协调器确认原路径未被新目录占用后，用 Finder 的「放回原处」恢复旧主目录并核对 HEAD、refs 和归档清单。已正常解除的工作树继续使用第三步保留的独立克隆；如需原始修复，可在新目录重放已验证的补丁。原路径冲突时保留废纸篓副本和独立归档，先由所有者确定恢复目标。
