# GEO Monitor

## 开发入口与模块边界

后端根包为 `com.geomonitor`。先按业务找模块，再沿 `controller → service → repository` 查看接口、权限和 SQL。请求响应放在模块内的 `dto`，数据表映射放在 `entity`，联表结果放在 `repository.projection`。共享的枚举、常量、分页与通用错误放在 `common`。

| 业务 | 前端入口（frontend/src） | 后端模块及主要类 |
| --- | --- | --- |
| 登录、企业、成员、品牌 | App.vue、stores/session.js、views/admin | security、tenant、brand，成员维护由 MemberService 处理 |
| 知识与问题 | views/content、views/knowledge、views/question | knowledge、question、spreadsheet |
| 诊断及监测 | views/diagnosis、views/monitoring | monitoring 下的 DiagnosisService、MonitoringService、MonitoringSelection、BatchExecutionService |
| 报告和证据 | views/report、components/CitationEvidenceList.vue | report 下的 ReportService、ReportRepository、ChannelComparisonService，证据校验在 evidence |
| 账号、渠道及采集 | views/platform、views/account、views/collection | platform、account、collection，调度入口在 scheduler |

新增页面时先检查 `router/navigation.js` 的角色范围，复用 `components`、`styles/index.css` 和 `api` 中的请求封装。页面专有样式放在组件内，颜色和间距优先使用 `styles/variables.css`。服务端独立校验每次请求的企业、品牌和角色权限。

在 `frontend` 目录运行 `node --test test/api.test.js` 检查导航及接口契约，运行 `npm run build` 验证打包。切换旧版本后，后端请先停止旧应用并重新构建，避免旧包中的 Spring 组件残留在编译输出中。


GEO 监测与运营平台的一期文档和前端原型。

| 内容 | 路径 |
| --- | --- |
| 一期需求说明 | [docs/一期需求说明.docx](docs/一期需求说明.docx) |
| 系统开发说明 | [docs/系统开发说明.docx](docs/系统开发说明.docx) |
| 建设工作计划 | [docs/建设工作计划.docx](docs/建设工作计划.docx) |
| 前端原型 | [outputs/geo-ui-demo/index.html](outputs/geo-ui-demo/index.html) |

原型可在浏览器本地打开，使用静态示例数据。

## 版本管理

V1.5 是首个 Git 基线。日常维护使用 `docs/` 下的固定文件名。发布文档版本时，在同一次提交中同步三份文档的内部版本号，并给该提交打 Git 标签（例如 `v1.5`）。通过标签查看或取回对应版本的完整文档和原型。
Git 启用前的 Word 文档中记录了按文件名归档版本的流程。自 V1.5 基线提交起，以本节的 Git 版本管理流程为准。

## 本地启动

开发环境使用 JDK 17、Maven 3.9、Node.js 22.12+ 和 npm。

在仓库根目录打开两个终端。后端：

```powershell
cd backend
mvn spring-boot:run
```

前端：

```powershell
cd frontend
npm ci
npm run dev
```

打开 Vite 打印的本地地址（默认 `http://127.0.0.1:5173`）。工作台通过 Vite 代理访问后端的 `/api/v1/health`。后端默认监听 `127.0.0.1:8080`。如调整后端端口，请同时设置 `GEO_SERVER_PORT` 和前端的 `GEO_API_TARGET`。

构建命令分别为 `mvn package` 和 `npm run build`，在各自目录运行。默认配置可在没有 MySQL 的环境下启动健康检查。

### 使用本地 MySQL

本地开发使用 MySQL 8.4.11。由管理员创建空库 `geo_monitor_dev` 和该库专用账号，授予库内读写及迁移所需的 DDL 权限。应用使用专用账号。启用 `mysql` 配置后，Spring Boot 启动时运行 `backend/src/main/resources/db/migration/` 下的 Flyway 迁移。请使用空库初始化，已有迁移的开发库可直接重启。

在后端终端设置以下环境变量。将密码从本地凭据管理位置载入，避免把密码写进命令历史或版本库。

```powershell
$env:SPRING_PROFILES_ACTIVE = 'mysql'
$env:GEO_DB_USER = 'geo_monitor_dev'
$env:GEO_DB_PASSWORD = Read-Host 'MySQL 开发账号密码' -MaskInput
cd backend
mvn spring-boot:run
```

