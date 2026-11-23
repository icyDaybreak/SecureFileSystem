# UML 图源文件（设计阶段产物）

> **用途**：课程报告要求包含 UML 图（老师补充要求）。这里放"图源"，报告里放导出后的图片。
> **关键原则**：**图在写代码之前画**，代码定稿后回头核对一遍，保证"图 = 代码"。图源跟源码一起提交，本身就是"设计先于编码"的证据。
> **状态**：6 张图已全部渲染验证通过（2026-11-23），可直接插入报告。

## 一、图清单（6 张必做 + 2 张选做，对应报告章节）

| 文件 | 图类型 | 报告位置 | 图号 | 证明什么 |
|---|---|---|---|---|
| `01-usecase.puml` | 用例图 | 第 2.1 节 | 图 2-1 | 角色与功能边界 |
| `02-deployment.puml` | 部署图 | 第 4.2 节 | 图 4-1 | 系统物理架构 |
| `03-class.puml` | 类图 | 第 4.3 节 | 图 4-2 | 实体关系与职责 |
| `04-seq-login.puml` | 时序图 | 第 4.4 / 7.2 节 | 图 7-1 | 认证流程与失败处理 |
| `05-seq-download.puml` | 时序图 | 第 7.3 节 | 图 7-2 | **服务端越权校验**（演示重点） |
| `06-package.puml` | 分层架构 / 包依赖 | 第 4.2 节 | 图 4-3 | 分层结构与依赖单向（兼"架构图"） |

渲染产物在 `out/`（PNG，150 dpi，可直接插 Word）：用例图、部署图、类图、包图、登录认证时序图、下载与越权校验时序图，共 6 张。

> 选做 2 张：活动图（上传→校验→加密→入库，图 7-3）、状态图（文件生命周期 / 账号状态，图 4-4）。
> 包图/组件图已升为**必做**：第 4 章"必备图表"点名要架构图，由它承担（图 4-3，放 4.2 节）。
>
> ⚠️ 已知限制：`06-package.puml` 用扁平组件表达分层。若写成"6 个 package 嵌套 20 个类"，jdot 引擎会退化到未实现的 `dot_layout` 并报错；需要真正的嵌套包图时，请安装 Graphviz 后删除 `!pragma graphviz_dot jdot` 再渲染。

## 二、怎么导出图片（实测可用）

**环境要求：只要有 JDK，不需要安装 Graphviz。**

原理：本项目使用的 PlantUML（`tools/plantuml.jar`）内置了 **Java 版 Graphviz（jdot）**，每个 `.puml` 文件开头的

```
!pragma graphviz_dot jdot
```

会让布局在 JVM 内完成，不调用外部 `dot.exe`。

### 命令（Git Bash）

```bash
cd docs/uml

# JDK 17+ 导出 PNG 必须加 --add-exports，否则报 IllegalAccessError
JOPTS="--add-exports java.desktop/com.sun.imageio.plugins.png=ALL-UNNAMED \
       --add-exports java.desktop/com.sun.imageio.plugins.jpeg=ALL-UNNAMED \
       --add-exports java.desktop/com.sun.imageio.plugins.bmp=ALL-UNNAMED \
       --add-exports java.desktop/com.sun.imageio.spi=ALL-UNNAMED"

# 单张
java $JOPTS -Dfile.encoding=UTF-8 -jar ../../tools/plantuml.jar -tpng -charset UTF-8 -o out 05-seq-download.puml

# 批量
java $JOPTS -Dfile.encoding=UTF-8 -jar ../../tools/plantuml.jar -tpng -charset UTF-8 -o out *.puml
```

PowerShell 版：

```powershell
$JOPTS = @("--add-exports","java.desktop/com.sun.imageio.plugins.png=ALL-UNNAMED",
           "--add-exports","java.desktop/com.sun.imageio.plugins.jpeg=ALL-UNNAMED")
java $JOPTS -Dfile.encoding=UTF-8 -jar ..\..\tools\plantuml.jar -tpng -charset UTF-8 -o out *.puml
```

### 常见报错对照

| 报错 | 原因 | 解决 |
|---|---|---|
| `Cannot find Graphviz. You should try @startuml testdot @enduml` | 少了 `!pragma graphviz_dot jdot` | 在 `@startuml` 下一行补上 |
| `IllegalAccessError: ... PngIOMetadata cannot access class com.sun.imageio.plugins.png.PNGMetadata` | JDK 17+ 模块封装 | 加 `--add-exports`（见上） |
| `NullPointerException ... EntityImageTips` | `note` 挂在了**字段**上（`note right of File::storageKey`） | 改成挂在类上（`note right of File`） |
| 中文变方框 | 字体缺失 | 文件已设 `skinparam defaultFontName "Microsoft YaHei"` |

### 重新获取 jar（换机器时）

```bash
curl -L -o tools/plantuml.jar \
  https://repo.maven.apache.org/maven2/net/sourceforge/plantuml/plantuml/8059/plantuml-8059.jar
```

> `tools/plantuml.jar` 约 5.4 MB，**已加入 `.gitignore`，不进版本库**（保持仓库轻量）。新机器/换环境时按上面的 `curl` 命令下载即可；下载后无需任何配置。

### 方式 B：VS Code 插件

装 `jebbs.plantuml` 扩展，打开 `.puml` 按 `Alt+D` 预览、右键导出（插件同样识别 `!pragma graphviz_dot jdot`）。

## 三、命名与插图标号规范

- 图片文件名 = `章节-图号-名称.png`，例如 `07-02-下载鉴权时序图.png`（正式插图时改成这个格式）。
- 报告里图题在图**下方**，如"图 7-2 文件下载与越权校验时序图"；正文用"如图 7-2 所示"引用。
- **每张图在正文里都必须被引用一次**，不能只贴图不说话（老师会认为是凑数）。

## 四、维护规则

1. 需求变更 → 先改图，再改代码（图是设计的"合同"）。
2. 代码改完 → 回看对应图，不一致就改图并记一条变更（进报告 6.5 节）。
3. `.puml` 进 Git；`out/*.png` 里的最终版拷到 `docs/figures/` 再插图，避免仓库堆中间产物。

## 五、这 6 张图分别能换到哪部分分数

| 图 | 对应采分点 |
|---|---|
| 用例图 | 3.4（需求识别）+ 需求章节完整性 |
| 部署图 / 类图 / 包图 | 3.4（方案设计）——"设计文档规范性"通常就看这里 |
| 登录时序图 | 4.5 安全设计 + 7.2 实现，能讲清 BCrypt 与失败限速 |
| 下载时序图 | **8.3 安全测试的铺垫**：先有设计图，后有渗透结论，逻辑闭环 |
