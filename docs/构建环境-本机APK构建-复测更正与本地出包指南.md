# 构建环境 · 复测更正：本机现在可以本地出 APK（含本地出包指南）

> **给接手本仓库的 Agent / 开发者的结论（2026-12-13 实测，范围见 §0）**
>
> 同目录的《[构建环境-本机APK构建受限说明](./构建环境-本机APK构建受限说明.md)》写于 2026-12-12，
> 其核心结论「本机必定出不了 APK」**作为机器级判断已经错了**：本机用完整链路产出过 APK
> （`./gradlew assembleDebug` → `BUILD SUCCESSFUL in 1m 17s`，3.9 MB）。
>
> 但**别把这句话当成「随便哪都能跑」**：能否落地取决于**执行上下文的沙箱**，不是「人 vs AI」——
> 有的 agent harness 完全不拦（Hermes 工具进程树实测三次成功），有的会拦 `utimensat`（见 §0 第三行）。
> 先在你的上下文里跑 §0 的验证探针，再决定本地还是 CI。
>
> - **可以本地出 debug 包自测**（前提见 §0：你的上下文要能过探针），不必再等 CI 一轮
> - **正式发版仍走 CI**（`.github/workflows/android.yml`），但理由是「签名材料放 secrets + 产物可复现」，不是「本机物理不可能」
> - **原文档 §5.3「一条红线：不要在本地跑 `./gradlew`」已作废**，别再据此绕路

---

## 0. 适用范围：这条结论对「谁」成立（2026-12-13 同日复核，11:00 再更正一次）

「本地能不能出包」**既不只按机器、也不按「人 vs AI」分，而是按执行上下文的沙箱**分。
2026-12-13 同一天、同一台机器、同一目录，三种上下文里出现两种结果：

| 执行上下文 | 能否本地出包 | 证据 |
| --- | --- | --- |
| **人工终端**（你自己开的 shell / IDE 终端） | ✅ 可以 | 2026-12-13 10:43 产出 `app-debug.apk` 3,988,648 B、`sha256=cfddc37c…`；中间件齐全（`mergeExtDexDebug/classes.dex` 6.7M、`processed_res/debug/out/resources-debug.ap_` 728K、`MainActivity.dex`），`~/.gradle/caches` 已落数百 MB 的 AGP/androidx 依赖 —— 不是拷来的包 |
| **Hermes 工具进程树**（`hermes_cli.main … gateway run` 之下执行） | ✅ 可以 | **10:43** `assembleDebug` → `BUILD SUCCESSFUL in 1m 17s`；**10:53** 重跑 → `BUILD SUCCESSFUL in 1m 2s`；**10:58:42** 跑本文档引用的那条命令 `./gradlew :capacitor-android:packageDebugResources --rerun-tasks` → `BUILD SUCCESSFUL in 1s`；同进程树内 `touch` = OK、JVM `setLastModifiedTime` = OK；该包已装进 `Pixel_API34` 模拟器并正常启动（`Status: ok`，1260 ms） |
| **另一类 agent 沙箱**（报告这格的那次会话，10:52） | ❌ 仍被拦 | 同一目录 `./gradlew :capacitor-android:packageDebugResources --rerun-tasks` → `values.xml: 不允许的操作`（BUILD FAILED in 3s）；该进程树内 `touch` 与 JVM `Files.setLastModifiedTime` 一律 EPERM，**沙箱开关（含 `dangerouslyDisableSandbox`）结果相同** |

**推论（关键）：判据必须在「准备执行构建的那个上下文」里跑，而且「Agent 会话」不是一个统一的东西。**
不同 agent harness 的沙箱策略不同——有的拦 `utimensat`，有的完全不拦；所以「AI 助手出不了包 / 出得了包」这两种说法都不该写进仓库当通则。
在人工终端里跑出两个 `OK`，不能据此断定某个 agent 沙箱里也能构建；反之亦然。原文档 §6 那两条命令本身没错，错在没强调「同上下文」这四个字。