本工作区初始化时生成的密码保存在 Git 忽略的根目录 `.env.mysql.local`。如使用该文件，可在仓库根目录通过 `$env:GEO_DB_PASSWORD = (Get-Content -LiteralPath .env.mysql.local -Raw).Trim() -replace '^GEO_DB_PASSWORD=', ''` 载入密码，再启动后端。

默认连接 `127.0.0.1:3306/geo_monitor_dev`，要求 TLS。需要连接其他开发实例时，通过 `GEO_DB_URL` 覆盖连接地址。业务连接会话和 DATETIME 使用北京时间（UTC+8）。如自定义 JDBC URL，将 `connectionTimeZone` 设为 `%2B08:00`。

从 V16 升级前，备份数据库并停止旧版后端及采集代理。V17 将原有 UTC 时间迁移到东八区，趋势和对照按迁移后的采集日期分组。部署新版后再启动新版采集代理，租约以带 UTC 标记的时刻返回。若回退到旧版，从升级前备份恢复数据库。

### 渠道 API Key

在 IDEA 后端运行配置增加 `GEO_CHANNEL_KEY_MASTER`，值为独立生成的 32 个随机字节的 Base64 字符串。重启后端并用平台管理员账号进入「平台与渠道配置」，在已绑定实现的 API 渠道点击「API Key」，可录入、替换或清除密钥。

密钥按渠道加密存储，页面只显示配置状态。未保存渠道密钥时仍可读取供应商环境变量。主动清除后会停止环境变量回退，重新保存密钥即可恢复使用。更换渠道实现后，需要为新实现配置密钥。保留加密主密钥以恢复已有密文，多实例使用相同的值。API 执行仍通过 `GEO_REAL_API_ENABLED` 开启。

### IDEA 启用 Redis Streams

在 `GeomonitorApplication` 的运行配置里保留 MySQL 环境变量，再添加以下环境变量：

| 变量 | 本地值 | 用途 |
| --- | --- | --- |
| `GEO_REDIS_STREAMS_ENABLED` | `true` | 到期计划和 API 任务分别使用独立流。IDEA 省略时使用 MySQL 轮询。 |
| `GEO_REDIS_URL` | `redis://127.0.0.1:6379` | Redis 地址。启用认证时通过本机环境变量传入实际连接地址。 |
| `GEO_REDIS_STREAM_KEY` | `geo:monitoring:due-plans` | 默认队列键。多个环境共用 Redis 时各用独立的键。 |

MySQL 保存计划状态和下次执行时间，消费时按企业、品牌和本轮到期时间复核。消费成功后确认并删除消息，超时未确认的消息可由其他消费者在默认 120 秒后重新领取。连通性恢复后，调度器继续从 MySQL 派发仍到期的计划。单次诊断、手动执行计划和设备领取保持原有入口。

### Compose 本地模拟环境

Compose 启动 MySQL 8.4.11、Redis 7.4.12、Spring Boot 和 Nginx 前端。默认入口为 `http://127.0.0.1:8088`。MySQL 和 Redis 使用独立数据卷，仅容器网络可访问。应用启用模拟采集和到期计划的 Redis Streams 消费，Redis 启用 AOF。

在安装 Docker 后，复制 `compose.env.example` 到 Git 忽略的 `.env.compose.local`，补齐本地数据库和管理员凭据。JWT 密钥填写至少 32 字节随机数据的 Base64 值。可在 PowerShell 执行 `[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))` 生成。首次管理员密码至少 12 字符。

```powershell
docker compose --env-file .env.compose.local config --quiet
docker compose --env-file .env.compose.local up --build --wait
Invoke-RestMethod http://127.0.0.1:8088/api/v1/health
docker compose --env-file .env.compose.local exec redis redis-cli ping
docker compose --env-file .env.compose.local restart backend
```

如果设置了自定义 `GEO_WEB_PORT`，健康检查使用相同端口。持续监测计划的到期轮询默认 60 秒，可用 `GEO_MONITORING_POLL_MS` 调整。创建、暂停、恢复以及手动触发计划会写入操作审计。生产 HTTPS、备份恢复、日志和告警留待正式部署验收。

