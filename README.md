# JVM 编译与执行示例集：字节码、JIT、逃逸分析与线上诊断

本仓库收集了一组**经过真实编译与运行验证**的 JVM 示例，覆盖字节码、解释执行与 JIT 即时编译、C1/C2 分层编译、逃逸分析优化，以及 JVM 诊断工具（jps / jstack / jmap / jstat / jcmd / jhsdb）的实操与三大线上问题（OOM / 频繁 Full GC / CPU 飙高）的排查路径。

> 这些示例是技术博客《JVM 编译与执行深度实践：从字节码到 JIT 优化与线上诊断》的配套代码。所有命令行输出均为在 **JDK 21.0.2 LTS** 上实操采集的原样摘录，未做伪造或修饰。

## 环境要求

- **JDK 21**（推荐 LTS，本文实测版本 `21.0.2+13-LTS-58`，JAVA_HOME 示例 `D:\Programs\Java\jdk-21`）
- 无需 Maven / Gradle：源码可直接 `javac` 编译，也可用单文件源码模式运行
- 诊断工具（`jps`/`jstack`/`jstat`/`jcmd`/`jhsdb`）位于 `$JAVA_HOME/bin`，本文命令使用其完整路径调用
- 编译命令统一加 `-encoding UTF-8`，避免 Windows 平台中文源码乱码

## 目录结构

```text
.
├── README.md                      # 本文件
├── .gitignore                     # 排除编译产物与堆转储
└── jvmcode/
    ├── src/                       # 6 个 Java 示例源码
    │   ├── BytecodeDemo.java      # 字节码：算术/循环/对象创建/异常/Lambda
    │   ├── JitWarmupDemo.java     # JIT 预热、OSR、分层编译、方法内联
    │   ├── EscapeAnalysisDemo.java# 逃逸分析与标量替换基准
    │   ├── DiagnosticTarget.java  # 诊断靶场：线程状态/死锁/分配/CPU
    │   ├── OomDemo.java           # OOM 复现（-Xmx32m + 自动 dump）
    │   └── FullGcDemo.java        # 频繁 Full GC 直至 OOM（GC 日志）
    └── out/                       # 上述示例在 JDK 21.0.2 上的真实运行输出
        ├── BytecodeDemo.txt / BytecodeDemo.javap.txt
        ├── JitWarmupClean.txt / JitWarmupDemo.txt
        ├── EscapeAnalysis_{default,noEA,noAlloc}.txt
        ├── OomDemo.txt / FullGcDemo.txt / DiagnosticTarget.txt
        └── tool_*.txt             # jps/jstack/jstat/jcmd/jhsdb 采集结果
```

> 说明：`.hprof` 堆转储（约 22MB）与 `.class` 编译产物**未纳入仓库**（见文末"未提交内容"）。`out/*.txt` 已包含所有可核查的命令行输出，不影响复现。

## 示例清单

| 源码 | 覆盖知识点 | 关键真实输出 |
|---|---|---|
| `BytecodeDemo.java` | 栈式字节码、`iload/iadd/if_icmpgt/iinc`、`new/dup/invokespecial`、Exception table、`invokedynamic` | `javap` 反编译的真实指令流 |
| `JitWarmupDemo.java` | 热点探测、OSR 编译、Level 3→4 迁移、`made not entrant` 去优化、方法内联 | `-XX:+PrintCompilation` 事件日志 |
| `EscapeAnalysisDemo.java` | 逃逸 vs 不逃逸、标量替换、锁消除 | 三种配置的耗时对照 |
| `DiagnosticTarget.java` | TIMED_WAITING / RUNNABLE / BLOCKED 线程、死锁检测、CPU 线程、分配线程 | `jstack -l` 自动检出 Java 级死锁 |
| `OomDemo.java` | `Java heap space` OOM、`-XX:+HeapDumpOnOutOfMemoryError` 自动 dump | `java_pid*.hprof` 生成日志 |
| `FullGcDemo.java` | 频繁 Full GC → OOM 的完整证据链（`-Xlog:gc`） | 15 次 Full GC + 111 次 Young GC |