**实际怎么分工**

| 想做的事 | 谁来做 |
| --- | --- |
| 快速自测、验 UI 改动、装机看效果 | 人工终端跑 §1 的流程，1 分钟出包 |
| 正式包、要签名的 release 包、可复现交付 | 交给 CI（`android.yml`），别在本地签 |
| 让 AI 助手改完代码顺手出包 | 先在该助手自己的上下文里跑一遍本文档「验证探针」，`OK` 就让它出，`BLOCKED` 就让它推 CI 触发——别按「AI 一律不行」预设 |

---

## 1. 本地出包（复制即用，2026-12-13 全链路验证过）

```bash
cd pm-mobile

npm run build:apk            # vite build --base / --outDir dist-apk
npx cap sync android         # 实测 0.032s 完成，不再报 EPERM

cd android
./gradlew assembleDebug      # 实测 BUILD SUCCESSFUL in 1m 17s（82 tasks，增量）
ls -lh app/build/outputs/apk/debug/app-debug.apk
```

实测产物：

```
-rw-rw-r-- 3.9M  pm-mobile/android/app/build/outputs/apk/debug/app-debug.apk
sha256     cfddc37cb4f4f293460609f1b4b8fb3034cd522b602ded39c3f5c034a2027ca6
```

说明：

- `app-debug.apk` 用 Android debug keystore 签名，**可直接侧载自测**，不可对外发布
- Gradle 8.2.1 发行包早已缓存在 `~/.gradle`（约 466 MB），原来那条「一拉 100 MB、70 B/s、卡几十分钟」的风险已不存在
- 首次构建（含资源合并、dex）约 1～3 分钟；改 web 资源后重跑通常 1 分钟左右
- `npx cap copy` / `npx cap sync` 现已正常；`pm-mobile/scripts/sync-web.mjs`（node `fs.cpSync`）仍可作为不依赖 Capacitor 的替代同步方式，但不再是必需

## 2. 复测证据（原文档 §3 的每一项都反过来了）

| 探针 | 原文档记录（2026-12-12） | 2026-12-13 实测 |
| --- | --- | --- |
| `touch -d '2020-01-01' <f>`（coreutils → `utimensat`） | ❌ EPERM | ✅ OK（`stat` 显示 2020-01-01） |
| JVM `Files.setLastModifiedTime` | ❌ EPERM | ✅ OK（1970-01-01） |
| `python3 os.utime` | ✅ | ✅ |
| 同目录 `Files.copy(REPLACE_EXISTING + COPY_ATTRIBUTES)` | ❌ EPERM | ✅ OK |
| 跨卷（ext4 `/home` ↔ tmpfs `/dev/shm`）`COPY_ATTRIBUTES` | ❌ EPERM | ✅ OK |
| 带旧 mtime 的 AGP 式属性复制 | ❌ EPERM | ✅ OK（目标文件 mtime 正确保留 1700000000000） |
| 项目真实目录（含中文路径 `物业工程维保计划系统`）内以上全部 | ❌ | ✅ 全部 OK |
| `npx cap sync android` | ❌ | ✅ 0.032s，`git status` 无变化 |
| `./gradlew assembleDebug` | ❌ `:capacitor-android:packageDebugResources` 挂 | ✅ `BUILD SUCCESSFUL in 1m 17s` |

复现判据（30 秒，原文档 §6 那两条，建议每次换环境重跑）：

> ⚠️ **必须在「准备执行构建的那个上下文」里跑**。人工终端跑出 `OK` 不代表 Agent 会话能构建（§0 已证）。

```bash
# 1) C 层面
f=$(mktemp) && (touch -d '2020-01-01' "$f" && echo "touch=OK" || echo "touch=BLOCKED") && rm -f "$f"

# 2) JVM 层面
cd "$(mktemp -d)" && cat > T.java <<'EOF'
import java.nio.file.*;import java.nio.file.attribute.FileTime;
public class T{public static void main(String[] a)throws Exception{
 Path p=Files.createTempFile("t",".txt");
 try{Files.setLastModifiedTime(p,FileTime.fromMillis(1L));System.out.println("jvm=OK");}
 catch(Exception e){System.out.println("jvm=BLOCKED "+e.getMessage());}
 p.toFile().delete();}}
EOF
java T.java
```

