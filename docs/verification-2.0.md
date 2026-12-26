# 登乘演出 2.0.0 验证记录

2026-12-26。以下操作在独立的开发客户端和 GameTest 服务端完成。打包后另做 JAR 校验。尚未在玩家整合包中逐一安装这两个成品 JAR。

## 实机

| 载具模组 | Forge 1.20.1 | NeoForge 1.21.1 |
| --- | --- | --- |
| 卓越前线单装 | 歼-16 登乘、开门、滑出和交接 | 歼-16 登乘、开门、滑出和交接 |
| 永无止境单装 | 歼-10C 登乘、滑出和下机 | 歼-10C 登乘、滑出和下机 |
| 两者同装 | 自建库选择 Hiace，旁边的皮卡保留。过期操作被拒绝，重载后保留选择 | 自建库选择皮卡，旁边的 Hiace 保留。另录制四机、车队、快艇和雨天实景 |

- 空车位保持实景，空库页面停留期间世界前进了 73 至 74 个游戏刻。选择、设置和待命沿用同一非暂停界面。
- Forge 选区从 (-22, -60, 3) 到 (-2, -43, 30)，NeoForge 从 (179, -60, 4) 到 (194, -43, 25)。坐标按最小端包含、最大端不包含记录。两次都选到了 17 格高的区域，单独收车后均进入手动入库模式。
- NeoForge 四车位出库时，库存索引从 [0, 1, 2, 3] 变为 [-1, -1, -1, -1]，玩家登乘歼-16。另拍摄了地勤引导、登机梯、车门与舱盖、组队待命、滑行和回关。已验收的地勤施工仅重拍宣传镜头。
- 修复 Forge 专服的载具类加载冲突后，重新跑了 Forge 永无止境单装客户端。一次启动在 Forge 早期加载窗口抛出 FileSystemNotFoundException。保持原配置单独重启后通过，未确定这次早期窗口错误的触发条件。

## 表面和声音

- 重拍使用 NeoForge 1.21.1、iterationRP Alpha 0.8.32、圆弧舱盖包、英语地勤。飞机段采用本机 Hangar II。素材、曲库和剪映草稿单独保留。
- 实测 LumenFX 0.4.8.2+hotfix 搭配 Forge 落雨 0.1.0 或 NeoForge 落雨 0.0.1。本机 NeoForge 落雨 0.1.0 引用了该版 LumenFX 缺少的 SurfaceWaterSource，不能混用这一组合。雨天近距离采样记录到歼-16、歼-10C、皮卡和 Hiace 的湿润与雨滴活动。其余车型有批量材质检查，未逐台目视验收。
- 无线电用本地测试声源触发真实头像和失真处理，核对尺寸、英文名及遮罩。未进行两名玩家的远程通话、多人竞争取车或云音乐服务在线播放验收。
- 79 段实机画面在剪映中分为 1 条画面轨、4 条文字轨和 8 条音轨。工程解析器核对两份独立草稿的 231 个片段和 182 份媒体。预览另行合成，尚未在剪映桌面端打开、导出比对。

## 服务端和成品

两端各执行 8 项 GameTest，均报告 `All 8 required tests passed`。测试覆盖 31 个卓越前线配置的容器还原、库存与隐私、手动范围和路线存档、船艇与锁定检查、装备预览无写入、独立路线、障碍与旧指令处理，以及永无止境容器往返。永无止境检查 21 个实体的展示朝向，其中 20 种可登乘载具完成存取，无乘员席的四旋翼单列。

在对应目标工程上执行下列命令，确保日志中有完整测试计数。测试入口位于 `tools/verification`。正式构建不加载测试脚本。

```powershell
.\gradlew.bat -p targets/forge-1.20.1 -I tools/verification/gametest.init.gradle -PwithLimitless=true -PskipConstruction=true runSortieCheck
.\gradlew.bat -p targets/neoforge-1.21.1 -I tools/verification/gametest.init.gradle -PwithLimitless=true -PskipConstruction=true runSortieCheck
.\gradlew.bat -p targets/forge-1.20.1 build verifyDistribution
.\gradlew.bat -p targets/neoforge-1.21.1 build verifyDistribution
```

两个成品均通过 `verifyDistribution` 和 ZIP 完整性检查。每包含 75 份 LumenFX 表面配置、102 对法线和高光图、42 段三语地勤及 10 个环境和动作声音。测试入口、拍摄脚本、个人曲库和成片不进模组。

| 目标 | 本次试用 JAR 的 SHA-256 |
| --- | --- |
| Forge 1.20.1 | `00d5fbae7175aee77628af246d05e2818c95c6e1a167d28d4c246936166f2d89` |
| NeoForge 1.21.1 | `0290761d1359be1ecf0b665bc28544e55f0a72d1ba6069f6827d71dfaf458864` |