## 快速开始

在项目根目录执行（以下 `JH` 代表 `$JAVA_HOME/bin`，Windows 下需加 `.exe`）：

```bash
# 1. 一次性编译全部示例
javac -encoding UTF-8 -d jvmcode/out jvmcode/src/*.java

# 2. 字节码基础
java -cp jvmcode/out BytecodeDemo
JH/javap -c -p -classpath jvmcode/out BytecodeDemo   # 反编译查看字节码

# 3. JIT 预热（两次：一次看计时，一次看编译事件）
java -cp jvmcode/out JitWarmupDemo
java -cp jvmcode/out -XX:+PrintCompilation JitWarmupDemo

# 4. 逃逸分析三种配置对照（各循环 2000 万次）
java -Xmx64m -cp jvmcode/out EscapeAnalysisDemo
java -Xmx64m -XX:-DoEscapeAnalysis -cp jvmcode/out EscapeAnalysisDemo
java -Xmx64m -XX:-EliminateAllocations -cp jvmcode/out EscapeAnalysisDemo
```

> **Windows 控制台编码**：示例统一使用 `System.out.println` 拼接输出，规避了 `printf("%s")` 在 cp936 代码页下的中文乱码；编译务必带 `-encoding UTF-8`。

## 诊断工具实操

诊断靶场 `DiagnosticTarget` 运行 **90 秒后自动退出**（受控设计，不长期占用资源）。请另开一个终端保持它运行：

```bash
# 终端 A：启动靶场（90 秒窗口）
java -Xmx128m -cp jvmcode/out DiagnosticTarget 90

# 终端 B：在 90 秒内快速采集
JH/jps -l                                  # 找到 PID（下以 19056 为例）
JH/jcmd 19056 VM.version                   # JVM 版本
JH/jcmd 19056 VM.flags                     # 实际生效的 JVM 参数
JH/jcmd 19056 VM.uptime                    # 运行时长
JH/jcmd 19056 GC.heap_info                 # 堆信息（jmap -heap 的推荐替代）
JH/jcmd 19056 GC.class_histogram           # 类直方图（谁占内存最多）
JH/jcmd 19056 Thread.print                 # 线程栈（jstack 的推荐替代）
JH/jstack -l 19056                         # 线程栈 + 死锁检测（自动报告死锁环）
JH/jstat -gcutil 19056 1000 5              # GC 趋势：每 1 秒采样 5 次
JH/jstat -gcnew -h3 19056 500 4            # 新生代细节
JH/jhsdb jmap --heap --pid 19056           # 详细堆配置（Serviceability Agent）
JH/jcmd 19056 GC.heap_dump jvmcode/dumps/manual.hprof   # 主动抓取堆转储
JH/jcmd 19056 help                         # 查看该进程支持的全部诊断命令
```

**采集到的真实现象**（详见 `out/tool_*.txt`）：

- `jstack -l` 自动打印 `Found one Java-level deadlock`，`diag-deadlock-A` 与 `diag-deadlock-B` 互锁。
- 一次 dump 中可见 `RUNNABLE`（`diag-cpu-busy`）、`TIMED_WAITING`（`diag-sleeper`）、`BLOCKED`（死锁双方）三种状态。
- `jstat -gcutil` 显示 Eden 从 83% 回落到 18%，同时 YGC 从 13 增至 15——Young GC 正在发生的趋势证据。
- `GC.class_histogram` 中 `[B`（byte 数组）居首，与靶场分配线程一致。

### OOM 与频繁 Full GC 复现

```bash
# OOM：-Xmx32m，OOM 时自动生成 19MB 堆转储
java -Xmx32m -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=jvmcode/dumps/ -cp jvmcode/out OomDemo

# 频繁 Full GC 直至 OOM：带 GC 日志
java -Xmx64m -Xms64m -Xmn16m -Xlog:gc -cp jvmcode/out FullGcDemo
```

**预期结果**（非失败）：

