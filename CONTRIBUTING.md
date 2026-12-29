# 多电脑协作

以 GitHub 上的 `smallSheep123/CrownAtlas` 为同步点。每台电脑独立克隆、独立构建、独立开测试世界。通过 Issue、分支、PR 和提交号交接，聊天记录不会在两台电脑间自动同步。

## 另一台电脑的第一次提交

准备 JDK 17、Git 和能访问仓库的 GitHub 登录。只读克隆公开代码无需写权限。另一账号若无写权限，可从自己的 fork 提 PR。

```powershell
git clone https://github.com/smallSheep123/CrownAtlas.git
Set-Location CrownAtlas
git fetch origin
git switch -c pc-b/exploration-ledger origin/main
.\gradlew.bat build
```

先读 [AGENTS.md](AGENTS.md) 和 [路线图](docs/roadmap.md)，再看 [开放的任务](https://github.com/smallSheep123/CrownAtlas/issues)。在 Issue 里记录认领的模块、预计会改的文件和需要主审确定的接口。分支名按任务更换，示例用探索记录。

```powershell
git status --short
git diff --check
.\gradlew.bat build
git add -- src/main/java/cn/crownatlas/exploration src/test/java/cn/crownatlas/exploration
git diff --cached --stat
git diff --cached --check
git commit -m "记录每位玩家实地发现的聚落"
git push -u origin pc-b/exploration-ledger
```

只添加这次实际修改的路径。用 GitHub 网页向 `main` 开 PR，关联 Issue，附验证和风险。缺少某个测试时保持草稿。若使用 fork，添加原库为 upstream，基于 upstream/main 开分支，推送至自己的 origin。

## 评审和合入

1. 主审先核对 PR 的目标分支和最新提交。检查改动边界、依赖、真实存档影响和可复现性。审查陌生分支的构建脚本后，再决定是否在隔离环境执行。
2. 按需开独立工作树。以 PR 7 为例，可执行 `git fetch origin pull/7/head:review/pr-7` 和 `git worktree add --detach ../CrownAtlas-review-7 review/pr-7`。在评审目录运行 `git diff --check origin/main...HEAD` 和 `.\gradlew.bat build`。同时写清测过的提交和未覆盖的场景。
3. 地形、界面、玩家交互、实体和资源改动需要对应的实机证据。测试世界与用户正式存档隔离。发布脚本需要额外的历史实机图册和本地游戏库，普通开发无需复刻发布环境。
4. 在 PR 里给出「建议合入」「需要修改」或「等待验证」和依据。问题标出文件、行号、复现步骤及影响。作者继续推送到同一分支，主审复查新提交并确认旧问题已解决。
5. 同一 GitHub 账号不能批准自己的 PR。两台电脑共用账号时用 PR 评论留下评审结论，合入由获得授权的人执行。不同账号可以使用正式 Review。合入前核对远端最新 SHA 和冲突，避免合入未经验证的新提交。
6. 合入后两端回到主线执行 `git pull --ff-only`，从新主线再开下一条分支。另一台电脑若还在开发，先提交自己的进度，再整合 `origin/main`。遇到接口冲突，找共用文件的负责人协调。

## 如何交给主审

把 PR 网址或编号发给当前负责评审的 Codex，明确是只评审，还是允许复测通过后合入。主审需要能访问该仓库和本次任务授权。评审和合入记录留在 PR 中，方便另一台电脑查看。

参阅 [GitHub 的评审说明](https://docs.github.com/en/pull-requests/how-tos/review-pull-requests/approving-a-pull-request-with-required-reviews)。