### 首次登录与模拟联调

在同一个后端终端，启动前额外设置以下环境变量。平台管理员只在库中没有平台管理员时创建。初始密码至少 12 个字符，创建后可从环境变量删除。

```powershell
$env:GEO_BOOTSTRAP_ADMIN_LOGIN = 'geo-platform-admin'
$env:GEO_BOOTSTRAP_ADMIN_PASSWORD = Read-Host '首次平台管理员密码' -MaskInput
$env:GEO_SIMULATION_ENABLED = 'true'
```

登录平台管理员后先开通企业和初始企业管理员，再用企业管理员创建品牌及成员。模拟诊断、候选题和采集结果都使用本地样本。后端开启数据库配置后会自动应用迁移。完整步骤见 [一期模拟联调操作手册](docs/一期模拟联调操作手册.docx)。

本地单进程可使用启动时生成的 JWT 签名密钥。如需多个应用实例共用登录，请设置相同且保密的 `GEO_JWT_SECRET`，其值应为至少 32 个随机字节的 Base64 字符串。对外环境使用 HTTPS，并由受信任的入口传递协议。

### DeepSeek 网页采集本地启动

1. 确认本机已安装 Chrome，且 GEO 前后端已启动。企业管理员在「采集账号 → 设备管理」登记电脑并签发设备凭据，记下设备 ID。在 DeepSeek 采集账号详情绑定「网页端」、该设备和会话标识，并在「品牌授权」中添加需要采集的品牌。已有设备和绑定时直接复用。
2. 在仓库根目录打开 PowerShell。首次运行需安装采集进程依赖。将配置目录和会话标识替换为本机实际值。已有登录态时，沿用原来的绝对路径和会话标识。

   ```powershell
   Set-Location .\device-agent
   npm.cmd ci
   $env:GEO_AGENT_CHANNEL = 'WEB'
   $env:GEO_WEB_PROFILE_ROOT = 'D:/GeoAgent/profiles'
   $deepSeekSessionRef = 'report-web-live'
   npm.cmd run login -- $deepSeekSessionRef
   ```

   在专用 Chrome 窗口完成 DeepSeek 登录。看到聊天输入框后关闭这个窗口，让采集进程可以打开同一份配置。已确认登录仍有效时，可以跳过 `npm.cmd run login`。如果要续用本次联调的会话，配置根目录填仓库下 `backend/target/geo-web-profiles` 的绝对路径，会话标识沿用 `report-web-live`。日常使用可另选持久目录，并在新目录重新登录一次。

3. 在同一 PowerShell 窗口配置后端、设备和定位项，把示例设备 ID `9` 换成实际 ID。设备凭据通过遮罩输入。远程后端使用 HTTPS。

   ```powershell
   $env:GEO_AGENT_SERVER = 'http://127.0.0.1:8080'
   $env:GEO_AGENT_DEVICE_ID = '9'
   $env:GEO_AGENT_TOKEN = Read-Host '设备凭据' -MaskInput
   $env:GEO_WEB_SIGNED_IN_SELECTOR = 'a._546d736:visible'
   $env:GEO_WEB_COMPOSER_SELECTOR = 'textarea'
   $env:GEO_WEB_SEND_SELECTOR = '._52c986b:not(.ds-button--disabled)'
   $env:GEO_WEB_ANSWER_SELECTOR = 'div._4f9bf79:has(> .ds-message)'
   $env:GEO_WEB_ANSWER_READY_SELECTOR = '[aria-label="朗读"]'
   $env:GEO_WEB_ANSWER_TEXT_SELECTOR = '.ds-assistant-message-main-content'
   npm.cmd start
   ```

   这组定位项在 2026-12-11 的真实网页批次 86 验证通过，适用于当时的简体中文 Chrome 页面。采集进程点击可用的发送按钮，等待本轮回答的「朗读」控件出现，再读取正文、可见引用和截图。DeepSeek 页面结构或语言变更时需要重新核对定位项。