- `OomDemo` 在分配第 16 个 1MB Block 时抛出 `java.lang.OutOfMemoryError: Java heap space`，并生成 hprof。
- `FullGcDemo` **退出码为 1 是预期行为**——该示例设计为最终 OOM。日志中 Full GC 从 `54M->38M` 逐步恶化到 `48M->48M`（零回收），共 15 次 Full GC、111 次 Young GC。这种"Full GC 后占用几乎不变"是内存泄漏的典型特征。

## 关键实测数据

| 观察项 | 结果 |
|---|---|
| 逃逸分析（2000 万次循环，`noEscape`） | 默认（标量替换）约 **5 ms**；`-XX:-DoEscapeAnalysis` 约 **110 ms**（约 20 倍差距） |
| JIT 编译日志 | `hotMethod` 呈现 Level 3 → Level 4 迁移；`%` 表示 OSR；旧版本标记 `made not entrant`（去优化） |
| 本机编译默认值 | `TieredCompilation=true`、`TieredStopAtLevel=4`、`CompileThreshold=10000`、`DoEscapeAnalysis=true` |
| JDK 21 工具变化 | `jmap -heap` **已移除**，实测报错提示改用 `jhsdb jmap`；推荐统一使用 `jcmd` |
| 线程 nid 差异 | 本机 Windows 的 jstack 输出 `nid=13680` 为**十进制**；传统 Linux 常为十六进制，排障时需注意 |

## 注意事项与验证边界

1. **竞态数值不确定**：`volatile++` 丢失更新、逃逸分析耗时等每次运行会不同，属正常现象；请以趋势判断而非逐位比对。
2. **JitWarmupDemo 的毫秒分辨率**：单次方法调用耗时小于 1ms 时会显示 0ms，`PrintCompilation` 日志才是 JIT 行为的可靠证据。
3. **微基准非 JMH**：`EscapeAnalysisDemo` 与 `JitWarmupDemo` 用于教学观察趋势，严谨性能结论请用 JMH 在目标环境验证。
4. **堆转储安全**：hprof 含堆内全部对象（可能有密码、令牌、业务数据），体积大；采集、传输、保存需受控，用完及时清理。
5. **未做反汇编验证**：本机 JDK 缺少 hsdis，`-XX:+PrintAssembly` 无法输出汇编，因此未从机器码层面核对屏障/优化指令。
6. **MAT / VisualVM 未安装**：堆转储分析部分为官方标准使用流程说明，非实操截图。
7. **诊断靶场受控**：`DiagnosticTarget` 90 秒自动退出；OOM/Full GC 示例均限定小堆（32m/64m），不会长期影响系统。

## 技术依据

