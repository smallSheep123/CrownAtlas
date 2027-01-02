# 多电脑协作

以 [CrownAtlas](https://github.com/smallSheep123/CrownAtlas) 作为同步点。各端独立克隆、构建和开临时世界。通过 Issue、分支、PR 和提交号交接，两台电脑之间不会自动共享对话。

## 先统一试玩基线

本轮只处理 [#103](https://github.com/smallSheep123/CrownAtlas/issues/103)。先看 [AGENTS.md](AGENTS.md)、[阶段验收](docs/roadmap.md) 和[双机交接](docs/parallel.md)。准备 JDK 17 和 Git。已有工作树先检查分支和未提交文件，保留现有工作。以下为使用新目录的示例。

```powershell
git clone https://github.com/smallSheep123/CrownAtlas.git
Set-Location CrownAtlas
git fetch origin
git log -1 --oneline origin/pc-a/green-inn
```

核对 #103 和[双机交接](docs/parallel.md)标明的完整代码提交。下面固定在 .184 可玩基线。复测后续候选时换成对应完整提交号，只有文档改动时不要改变游戏版本。

```powershell
git worktree add --detach ../CrownAtlas-accept 7d43c789941ca7a70bd2ffa9b70768dd93bbcb71
Set-Location ../CrownAtlas-accept
git rev-parse HEAD
.\gradlew.bat build
```

单纯复测只需交接证据。需要修复时认领问题、文件与预期结果，从该提交建立短分支。以下示例只涉及现有测试。

```powershell
git switch -c pc-b/escort-check
git status --short
git diff --check
.\gradlew.bat escortLedgerCheck
git add -- tools/EscortLedgerCheck.java
git diff --cached --stat
git diff --cached --check
git commit -m "覆盖重复交货的反例"
git push -u origin pc-b/escort-check
```

只提交自己实际改动的路径。正式 PR 始终只投 main。若 main 尚无试验所需的前置提交，直接把工作分支、基线、完整提交号与测试结果留在 #103，主审按差异选取。不要把 A 端整条历史再开一遍 PR，也不向 pc-a 分支开 PR。等前置提交进入主线后，只有尚未吸收的部分才基于新 main 提小 PR。若使用 fork，添加原库为 upstream，推送至自己的 origin。

## 评审和合入

1. 主审先核对 PR 的目标分支和最新提交。检查改动边界、依赖、真实存档影响和可复现性。审查陌生分支的构建脚本后，再决定是否在隔离环境执行。
2. 按需开独立工作树。以目标为 main 的 PR 7 为例，可执行 `git fetch origin pull/7/head:review/pr-7` 和 `git worktree add --detach ../CrownAtlas-review-7 review/pr-7`。在评审目录运行 `git diff --check origin/main...HEAD` 和 `.\gradlew.bat build`。同时写清测过的提交和未覆盖的场景。
3. 地形、界面、玩家交互、实体和资源改动需要对应的实机证据。测试世界与用户正式存档隔离。发布脚本需要额外的历史实机图册和本地游戏库，普通开发无需复刻发布环境。
4. 在 PR 里给出「建议合入」「需要修改」或「等待验证」和依据。问题标出文件、行号、复现步骤及影响。作者继续推送到同一分支，主审复查新提交并确认旧问题已解决。
5. 同一 GitHub 账号不能批准自己的 PR。两台电脑共用账号时用 PR 评论留下评审结论，合入由获得授权的人执行。不同账号可以使用正式 Review。合入前核对远端最新 SHA 和冲突，避免合入未经验证的新提交。
6. 合入后两端回到主线执行 `git pull --ff-only`，从新主线再开下一条分支。另一台电脑若还在开发，先提交自己的进度，再整合 `origin/main`。遇到接口冲突，找共用文件的负责人协调。

## 可玩版本的交接

交接时写清本次玩家能体验到的变化、从哪里开始、是否需要新地形，以及还没测的情况。开发分支独立测试通过后继续推进，实机与存档验证由开发端负责。主审交付可玩包时，在 [版本手记](docs/playable-versions.md) 的末尾按版本追加一行，保留以前的记录。平行实验包注明基线和覆盖范围。

发行时用 Python 3.9 或更新版执行 `python tools/Playlog.py <版本号> --bundle <打包暂存目录>`，把 Markdown 和离线查询页放入包中。生成后对发布目录执行 `python tools/Playlog.py <版本号> --catalog <全部发行目录>`，核对历史条目和已有发行物，更新统一入口 `Versions.html`。这一步只在发布时使用。

## 如何交给主审

把 PR 网址或编号发给当前负责评审的 Codex，明确是只评审，还是允许复测通过后合入。主审需要能访问该仓库和本次任务授权。评审和合入记录留在 PR 中，方便另一台电脑查看。

参阅 [GitHub 的评审说明](https://docs.github.com/en/pull-requests/how-tos/review-pull-requests/approving-a-pull-request-with-required-reviews)。