4. 回到采集账号详情，点击对应会话的「设备验证」，刷新确认状态为「设备已验证」。再从「AI 可见度诊断 → 真实端采集与渠道结果」选择已授权品牌、DeepSeek 网页端和一道已确认问题，创建批次并查看回答与证据。持续采集让 `npm.cmd start` 保持运行。只执行一次轮询时，可在发出验证请求或创建批次后执行 `npm.cmd start -- --once`。

#### 登录失效后恢复

1. 当会话显示「待重新授权」或采集返回 `LOGIN_REQUIRED` 时，在采集终端按 `Ctrl+C` 停止进程。
2. 在 `device-agent` 目录用**原配置根目录和原会话标识**再次执行 `npm.cmd run login -- $deepSeekSessionRef`。完成网页登录后关闭专用 Chrome 窗口。
3. 执行 `npm.cmd start`，在 GEO 点「设备验证」并等到「设备已验证」。采集进程可重新领取符合条件的暂停任务。若原任务已失败或取消，选原题创建新的网页采集批次。会话仍绑在同一设备时，可沿用原设备凭据和品牌授权。
4. 如果网页能手动打开聊天，但设备报 `CONTROL_NOT_FOUND`，核对第 3 步的控件定位。如果启动浏览器立即失败，先检查专用 Chrome 是否还占用同一配置目录。

API 模式下可从诊断页选取「网页批次的同题」。生成的报告会保留网页批次关联，也可在 API 历史报告中手动选择网页批次对照。系统按相同平台、北京时间日期、题目 ID 和正文快照配对。未配对任务和失败记录仍可查看，四项指标使用双方均有回答且已核验的数据。

### V1.26 按品牌开启自动分析

1. 启动新版后端，由 Flyway 执行 V23。先按下节启用核验模型。
2. 企业管理员在真实 API 模式下选择品牌，点击「开启自动分析」。默认关闭。确认后，系统将向核验模型发送品牌、问题、回答、关联事实和引用片段。
3. 发起一次诊断或监测。生成报告时，每条成功回答登记一个任务。部分失败时只分析成功回答，不补跑历史报告。建议保存在核验草稿中，人工保存前不改变正式指标。
4. 点击「关闭自动分析」可撤销品牌授权。已发送的请求仍可能计费。

接口前缀为 `/api/v1/brands/{brandId}/monitoring`。用 `GET /auto-review` 查看开关和模型状态，企业管理员可通过 `PUT /auto-review` 提交 `{"enabled":true}` 或 `{"enabled":false}`。用 `GET /reports/{reportId}/auto-reviews` 查看每条回答的状态、领取次数、重试次数、下次重试时间和最近错误码。

分析任务使用 MySQL，每个后端实例独立处理。环境变量 `GEO_AUTO_REVIEW_RETRIES` 默认 2，可选 0 至 3。超时、网络异常、限流和部分服务端错误可重试。进程中断后，90 秒租约到期可重新领取。次数按任务领取统计，可能与实际模型请求数不同。重试和恢复都可能产生额外费用。

### V1.25 管理员配置 AI 核验模型

升级前备份数据库。使用 mysql 配置启动后端，Flyway V22 新建 `review_model_config`。前后端一并升级，服务端仍须保管 `GEO_CHANNEL_KEY_MASTER`。

1. 使用平台管理员进入「平台与渠道配置」，点击顶部「配置核验模型」。核验配置对本实例所有企业生效，应先确认相关数据授权与费用。
2. 选择已启用并绑定实现的 API 渠道。核验沿用该渠道适配器和服务端端点，模型名、超时单独保存。DeepSeek 本次验证使用 `deepseek-flash` 和 15000 毫秒。超时范围 100–15000 毫秒。
3. 「复用渠道密钥」要求渠道已在后台保存 API Key，单独配置供应商环境变量不满足该条件。渠道换密后核验使用新密钥，清除后停止复用。「独立核验密钥」使用单独加密的凭据，同渠道编辑时留空保留，换渠道需重新填写。切换到复用模式会清除原独立密钥。核验配置不会修改采集参数或采集密钥。
4. 选择启用并保存。「已配置」说明渠道和凭据可用，模型名称、授权及余额需通过实际分析确认。用企业管理员或审核员进入真实 API 报告，选一条尚无 AI 建议和人工结论的回答，点击「AI 分析此回答」并核对建议。
5. 「立即停用」保留配置，阻止后续调用。已经发出的请求可能产生费用。「恢复环境配置」删除后台设置及独立密钥，历史环境配置可能立即生效。后台配置存在期间，即使停用或失效也不会回退。

