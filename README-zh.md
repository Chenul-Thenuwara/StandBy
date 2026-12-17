# Nightstand 中文版（基于 Chenul-Thenuwara/StandBy）

把 [nightstand.dev](https://nightstand.dev) 那个开源安卓"待机模式"床头时钟做成了中文可用版本：界面全中文、可随时在中文和英文之间切换、其它语言可以从网络下载语言包。

上游项目：`https://github.com/Chenul-Thenuwara/StandBy`（MIT 协议，默认分支 `dev`，本仓库基线 v1.26）。

## 这一版改了什么

### 1. 语言系统（原来完全没有）

原版没有任何 i18n：`res/values/strings.xml` 里只有 3 条字符串（应用名、磁贴名、通知监听标签），450 多条界面文案全部硬编码在各个 Kotlin 文件里。这一版新增：

- `app/src/main/java/app/nightstand/i18n/Lang.kt`：语言状态（Compose state，切换即时重绘，无需重启）、词典查找、正则规则、语言包加载与下载。
- `app/src/main/assets/lang/zh.json`：内置简体中文，408 条整句 + 39 条正则规则。
- 界面代码中所有用户可见文案都改成 `T("English")`，`T()` 是 idempotent 的——查不到就原样返回，所以漏翻的地方只会显示英文，不会崩。
- 设置页顶部新增**语言**卡片：简体中文 / English 一键切换，切换后通知渠道名称同步更新。

### 2. 其它语言：从网络下载

设置 → 语言 → 更多语言，填一个"语言索引"地址即可列出并下载其它语言包。JSON 格式和内置中文一样：

```json
{
  "code": "ja",
  "name": "日本語",
  "exact": { "Done": "完了", "Snooze": "スヌーズ" },
  "rules": [["^(.+) · Incoming call$", "$1 · 着信"]]
}
```

索引文件（默认指向 `https://nightstand.dev/lang/index.json`，可改成任何你自建的地址）：

```json
{ "packs": [
  { "code": "ja", "name": "日本語", "url": "https://example.com/lang/ja.json" }
] }
```

下载的语言包保存在 app 私有目录 `files/lang/<code>.json`，解析失败会提示而不影响当前语言。

### 3. 顺手修掉的真 bug（都影响中文用户）

| # | 问题 | 原因 | 修法 |
|---|---|---|---|
| 1 | 中文系统里闹钟/计时器/来电的按钮点不动 | 通知按钮靠英文词表匹配（`snooze`/`stop`/`answer`…），中文时钟应用的按钮是"稍后提醒/停止/接听" | 词表补中文，`AlarmFeed`/`TimerFeed`/`CallFeed` |
| 2 | 中文城市搜不到天气 | 地理编码接口固定 `language=en`，用中文查询返回空 | 跟随 app 语言传 `zh` |
| 3 | 12 小时制时间显示成"7:10 AM" | `amPm()` 永远返回英文 | 中文按"上午 7:10"排序，新增 `formatClockAmPm()` |
| 4 | 日期排成"星期五, 12 十二月" | `DateTimeFormatter` 用英文顺序的 pattern | `Lang.pattern()` 按语言映射 `M月d日 EEEE`、`yyyy年M月` 等 |
| 5 | 城市名、月相、天气标签翻不了 | 这些字符串在数据层是硬编码值，且城市名被当作设置项存储 | 存储仍用英文 id，显示走 `label`；月相/天气在单一出口包 `T()` |
| 6 | 切换语言后通知渠道名还是旧的 | `NotificationChannel` 只在创建时设置名称 | 切换语言时重建渠道 |
| 7 | 闹钟通知标题"闹钟"被当成闹钟名显示 | 只判断 `equals("alarm")` | 同时判断"闹钟/警报" |

### 4. 另外的优化

- 城市选择器加了中文搜索（输入"伦敦"能找到 London）。
- 设置里的城市列表用中文顿号连接，不再是英文逗号。
- 系统语言是中文时，首次启动自动进入中文。

## 编译

需要 JDK 17、Android SDK Platform 37.2（`compileSdkMinor = 2`）、Build-Tools 36+。

```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
JAVA_HOME=/path/to/jdk17 ./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。

注意：仓库里的 `gradle.properties` 沿用了上游设置，Gradle 守护进程给 4 GB 堆、Kotlin 守护进程默认也不小，在 4 GB 内存的小机器上会被 OOM 掉（编译到 `compileDebugKotlin` 时进程被系统杀掉）。内存不到 8 GB 的话，先把项目里的 `gradle.properties` 换成下面这几行再编译：

```properties
org.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8
org.gradle.caching=true
org.gradle.parallel=false
org.gradle.workers.max=2
kotlin.daemon.jvmargs=-Xmx1024m
android.useAndroidX=true
kotlin.code.style=official
```

大内存机器不用动，保持原样即可。

已验证的构建结果：

- `BUILD SUCCESSFUL`，0 error（上面那套低内存设置，4 GB Linux 机器）。
- APK 元信息：`package: app.nightstand`，`versionName 1.26 (versionCode 27)`，`minSdk 29`，`targetSdk 35`。
- 解包确认 `assets/lang/zh.json` 已打进 APK。

## 自检

```bash
python3 tools/check-translations.py
```

检查代码里每一个 `T("…")` 是否都能在 `zh.json` 里命中整句或正则规则，并验证正则能编译。当前结果：语言包 463 条整句 + 42 条规则，代码中 `T()` 调用全部命中，未命中 0 处（纯数字/时间区间由 NUMERIC 规则豁免）。

## 签名

仓库里的 Release 包用社区密钥签名，方便直接安装、互相升级：

```bash
JAVA_HOME=/path/to/jdk17 ./gradlew :app:assembleRelease
```

需要根目录有 `keystore.properties`（已被 `.gitignore` 排除）：

```properties
storeFile=keystore/nightstand-zh.jks
storePassword=…
keyAlias=nightstand-zh
keyPassword=…
```

签名证书 SHA-256：`28:1F:9B:89:A0:EC:7E:05:B4:1D:49:5D:92:2F:67:61:18:50:62:68:4E:87:A7:10:4E:05:2A:7E:38:45:F2:44`

自签的包只能用同一把钥匙升级，换钥匙就得先卸载。debug 包和 release 包的 `versionCode` 都是 27，两者互装需要先卸载旧的。

## 许可

上游 MIT，本改版同样 MIT。上游的 `README.md`、`LICENSE` 原样保留。