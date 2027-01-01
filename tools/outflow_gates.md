# 内海三条出海河道的实机抽查

在项目根目录运行。每次换一个新的 Profile 名称，选择空闲的编译槽，Assets 指向本机已有的 Minecraft 资源。

```powershell
.\tools\RunSurvey.ps1 -Route outflow_gates -PreflightOnly
.\tools\RunSurvey.ps1 -Route outflow_gates -Distance 6 -Profile Gates51a -Compiler Two -Assets 'D:\GamesNotSteam\Minecraft\.minecraft\assets'
Select-String -Path .localbuild/Gates51a.log -Pattern 'OUTLET id=|MAST id=|ATLAS_END|BUILD SUCCESSFUL'
```

使用新生成的隔离存档。脚本将相机移到每座桥上游约 56 格处，朝下游俯视，截图在 `.localbuild/atlas-qa-Gates51a/screenshots/`。

| 河道 | 桥序号 | 桥心 X，Z | 截图 |
|---|---|---|---|
| 北出河 | 3 | 6686，-13000 | atlas-outlet_3.png |
| 南出河 | 4 | 5718，2637 | atlas-outlet_4.png |
| 东出河 | 10 | 16444，-1637 | atlas-outlet_10.png |

三张图都应看清两侧河岸、桥腹和连续水面，桥墩不能挡住中间主航道。若出现整块空白或桥面断层，请保留截图和日志。

每个序号应有一行 `OUTLET` 和一行 `MAST`，要求 `width=68`、`depth>=4`、`air>=23`、`pass=true`。最后应显示 `ATLAS_END errors=0`、`skipped=0` 和 `BUILD SUCCESSFUL`。

在每座桥心的河道主轴前后各 36 格范围，按上下行两组间隔 12 格的航线折线，向两侧各覆盖 34 格，计入碰到边界的方块。脚本逐列核对实际水体和 Y64 至 Y86 的空气。depth 来自生成器床高，每列实际验水最多八格。桥下净空另用实机桥底方块核对。

本路线只验三处桥口，无船只操控，不代表全河航行或多船会船通过。全线几何可另跑 `tools/verification/WaterProfileAudit.java`。