### V1.24 自动初评与人工复核

备份数据库后使用 mysql 配置启动新版后端。Flyway V21 新建 `result_ai_draft`，不回填历史回答。前后端同时升级。

打开真实 API 报告，点击「自动初评」。默认在本地按品牌名称、推荐词及事实原文做文本匹配。请先确认识别目标。若企业 1 的品牌 1 显示为「测试品牌」，实际要识别百度，可在 IDEA 后端环境变量设置 `GEO_REVIEW_BRAND_1_1=百度`，重启后生效。其他品牌替换两个编号。已保存的模型建议保留生成时的目标，调整名称不会重写历史建议。

没有后台核验配置时，可由服务端单独配置以下变量。环境模式默认关闭，不复用采集渠道密钥。只使用经过企业授权的核验服务，开启后该实例各企业均可使用。

| 环境变量 | 配置要求 |
| --- | --- |
| `GEO_REVIEW_ENABLED` | 设置为 true 开启 |
| `GEO_REVIEW_API_ENDPOINT` | 兼容 Chat Completions 的完整 HTTPS 地址，本机 localhost 或 127.0.0.1 可用 HTTP |
| `GEO_REVIEW_MODEL` | 服务支持的模型名 |
| `GEO_REVIEW_API_KEY` | 通过环境变量提供的独立密钥，不提交 Git |

1. 企业管理员或审核员展开回答，先用「AI 分析此回答」验证单题。确认后会发送识别名称、问题、回答、关联事实修订和引用片段，可能产生费用。浏览报告不会调用模型。
2. 可搜索后选择「AI 分析筛选结果」。当前页面串行执行，每条最多等待 15 秒。停止或离开报告后不再提交下一条。已核验或已有模型建议的回答跳过。无效证据或服务异常会中止后续请求，已保存的建议可继续查看。
3. 「填入建议」只修改表单。对照原文、事实和引用后再保存。保存后整条回答以人工结论为准，未核验项仍计入分母。模型不会访问引用链接，正文片段匹配不证明链接真实有效。
4. 品牌简称、否定、歧义和语义改写可能导致本地匹配误差。缺少事实或引用时不生成完整总分。自动初评不写入正式趋势。

### V1.23 真实 API 报告核验

在「AI 可见度诊断」或「GEO 效果监测」打开真实 API 报告。企业管理员和审核员可展开回答，查看原文、模型、采集时间、关联事实修订和引用来源。选择品牌判定，逐项核验后点击「保存核验」。支持只看待核验、按平台或关键词检索。多人修改同一回答时，如提示记录已更新，请重开报告再核对。

- 提及率和推荐率按报告内同平台的全部监测问题去重，失败题也进入分母。
- 事实准确率和引用有效率以采集时的全部事实项和引用为分母，含未核验项。未确认正确或有效的项目不增加分子。失败任务保留已快照的事实分母。
- 指标旁列出分子与分母。分母为零显示「无样本」，缺少事实或引用时不算总分。有待核验项时显示暂定分。已保存的报告采集汇总保持原样，分析按 API-REVIEW-V1 重算。
- 如果没有事实，请在问题库关联已生效的知识库事实后重新采集。原报告不会自动补入事后新增的事实。模型正文链接需核验内容与出处，系统不会自动认定有效。
- 近 30 天按北京时间展示，真实 API 按报告生成日、模拟按采集日分别统计。当前核验入口仅用于真实 API 报告。

### V1.22 渠道请求设置

前后端一并升级，先备份数据库，再用 mysql 配置启动后端，Flyway 会补执行 V19、V20。平台管理员进入「平台与渠道配置」，选择平台的「渠道」，在 API 接口行点击「编辑」。保存后，下一次领取任务时读取新值。在途请求沿用原设置。

| 参数 | 允许范围 | 内置默认值 |
| --- | --- | --- |
| 单次超时 | 100–15000 毫秒 | 15000 |
| 最大重试次数 | 0–3 次 | 1 |
| 并发上限 | 1–32 | 2 |
| 请求间隔 | 0–60000 毫秒 | 500 |