两条都 `OK` → 这个上下文里可以出包（本文流程）；任一 `BLOCKED` → **这个上下文**里回到 CI-only，别跟 AGP 死磕。

## 3. 原文档哪几句现在会误导人

| 原句（短引用） | 现在的状态 |
| --- | --- |
| 「`assembleDebug` 在本机**必定失败**」 | 作为**机器级**判断已过期（人工终端实测成功 1m17s）；作为**Agent 会话内**的判断仍成立（同日复测失败） |
| 「`npx cap copy` / `cap sync`（同样失败）」 | 人工终端已过期：实测正常 |
| 「**不要在本地跑 `./gradlew`**」/「一条红线」 | **收窄为**「Agent 会话内不要跑」；人工终端该跑就跑，它是现在最省事的自测路径 |
| 「会先从 services.gradle.org 拉 100MB 发行包（约 70B/s）」 | 已过期：发行包已在 `~/.gradle` 缓存（273M，含 wrapper dist） |
| 「机制：可能是 LSM / seccomp 按二进制路径或签名建立的规则」 | **仍无证据**，不建议沿用这个猜测（按上下文差异看，更可能是按**进程树**而非按二进制） |

**仍然成立、建议保留的部分**：§4 的影响面分档（本机构建没全坏）、§2 的排除法结构、§5.2 否决 `LD_PRELOAD` 垫片的理由、§6 换机器先跑两条判据的思路（但要按 §0 在同一上下文里跑）。

## 4. 为什么会变，我不知道（也不该猜）

没有证据说明限制为何出现、为何会随上下文不同。已知的只有事实：**人工终端放行、Agent 进程树被拦，且 `dangerouslyDisableSandbox` 也改变不了后者**。所以更可能是「策略挂在长期驻留的 Agent 守护进程上、由子进程继承」，而不是「系统策略时好时坏」——但这仍是推测，没有验证。

**不要为了解释它去改任何系统配置**（不要加 `LD_PRELOAD` 垫片、不要动 AppArmor/LSM 规则）——按 §0 判断上下文即可。

## 5. 什么时候必须重测

出现以下任一情况，先按 §0 在自己的上下文里跑第 2 节那两条 30 秒判据，再决定本地出包还是走 CI：

- 换机器 / 重装系统 / 升级内核或 JDK
- 换了执行上下文（例如从人工终端改成让 Agent 构建，或反过来）
- `./gradlew assembleDebug` 突然报 `不允许的操作`（`EPERM`）/ `FileSystemException`
- 报错位置又落到 `packageDebugResources` 且指向某个 `values.xml`
- 安全策略（AppArmor / 防火墙 / 端点管控）有变动

## 6. 变更记录

| 日期 | 内容 |
| --- | --- |
| 2026-12-13 | 首版：复测推翻「本机必定出不了 APK」，附本地出包实测流程与产物哈希；原文档 §5.3 红线作废 |
| 2026-12-13（同日复核） | 补 §0「适用范围」：同一天里**人工终端能出包、Agent 会话仍被拦**（10:52 复跑 `packageDebugResources --rerun-tasks` 仍报 `values.xml: 不允许的操作`），判据必须同上下文跑；§3 相应把「作废」收窄为「按上下文」 |
| 2026-12-13 10:58 | §0 再更正：**被拦的是「某一类 agent 沙箱」，不是「所有 Agent 会话」**。Hermes 工具进程树（父进程 `hermes_cli.main … gateway run`）同一命令实测 `BUILD SUCCESSFUL in 1s`，`assembleDebug` 全天三次成功，APK 已装进 `Pixel_API34` 启动（`Status: ok`/1260 ms）。判据按 harness 分类，别按「人 vs AI」分类 |
