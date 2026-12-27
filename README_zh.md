<div align="center">

<img src="docs/publishing/artwork/superb-warfare-boarding-icon-256.png" width="112" alt="登乘演出" />

# 登乘演出 · Boarding 2.0

[English](README.md) | 简体中文 | [开发与操作说明](docs/boarding-2.0.md)

</div>

从自己搭建的机库选车，跟随地勤走到登机梯旁，登车、关舱、滑出，再接手驾驶。可单独安装卓越前线或永无止境，也可把两者的载具放在同一座库里。

## 从库内到跑道

- 取出整库建造套件，确认蓝色投影后由地勤施工。自建库放置控制中心后，主手持木棍右键，按 B 进入[自由建造](docs/boarding-2.0.md#自由建造)。可指定两个对角划定库区，也可直接点选库内车辆。
- 潜行右键打开 54 格载具库。B 编辑路线与权限，C 按原生配方装配载具，M 切换音乐和语言。退出控制中心后仍可观看地勤装配。
- 双击或回车选车。可单车出库、调度多辆空车，或给 02 至 04 号位指派 AI 驾驶员。在待命页保存后车辆才会停在对应车位。未指派的车辆驶到终点后留给其他玩家。
- G 下达编队指令，J 打开车载电台。入场动画（16 秒多风格运镜、无框分层队标与自定义入场曲）和电影视角（长焦高速擦身、机身/车身硬挂机位与编队跟拍）可在按键设置中自行绑定。车载电台读取背包唱片，机库有独立唱片槽，离开后继续播放。
- 支持中英日地勤语音、云音乐播放机唱片、Simple Voice Chat 头像与外放、LumenFX 材质和落雨雨痕。

## 安装与升级

| 游戏 | 加载器 | 运行环境 |
| --- | --- | --- |
| 1.20.1 | Forge 47.4.22+ | Java 17 |
| 1.21.1 | NeoForge 21.1.248+ | Java 21 |

两端安装同一版本的登乘演出、[合拍](https://github.com/kltyton/AnimCue) 0.4.1 系列、PAL More Rotation 1.3.0 及相应动画库。按需选择卓越前线 0.8.9.2 系列和永无止境 0.6.3，并安装对应前置。旧版登乘演出和独立出击包应一并替换。升级前备份世界。源码仓库不含本地原声，个人曲库放在 `config/sortie/music/`。

## 卓越前线登乘动作回顾

以下动图记录早期版本的载具专用动作。

| 皮卡开门登乘与驾驶姿态 | 皮卡下车转身关门 |
| :---: | :---: |
| ![皮卡上车](docs/publishing/gifs/pickup-boarding.gif) | ![皮卡下车](docs/publishing/gifs/pickup-dismount.gif) |

| FH-77BW 4 级钢梯登车 | LAV-25 双开后门下车推关 |
| :---: | :---: |
| ![FH-77BW 钢梯](docs/publishing/gifs/fh77-ladder-boarding.gif) | ![LAV-25 后门](docs/publishing/gifs/lav25-rear-doors.gif) |

| 米-28 轮胎→短翼→装甲侧门 | 歼-16 边条攀爬与座舱盖 |
| :---: | :---: |
| ![米-28 侧门](docs/publishing/gifs/mi28-side-door.gif) | ![歼-16 座舱盖](docs/publishing/gifs/j16-canopy-boarding.gif) |

| T-90A 主战坦克炮塔舱盖 | YX-100 主战坦克贴面登车 |
| :---: | :---: |
| ![T-90A 炮塔舱盖](docs/publishing/gifs/t90a-turret-hatch.gif) | ![YX-100 炮塔舱盖](docs/publishing/gifs/yx100-turret-hatch.gif) |

| ZTZ-99A 绕前奔跑与车长舱盖 | PLZ-05 车体前舱盖登车 |
| :---: | :---: |
| ![ZTZ-99A 车长舱盖](docs/publishing/gifs/ztz99a-turret-hatch.gif) | ![PLZ-05 车体舱盖](docs/publishing/gifs/plz05-hull-hatch.gif) |

<p align="center">
  <img src="docs/publishing/screenshots/hud-skip-holding.png" width="76%" alt="右下角环形长按跳过动画 HUD" />
  <br />
  <sub>播片期间屏幕右下角显示紧凑的 3A 风格环形长按跳过提示与顺时针填充动效</sub>
</p>

---

## 特色载具演出一览

- **民用车辆与重型卡车**：Sodayo 皮卡系列（`sodayo_pick_up*`）、重型卡车（`truck`，踩踏实车金属脚踏板与宽角车门）、FH-77BW 自行火炮（`fh_77bw`，绕行车头、逐级攀爬 4 级侧钢梯并拉合前铰链驾驶室门）。
- **步战车与装甲运兵车**：布拉德利（`bradley`，后装甲内嵌小人员门开合与转身推门）、LAV-25 / LAV-AD（`lav_25`、`lav_ad`，双开后门与双手推关）、BMP-2（`bmp_2`）、LAV-150（`lav_150`）。
- **主战坦克与自行火炮**：T-90A（`t_90a`）、ZTZ-99A（`ztz_99a`）、M1A2（`m_1a_2`）、YX-100（`yx_100`）、PLZ-05（`plz_05`，含车体驾驶舱盖与多炮塔舱盖）、光棱坦克（`prism_tank`），完整涵盖贴合实车缩放的履带/侧裙攀爬、炮塔边沿避让、舱盖联动与高台缓冲落地。
- **直升机与固定翼战机**：米-28（`mi_28`，踩踏主起落架轮胎与短翼台阶拉合装甲侧门）、歼-16（`j_16`）、A-10A（`a_10a`）、斯图卡 Ju 87（`ju_87`）、AH-6（`ah_6`）、AC-130H（`ac_130h`）。
- **船艇、飞艇与固定武器**：基洛夫空艇（`kirov`，多级竖梯攀爬登舰）、快乐恶魂（`happiest_ghast`）、快艇（`speedboat`）、轮椅（`wheel_chair`）以及各类炮台与防空阵地。

---

## 从源码构建

在仓库根目录使用 JDK 25 启动 Gradle。两套目标分别使用自己的 Java 工具链。

```powershell
.\gradlew.bat -p targets/forge-1.20.1 build verifyDistribution
.\gradlew.bat -p targets/neoforge-1.21.1 build verifyDistribution
```

可通过 `-PinteractiveAnimationJar`、`-PsuperbWarfareJar`、`-PpalMoreJar` 指定本地依赖。开发环境用 `-PwithLimitless=true` 加载永无止境，增加 `-PwithoutSuperb=true` 可单独运行永无止境。两套源载具的发布包在编译和烘焙材质时都需要。

## 许可

代码按 [LGPL-3.0-or-later](LICENSE) 授权。载具模型与原始贴图来自玩家安装的前置模组。