留空继承服务端设置。点击「全部恢复继承」后需保存。并发和间隔优先使用渠道配置，其次使用平台环境变量，最后使用全局配置。所有企业共享同一平台额度。设为 0 次重试会关闭自动重试。

API 默认单次等待 15 秒并自动重试 1 次，可通过 `GEO_API_TIMEOUT_MS` 与 `GEO_API_RETRIES` 调整。自动重试覆盖限流、超时、网络错误及部分供应商 5xx。遇到限流时按供应商的 Retry-After 延后请求。暂停计划只影响后续调度，如需暂停当前批次，请在进度区单独操作。

### V1.21 异步 API 批次

前后端需要一起升级。先备份数据库，再在 IDEA 使用 mysql 配置启动后端，由 Flyway 执行 V19。旧批次不会重新派发。模拟采集仍直接返回 reportId，真实 API 提交返回 batchId，在诊断或监测页面查看进度和报告。重复提交相同的活动诊断会复用原批次。

| IDEA 环境变量 | 默认值 | 用途 |
| --- | --- | --- |
| `GEO_API_WORKERS` | 4 | 单实例工作线程数，1–32 |
| `GEO_API_PLATFORM_CONCURRENCY` | 2 | 每个平台跨实例共享的并发上限，1–32 |
| `GEO_API_PLATFORM_INTERVAL_MS` | 500 | 同平台请求最小间隔，0–60000 毫秒 |

在 IDEA 中可用 `GEO_API_DEEPSEEK_CONCURRENCY=1` 和 `GEO_API_DEEPSEEK_INTERVAL_MS=1000` 单独限制 DeepSeek。其他平台替换为对应编码。Compose 如需单独覆盖，也要将变量传入后端容器。

启用 Redis 后，API 任务流在 `GEO_REDIS_STREAM_KEY` 后追加 `:api`，消费组为 `api-workers`。Redis 中断时等待恢复。MySQL 保存进度，单次任务租约为 60 秒。暂停允许在途请求完成，取消后丢弃迟到结果且不生成报告。请求已发出时仍可能计费，进程在收到回答后、入库前退出也可能导致重复调用。

### 人工采样登记与审核

运营或企业管理员可在「AI 可见度诊断 → 人工采样登记与审核」选择当前品牌的已确认问题和实际采样渠道，填入采样时间、回答原文，并提供引用链接或 PNG 截图。提交不依赖采集账号或设备在线。

审核员或企业管理员查看证据并审核，驳回须填写原因。通过后在「真实端采集与渠道结果」回查对应批次，结果标为「人工采样」。待审核和驳回记录留在审核列表，自动网页同题对照仍使用网页自动采集批次。

### Android 采集进程

在 `device-agent` 目录执行 `npm.cmd test` 可复跑模拟 Appium 验证，覆盖登录验证、完整回答、截图、设备断开和恢复。

真实联调时，在管理员后台登记 Android 设备、签发凭据并绑定 DeepSeek Android 会话。采集机启动仅监听本机的 Appium 与 UiAutomator2，手机直接在 App 内完成登录。本机 JSON 配置包含以下字段，文件路径通过 `GEO_ANDROID_PROFILE` 指定。

| 配置字段 | 内容 |
| --- | --- |
| `sessionRef`、`udid` | 后台绑定的会话标识与真实 Android 设备序列号 |
| `appPackage`、`appActivity` | 已安装 App 的包名和启动 Activity。需要等待另一个 Activity 时可加 `appWaitActivity` |
| `selectors.signedIn`、`selectors.loginRequired` | 已登录账号标记和登录或人工验证页控件 |
| `selectors.newChat`、`selectors.composer`、`selectors.send` | 新对话、提问输入框和发送控件 |
| `selectors.answer`、`selectors.answerReady` | 本轮回答容器和容器内仅在回答完成后可见的标记 |
| `selectors.answerText` | 可选，容器内各段正文控件，按顺序读取 |