- Oracle JDK 21 官方文档 — [Diagnostic Tools and Commands](https://docs.oracle.com/en/java/javase/21/troubleshoot/diagnostic-tools.html) / [Troubleshooting Guide](https://docs.oracle.com/en/java/javase/21/troubleshoot/troubleshooting.html)
- OpenJDK [JEP 165: Compiler Control](https://openjdk.org/jeps/165)
- 本机 JVM flag 实测：`java -XX:+PrintFlagsFinal -version`、`jcmd <pid> VM.flags`
- Eclipse MAT：https://www.eclipse.org/mat/ ；VisualVM：https://visualvm.github.io/

## 未提交内容

以下文件存在于作者工作区但**不在本仓库**中，以保持仓库轻量、避免敏感信息泄露：

- `jvmcode/dumps/*.hprof`：约 22MB 堆转储二进制，含潜在敏感数据（文档已说明可安全删除）
- `jvmcode/out/*.class` 与 `*.pid`：编译产物与临时文件（由 `.gitignore` 排除，可随时用上面的 `javac` 命令重建）

配套的技术博客 Markdown 与配图 PNG 保留在作者工作区，未纳入本仓库。

---

# 关于作者

> 源码猿（master336）—— 一个把「踩过的坑」写成「别人脚下的路」的技术作者。

## 一句话介绍

**源码猿（master336）**，现就职于**某公司**，担任**高级技术架构师 / 产品售前专家**（腾讯云开发者社区认证）。长期深耕 Java 后端与分布式架构，近年将主要精力投向 **AI Agent、大模型私有化部署与工程化落地**，坚持用「能跑通、可复现、讲原理」的标准写每一篇文章。

## 身份与平台

| 平台 | 主页 | 身份 / 荣誉 |
| --- | --- | --- |
| CSDN 博客 | [master336.blog.csdn.net](https://master336.blog.csdn.net) | 人工智能领域**新星创作者**，原力等级 **298**，累计获赞 **461** 次、评论 **86** 条 |
| 腾讯云开发者社区 | [cloud.tencent.com/developer/user/1558800](https://cloud.tencent.com/developer/user/1558800) | 认证作者 · 某公司｜高级技术架构师、产品售前专家 |

## 技术视野

作者的写作版图横跨「从底层到应用、从传统工程到 AI 原生」的完整链路：

- **后端与架构**：Java、Spring / SpringBoot / SpringCloud、微服务架构、Maven
- **数据与存储**：MySQL、Redis、PostgreSQL、Greenplum、GaussDB、ETL 与大数据处理
- **运维与基础设施**：Linux、Nginx、操作系统、网络协议（TCP/UDP、HTTP/HTTPS、OSI 七层模型）、RabbitMQ
- **前端与客户端**：JavaScript、CSS、Vue.js、HTML、Android、微信小程序
- **AI 与智能化**：机器学习、NLP、图像处理、数据分析、AIGC
- **AI 工程化（近期主线）**：AI Agent 架构与多智能体协同、Ollama / ComfyUI 私有大模型部署、MCP 协议、Skill 资产化、大模型评测与上下文召回

## 写作风格

不同于「Hello World 式」的速食教程，作者的文章有三个鲜明特点：

1. **讲透原理** —— 不满足于告诉你「怎么做」，更在意解释「为什么这么做」；
2. **给出可落地的工程** —— 完整目录结构、核心代码、硬件选型、避坑清单，拿来就能改；
3. **有数据、有出处** —— 明确区分哪些是实测、哪些是预测、哪些不可横向比较，拒绝拍脑袋结论。

近期在腾讯云开发者社区连续产出《用 CodeArts 把一个自托管云相册真正做完》《Ollama 私有大模型部署与生态配置完全指南》《从零构建 AI Agent：一份写给工程师的深度开发指南》《一次讲透 HTTP 与 HTTPS》等长文，几乎保持日更节奏。

## 联系方式

- CSDN：[https://master336.blog.csdn.net](https://master336.blog.csdn.net)
- 腾讯云开发者社区：[https://cloud.tencent.com/developer/user/1558800](https://cloud.tencent.com/developer/user/1558800)

---

## ☕ 支持作者

看到这里，说明你已经陪我读到了文章的最后。

如果这些文字曾经帮你**少踩一个坑、少熬一个夜、少走一次弯路**，那它就是有价值的。写作这件事，靠的不只是兴趣，还有一台够用的机器、几个付费的实验环境、以及愿意花在查证与实测上的时间。

**你的每一份支持，都会变成下一篇文章里的一个真实实验、一次更深入的拆解。**

> 不用有压力 —— 一杯咖啡的钱，就足够让我开心很久。
> 当然，一个点赞、一条评论、一次转发，同样是最好的鼓励。

### 打赏渠道

<div align="center">

| 微信支付 | 支付宝 |
| :---: | :---: |
| ![微信支付二维码](images/wx.png) | ![支付宝二维码](images/zfb.jpg) |
| *推荐使用微信支付* | *支持信用卡 / 花呗付款* |

</div>

### 不打烊的支持方式

如果不方便打赏，下面这些同样珍贵：

- 👍 **点赞** —— 让更多人看到这篇内容
- ⭐ **收藏** —— 下次要用时能第一时间找到
- 💬 **评论** —— 你的问题常常是下一篇选题的起点
- 🔗 **转发** —— 把有用的东西分享给需要的朋友

感谢每一位读到这里的人。我们下篇文章见。

---

*Made with ❤️ by 源码猿（master336）*