每个控件使用 `{"using":"accessibility id","value":"控件标识"}` 格式，定位方式也可用 `id`、`xpath` 或 `-android uiautomator`。将 `GEO_AGENT_CHANNEL` 设为 `APP_ANDROID`，配置 `GEO_AGENT_DEVICE_ID`、`GEO_AGENT_TOKEN`、`GEO_AGENT_SERVER` 后执行 `npm.cmd start`。Appium 默认地址为 `http://127.0.0.1:4723`，可用 `GEO_APPIUM_SERVER` 覆盖。一个进程只读取本机配置所指定的 Android 会话。

### iOS 采集进程

真实联调时，在后台登记 iOS 设备、签发凭据并绑定 DeepSeek iOS 会话。采集进程与 Appium XCUITest 驱动运行在同一 macOS 节点。先用 Xcode 完成设备配对和 WebDriverAgent 签名，提前准备 WDA 实例，再由管理员直接在 App 内登录。

将 `GEO_AGENT_CHANNEL` 设为 `APP_IOS`，用 `GEO_IOS_PROFILE` 指定本机配置文件的绝对路径，沿用通用设备凭据和服务器变量。配置包含 `sessionRef`、设备 `udid`、已安装 App 的 `bundleId` 和与 Android 相同含义的 `selectors`。iOS 控件可用 `accessibility id`、`id`、`xpath`、`-ios predicate string` 或 `-ios class chain` 定位。可选项包括 `updatedWDABundleId`、`usePreinstalledWDA`，或成对配置 `xcodeOrgId` 和 `xcodeSigningId`。首次签名与安装在联调环境预先完成。

### Windows 客户端采集进程

设备进程通过本机 Windows PowerShell 和 Microsoft UI Automation 操作已经打开的客户端。联调时，后台选择 Windows 渠道并绑定采集电脑和会话。采集进程与目标客户端在同一 Windows 用户会话中运行。客户端下载、启动和登录由管理员完成。

本机 JSON 配置的绝对路径通过 `GEO_WINDOWS_PROFILE` 指定。配置需要 `platformCode`、`sessionRef`、`executablePath` 和 `windowTitle`。程序只操作与完整可执行文件路径、窗口标题同时匹配的唯一窗口。

| 控件配置 | 作用 |
| --- | --- |
| `selectors.signedIn`、`selectors.loginRequired` | 已登录标记与登录或人工验证页控件 |
| `selectors.newChat`、`selectors.composer`、`selectors.send` | 新对话、可通过 ValuePattern 写入的输入框、可通过 InvokePattern 点击的发送按钮 |
| `selectors.answer`、`selectors.answerReady` | 本轮回答和回答容器内的完成标记 |
| `selectors.answerText` | 可选，回答容器内支持 TextPattern、ValuePattern 或暴露文本名称的正文控件 |

控件使用 `{"automationId":"控件 ID"}` 或 `{"name":"控件名称"}`。同时填写时，两个条件都要满足。`GEO_AGENT_CHANNEL` 设为 `DESKTOP_WINDOWS`，设备凭据和后端地址使用与网页、Android 相同的变量。运行 `npm.cmd test` 可复跑模拟控件测试。Windows 首轮回写回答正文，引用与截图的实际可获取范围在选定客户端后核验。

### 真实 API 诊断联调

在 IDEA 的后端运行配置或启动终端中设置 `GEO_REAL_API_ENABLED=true`，并设置所需的 `DEEPSEEK_API_KEY`、`DASHSCOPE_API_KEY`。密钥只保存在后端环境中。百炼 Key 如使用专属业务空间或其他地域，设置与 Key 匹配的 `DASHSCOPE_API_ENDPOINT`。DeepSeek 可用 `DEEPSEEK_API_ENDPOINT` 覆盖默认地址。端点配置使用完整 Chat Completions URL。模型可用 `DEEPSEEK_MODEL`、`DASHSCOPE_MODEL` 覆盖，默认分别为 `deepseek-flash`、`qwen-plus`。

在「AI 可见度诊断」选择一个或多个平台，按核心题优先取 1–100 道已启用题，默认 1 道。真实请求只发送题目正文，调用可能产生费用。报告按所选平台展示成功、失败和原文。接口返回引用时记录来源，可在报告详情中逐项核验。报告转持续监控沿用相同题集和渠道。真实 API 开关开启时，新建诊断和计划采用 API 模式。历史模拟计划继续使用原模式，运行时需开启模拟开关。
