# Kafka 监控插件设计文档

| 项 | 内容 |
| --- | --- |
| 文档版本 | v0.1（设计评审稿） |
| 日期 | 2026-12-06 |
| 插件目录 | `plugins/kafka-monitor-plugin` |
| 插件标识 | `kafka-monitor-plugin` |
| 页面入口 | `/{JARBOOT_HOME}/fe/kafka-monitor-plugin/index.html` |
| 接口前缀 | `/api/jarboot/plugin-kafka` |
| 原型 | `docs/prototype/index.html`，截图见 `docs/prototype/shots/` |
| 状态 | 原型已按 6 轮反馈调整，本文用于评审后进入编码 |

---

## 1. 背景与目标

### 1.1 业务背景

Kafka 业务程序以高可用方式部署在两台机器上，两台运行同一套程序、使用同一个消费者组。Kafka 会在实例之间自动分配分区，因此：

- 两台机器可能消费不同的 Topic；
- 也可能消费同一个 Topic 的不同分区；
- rebalance 发生后，同一分区的归属会转移，历史分钟数据不能按“当前归属”回溯重算。

业务程序按分钟输出运行统计（JSON），希望在不改业务代码的前提下，由 Jarboot 插件完成采集、入库、聚合和可视化；同时通过 Kafka Admin API 只读查看多套 Kafka 集群的元数据。

### 1.2 设计目标

1. **分钟级监控**：采集每分钟的生产成功数、消费成功数、失败数，计算速率，支持按时间窗口累计。
2. **Topic 下钻**：从概览点击 Topic 进入明细，页面结构与概览一致，只把统计粒度收敛到单个 Topic。
3. **节点视角**：同一套程序的两台机器分别上报，支持“全部节点 / 单节点”切换，能看出 rebalance 后的消费归属。
4. **SFTP 为主**：跨机器采集默认走 SFTP，不要求共享存储；同时保留本机目录、共享挂载和 Jarboot 节点模式。
5. **Kafka Admin 只读**：支持多集群切换，查看 Broker、Topic、分区副本、消费者组、成员分配、Topic 配置，以及分区消费进度和消费延迟趋势。
6. **工程可落地**：配置可持久化、密码脱敏、采集可恢复、查询有索引、异常可观测，不引入独立中间件。

### 1.3 非目标

- 不做 Topic 创建/删除、分区扩缩、配置修改、Offset 重置、消息查看与重放。Admin 的“写”只发生在插件本地集群配置，不写 Kafka。
- 不做告警通知、值班排班、SLA 报表。本期只提供页面和查询接口。
- 不做多租户隔离。沿用 Jarboot 登录体系，写操作要求管理员角色。
- 不替代 JMX/Prometheus 指标。生产/消费数据来自业务程序输出的统计文件，Admin 数据来自 Kafka Admin API。
- 不在本期实现“节点模式”的远程采集闭环，节点模式先保留入口和配置结构，落地放到 P4 之后的独立迭代（见第 15 节）。

### 1.4 已确认的产品决策

| 编号 | 决策 |
| --- | --- |
| D1 | KPI 取“所选时间窗口累计”，不做固定“今日累计” |
| D2 | 速率曲线只保留单线，可切换生产/消费，不做双线同屏 |
| D3 | 跨机器采集以 SFTP 为主方案，共享挂载/本机/节点为备选 |
| D4 | Topic 名称可点击，进入与概览同构、粒度收敛到 Topic 的明细页 |
| D5 | Topic 明细支持节点（数据源）切换，适配两台机器同组 rebalance |
| D6 | Kafka Admin 为一级 Tab、页内二级 Tab，左侧集群列表切换多集群 |
| D7 | Admin 对 Kafka 只读；集群配置可新增/编辑/删除，删除只删本地配置 |
| D8 | 进入/切集群拉一次集群摘要快照，页面激活期间 60 秒刷新；Topic/Group 列表按 Tab 分页加载，与文件采集独立 |
| D9 | Topic/消费者组列表全部可查看，不出现“10 / 128”式截断 |
| D10 | Topic/Group 明细用右侧抽屉，按需加载单个实体；组详情支持 Topic 筛选 |
| D11 | “Lag 趋势”命名为“消费延迟趋势”，时间范围可选到秒，分区多时默认 Top N + “显示全部分区” |
| D12 | 分区消费进度由后台按频率抓取入库，频率可在采集配置页修改 |

---

## 2. 现状与约束

### 2.1 Jarboot 插件运行模型

| 项 | 约束 |
| --- | --- |
| 插件类型 | `server` 插件，jar 放入 `${JARBOOT_HOME}/plugins/server/` |
| 加载方式 | 启动参数 `-Dloader.path=components/lib,plugins/server`，与 Server 共用 Spring 容器 |
| 包名 | 必须在 `io.github.majianzheng.jarboot` 前缀下，建议 `...plugin.kafka` |
| 生命周期 | 与 Server 同生共死；初始化监听 `ApplicationReadyEvent`，停止用 `@PreDestroy`/`DisposableBean` |
| 类加载 | 无独立类加载器，插件间类共享；Bean 名、表名、线程名必须带插件前缀 |
| 页面 | jar 内 `page/index.html`，启动时解包到 `${JARBOOT_HOME}/fe/kafka-monitor-plugin/`，控制台 iframe 打开并带 `?theme=dark|light` |
| 接口 | `/api/**` 默认要求 JWT Cookie；统一返回 `ResponseVo{code,msg,success,data}`；异常抛 `JarbootException` |
| 审计 | 写操作加 `@EnableAuditLog("...")` |
| 数据库 | 宿主已配置 Derby 数据源，默认 `jdbc:derby:${JARBOOT_HOME}/data/derby_data;create=true`，JPA `ddl-auto=update` |

### 2.2 技术栈约束

- Java 17，Spring Boot 2.7（`javax.*`，不是 `jakarta.*`）。
- 前端不引入 Vue/React 构建链，沿用原型的原生 HTML/CSS/JS，放进 `page/` 即可。
- 主题必须复用控制台 `--jb-*` 变量，亮/暗两套都可读。
- 插件依赖 `jarboot-api`、`jarboot-common`、Spring Web 全部 `provided`，不能把宿主类打进插件。

### 2.3 数据现状

- 业务程序输出的统计文件为 JSON 文本，按行解析；文件名示例 `stats-2026-12-04.json`。
- 两台机器各自产生文件，文件内可能带节点标识，也可能需要由采集目录配置绑定节点。
- 统计粒度目前按分钟；是否带分区明细、消费 Lag、负责分区，需要在数据契约中明确（见第 4 节）。
- Kafka 集群可能是 PLAINTEXT、SASL/SCRAM、SSL、SASL_SSL 的组合；版本以 2.6+ 为主，也存在 3.x。

### 2.4 关键约束清单

| 编号 | 约束 | 设计响应 |
| --- | --- | --- |
| C1 | 插件与 Server 同 JVM，不能长时间阻塞公共线程池 | 采集、Admin 快照使用插件自建的有界线程池，禁止在请求线程里做全量扫描 |
| C2 | Derby 是嵌入式库，写入并发和容量有限 | 批量写入、短事务、按时间分区式索引、保留策略与降采样 |
| C3 | 两台机器同组消费，分区归属会变化 | 数据按“上报节点”存储，节点视角不做回溯重算；分区归属由上报字段或 Admin 实时数据提供 |
| C4 | 密码、私钥口令不能明文落盘或回显 | 使用 `AesUtils` 加密存储，接口只返回 `******` |
| C5 | Admin 只读，不能误触 Kafka 变更 | 后端只调用读 API；Controller 的 Kafka 数据接口全部 GET；集群 CRUD 只改本地配置 |
| C6 | 页面要能承载 128+ Topic、24+ 消费者组、数千分区 | API 分页 + 前端渐进加载/虚拟滚动，禁止“前 10 / 128”截断 |
| C7 | Admin 快照不能拖垮集群 | 60 秒 TTL、单飞刷新、批量元数据、失败保留旧快照 |

---

## 3. 总体架构

### 3.1 逻辑架构

```text
┌──────────────────────┐        ┌──────────────────────┐
│ Kafka App · node-1   │        │ Kafka App · node-2   │
│ 每分钟写 stats.jsonl │        │ 每分钟写 stats.jsonl │
└──────────┬───────────┘        └──────────┬───────────┘
           │ SFTP（主）/ 本机 / 共享挂载     │
           └──────────────┬─────────────────┘
                          ▼
             ┌─────────────────────────┐
             │ SourceScanner           │  5s 扫描，按游标增量读取
             │  ├─ LocalFileSource     │
             │  ├─ SftpFileSource      │
             │  └─ MountFileSource     │
             └────────────┬────────────┘
                          ▼
             ┌─────────────────────────┐
             │ StatsParser             │  JSONL → SampleRecord
             │ 字段别名 / 时间归一 / 校验 │
             └────────────┬────────────┘
                          ▼
             ┌─────────────────────────┐
             │ IngestService           │  批量 upsert + 游标同事务
             └────────────┬────────────┘
                          ▼
             ┌─────────────────────────┐
             │ Derby                   │
             │  kafka_topic_minute     │
             │  kafka_partition_lag    │
             │  kafka_file_cursor      │
             └────────────┬────────────┘
                          ▼
             ┌─────────────────────────┐
             │ QueryService / REST     │
             └────────────┬────────────┘
                          ▼
             ┌─────────────────────────┐
             │ 插件页面（iframe）       │
             └─────────────────────────┘

Admin 链路（独立）：

页面 ──GET snapshot──▶ AdminSnapshotService ──▶ AdminClientPool ──▶ Kafka Cluster
                                  │
                                  └─ 60s TTL 内存缓存；抽屉按需单 Topic/单 Group 查询
```

### 3.2 模块职责

| 模块 | 职责 | 关键类（建议） |
| --- | --- | --- |
| 插件入口 | 启动初始化、注册调度、关闭资源 | `KafkaMonitorPlugin` |
| 配置 | 读写 `config.json`、加密/脱敏、校验 | `PluginConfigStore`、`ConfigCrypto` |
| 采集源 | 枚举文件、读取增量、游标恢复 | `FileSource`、`LocalFileSource`、`SftpFileSource`、`MountFileSource` |
| 解析 | JSONL 解析、字段别名、时间归一、坏行统计 | `StatsParser`、`SampleRecord` |
| 入库 | 批量 upsert、事务、保留清理 | `IngestService`、`SampleRepository` |
| 查询 | 概览、Topic 明细、分钟明细、节点列表 | `StatsQueryService` |
| Admin | 集群连接池、快照、Topic/组/消费查询 | `KafkaAdminService`、`AdminClientPool` |
| Lag 采集 | 按频率抓取分区位点、Lag、速率 | `LagCollector`、`LagRepository` |
| Web | REST、参数校验、统一响应、审计 | `StatsController`、`ConfigController`、`AdminController` |

### 3.3 线程与调度

| 线程/池 | 数量 | 用途 | 说明 |
| --- | --- | --- | --- |
| `kafka-scan-1` | 1 | 扫描所有启用的采集目录 | 单线程避免同一文件被并发读；按 source 串行 |
| `kafka-ingest-1` | 1 | 解析与批量入库 | 与扫描解耦，队列容量 8，满时扫描跳过本轮并告警 |
| `kafka-lag-1` | 1 | 分区 Lag 采集 | 按配置频率执行，默认 60 秒 |
| `kafka-admin-N` | 2–4 | Admin 快照、抽屉查询 | 有界队列，按 clusterId 单飞 |
| `kafka-clean-1` | 1 | 过期数据清理、小时降采样 | 每日低峰执行，失败下次重试 |

约束：

- 所有线程命名为 `kafka-*`，便于 jstack 定位。
- 插件关闭时 `shutdownNow()` 并等待 5 秒；不关闭宿主公共线程池。
- 请求线程只做查询/触发，不执行 SFTP 全量下载或全量 `describeTopics`。

### 3.4 请求链路

1. 页面加载：`GET /status` + `GET /stats/overview`。
2. 切换节点/时间：`GET /stats/overview?node=&from=&to=`。
3. 点击 Topic：`GET /stats/topics/{topic}?node=&from=&to=`，同时取分钟明细。
4. 配置页：`GET /config`、`GET /directories`、`GET /status`。
5. Admin：`GET /admin/clusters` → `GET /admin/clusters/{id}/snapshot`。
6. Admin 抽屉：`GET /admin/clusters/{id}/topics/{topic}` 或 `/groups/{group}?topic=`。
7. 消费页：`GET /admin/clusters/{id}/consumption/{topic}/partitions` + `/trend`。

---

## 4. 数据契约

### 4.1 文件形态

- 默认 **JSON Lines**：一行一个 JSON 对象，空行忽略，UTF-8。
- 兼容两种文件组织：
  - 每分钟一个文件：`stats-2026-12-04T14-31.json`；
  - 按天追加：`stats-2026-12-04.jsonl`。
- 单个文件建议不超过 64 MB；超过时按 128 MB 硬上限拒绝并记录错误。
- 可选 gzip（`.jsonl.gz`），作为 P1 可选项、默认关闭；首版只走纯文本路径，解析器预留解压入口。
- 可选 JSON 数组格式（整个文件是一个数组），由目录配置 `format=JSON_ARRAY` 开启；默认 `JSONL`。

### 4.2 记录格式 v1

规范格式（每行一个对象）：

```json
{"minute":"2026-12-04T14:31:00+08:00","node":"node-1","topic":"order-events","produced":1280,"consumed":1244,"failed":2,"lag":1832,"partitions":[0,1,2,3,4,5,6,7],"intervalSec":60}
```

最小格式（只有必需字段）：

```json
{"minute":"2026-12-04T14:31:00+08:00","topic":"order-events","produced":1280,"consumed":1244}
```

### 4.3 字段说明

| 字段 | 必填 | 类型 | 说明 |
| --- | --- | --- | --- |
| `minute` / `ts` / `timestamp` | 是 | string / number | 统计分钟。ISO8601 带时区，或 epoch 毫秒。无时区时按 `Asia/Shanghai` 解释 |
| `topic` | 是 | string | Topic 名称，最长 249 |
| `node` / `nodeId` | 否 | string | 上报节点。缺省时取采集目录配置的 `nodeId` |
| `produced` / `produceCount` / `produceSuccess` | 是 | number | 该分钟生产成功条数 |
| `consumed` / `consumeCount` / `consumeSuccess` | 是 | number | 该分钟消费成功条数 |
| `failed` / `failCount` | 否 | number | 该分钟失败条数，默认 0 |
| `lag` / `consumerLag` | 否 | number | 业务程序自报的 consumer lag；仅透传，不参与监控页 KPI/速率，Admin Lag 独立计算 |
| `partitions` | 否 | number[] | 该节点当前负责的分区号；用于“负责分区”KPI 和节点分布 |
| `partitionCount` | 否 | number | 只上报数量、不上报分区号时的替代字段 |
| `intervalSec` | 否 | number | 统计窗口秒数，默认 60；用于速率换算 |

字段别名在 `StatsParser` 中集中维护，不在业务代码里散落。新增别名必须补单测。

### 4.4 语义与聚合

- `minute` 归一化为该分钟起点（秒置 0），以 epoch 毫秒存储。
- 同一 `(node, topic, minute)` 出现多条记录时，在**同一批次内求和**；跨批次重复按“后到覆盖”处理，依赖游标避免重复。
- 概览“全部节点” = 各节点求和；单节点 = 只取该节点。
- 集群消费合计不做分区级去重：rebalance 重叠窗口内，如果两个节点同时上报同一分区，合计可能短暂偏大。要彻底避免，需要业务程序按分区上报并由插件按 `(topic, partition, minute)` 去重；本期把该能力列为可选增强（见 16 节）。
- 内部 Topic（`__consumer_offsets` 等）默认不进入监控页；Admin 可通过“显示内部 Topic”开关查看。

### 4.5 兼容与解析策略

1. 逐行读取，单行上限 1 MB；超长行跳过并计数。
2. JSON 解析失败：记录 `sourceId`、文件名、行号、异常摘要（截断 200 字），继续下一行。
3. 缺少必填字段：丢弃并计数；同一文件连续 50 行失败时，本轮停止解析该文件，保留游标，状态置“解析异常”。
4. 未知字段忽略，便于业务程序先加字段后升级插件。
5. 时间在未来 10 分钟以上：丢弃并告警，防止时钟错误污染曲线。
6. 时间早于保留期：仍然入库，由清理任务处理；不静默丢弃。

### 4.6 对业务程序的输出建议

- 文件名带日期，避免无限追加；单文件按天或按小时滚动。
- 每行只写一个 Topic 的分钟聚合，避免一行嵌套所有 Topic。
- 两台机器都写 `node` 字段，或为每台机器单独配置一个采集目录并绑定 `nodeId`；两者同时存在时以记录内 `node` 为准。
- 如果业务程序能拿到分区分配，请输出 `partitions`；否则“负责分区”只能显示 `—`。
- 写入采用“临时文件 + rename”，避免插件读到半行。

---

## 5. 采集设计

### 5.1 采集方式

| 方式 | 优先级 | 适用场景 | 实现 |
| --- | --- | --- | --- |
| SFTP 拉取 | 默认/主方案 | 跨机器、跨机房，不要求共享存储 | JSch，按文件游标增量读取 |
| 本机目录 | 备用 | 插件与业务程序同机 | `RandomAccessFile` 按 offset 读取 |
| 共享挂载 | 备用 | 同机房，已有 NFS/SMB | 按本地目录读取，逻辑同本机 |
| Jarboot 节点 | P4 之后 | 目标机已部署 Server 与本插件 | 通过 Jarboot 集群接口拉取/上报，首版只保留配置与置灰入口 |

选择原则：**能 SFTP 就 SFTP**。共享挂载依赖运维挂载和权限，跨机房延迟不可控；节点模式依赖对端插件版本，首版不作为主路径。

### 5.2 SFTP 主方案

连接参数：

| 参数 | 说明 |
| --- | --- |
| `host` / `port` | 默认 22 |
| `username` | 登录用户 |
| `authType` | `PASSWORD` / `PRIVATE_KEY` |
| `password` | 密码，AES 加密存储 |
| `privateKeyPath` | 私钥路径（服务器本地路径） |
| `privateKeyPassphrase` | 私钥口令，AES 加密存储 |
| `remoteDir` | 远程目录，绝对路径 |
| `glob` | 默认 `*.jsonl`，支持 `*.json`、`*.json.gz` |
| `recursive` | 是否递归，默认 false，最大深度 3 |
| `hostKeyCheck` | `STRICT`（默认）/ `ACCEPT_NEW` / `OFF` |
| `knownHostsPath` | 严格模式下的 known_hosts 文件 |

实现要点：

- 每次扫描建立一次 `Session`，扫描结束后关闭；不在请求线程里建连。
- 连接超时 10 秒，读取超时 60 秒；连续失败按 30s → 60s → 120s → 300s 退避。
- `STRICT` 模式必须能验证 host key；`ACCEPT_NEW` 首次连接记录指纹并在页面展示，管理员确认后转为 `STRICT`；`OFF` 仅用于内网自签名环境，页面显示红色风险提示。
- 远程文件按 `mtime` 升序处理；同 `mtime` 按路径排序，保证游标稳定。
- 使用 `ChannelSftp.get(path, out, monitor, ChannelSftp.RESUME, skip)` 从游标位置续读；下载到本地 spool 后解析，spool 目录 `${JARBOOT_HOME}/data/kafka-monitor/spool/{sourceId}/`。
- 解析完成后删除 spool 文件；失败保留 24 小时便于排查。
- 递归扫描不跟随符号链接，避免环。

### 5.3 目录配置模型

```json
{
  "id": "src-7f3c",
  "name": "生产集群 A · node-1",
  "type": "SFTP",
  "enabled": true,
  "nodeId": "node-1",
  "host": "10.20.8.31",
  "port": 22,
  "username": "kafka",
  "authType": "PRIVATE_KEY",
  "password": "",
  "privateKeyPath": "/home/jarboot/.ssh/id_ed25519",
  "privateKeyPassphrase": "",
  "remoteDir": "/opt/kafka/stats",
  "glob": "*.jsonl",
  "recursive": false,
  "format": "JSONL",
  "charset": "UTF-8",
  "scanIntervalSec": 5,
  "hostKeyCheck": "STRICT",
  "hostKeyFingerprint": "SHA256:...",
  "knownHostsPath": "/home/jarboot/.ssh/known_hosts"
}
```

约束：

- `name` 唯一；`nodeId` 在同一监控域内唯一（建议用主机名/实例名；允许一个节点多个目录，但页面上会合并）。
- `authType=PASSWORD` 使用 `password`；`authType=PRIVATE_KEY` 使用 `privateKeyPath`，可选 `privateKeyPassphrase`；两类口令都 AES 加密保存。
- `scanIntervalSec` 3–300，默认继承全局 5 秒；单目录可覆盖。
- 保存前必须通过“测试连接”：能登录、能列目录、能读取最新文件前 3 行并解析出至少 1 条合法记录。
- 密码/口令不回显；编辑时留空表示不修改。

### 5.4 扫描与游标

游标表按 `(sourceId, filePath)` 记录：

- `byteOffset`：已成功入库的字节位置；
- `fileSize` / `fileMtime`：用于检测截断和轮转；
- `fingerprint`：文件前 4 KB 的 SHA-256，用于识别“同名文件被替换”；
- `status`：`ACTIVE` / `DONE` / `ERROR`；
- `lastError`、`updatedAt`。

单轮扫描伪代码：

```text
for source in enabledSources:
    files = list(source).filter(glob).sortBy(mtime, path)
    for file in files:
        cursor = loadCursor(source.id, file.path)
        if file.size < cursor.offset or fingerprintChanged(file, cursor):
            cursor.offset = 0            // 截断或替换，从头读
        if file.size == cursor.offset:
            continue
        batch = []
        stream = openFrom(source, file.path, cursor.offset)
        for line in stream:
            record = parse(line)
            if valid: batch.add(record)
            if batch.size >= 500: flush(batch)
        flush(batch)                     // 入库 + 更新游标，同一事务
```

细节：

- 读取时只消费完整行；文件末尾没有换行的半行不推进游标，等下次补齐。
- 入库事务包含 `batch upsert` 和 `cursor update`；任一失败整体回滚，游标不前进。
- 文件读取完成后 `status=DONE`；后续文件继续追加时，`size > offset` 会重新变为 `ACTIVE`。
- 同一文件不会被两个线程同时读取：`sourceId + filePath` 在扫描线程内串行。
- 文件删除后游标保留 7 天，便于文件短暂不可见后恢复。

### 5.5 幂等与事务

- 主键 `(node_id, topic, stat_minute)`，入库使用 `MERGE`/`UPDATE+INSERT`，重复执行结果一致。
- 同一批次内先按主键聚合求和，再写库，减少 SQL 次数。
- 失败重试不重复累加：覆盖写而不是追加写。
- 游标和业务数据同库同事务，避免“数据入了、游标没动”导致重复，或“游标动了、数据没入”导致丢失。

### 5.6 失败与退避

| 场景 | 行为 | 页面表现 |
| --- | --- | --- |
| SFTP 连接失败 | 指数退避，保留游标；连续 5 次失败置 `ERROR` | 目录卡片“连接失败”，展示最近错误 |
| 认证失败 | 不重试，置 `AUTH_FAILED` | 红色状态，提示检查账号/私钥 |
| 文件被截断 | offset 归零，记录 warn | 目录详情显示“检测到轮转” |
| 坏行 | 跳过并计数 | 状态卡展示“解析失败 N 行” |
| Derby 写入失败 | 回滚，游标不前进，30 秒后重试 | 采集状态“入库异常” |
| 磁盘空间不足 | 停止采集，保留游标 | 红色横幅，禁止继续写入 |
| 时间未来 | 丢弃该行并告警 | 解析失败计数 +1 |

### 5.7 抓取频率配置

| 配置 | 默认 | 可选 | 作用 |
| --- | --- | --- | --- |
| 文件扫描间隔 | 5 秒 | 3/5/15/30/60 秒 | 发现新文件、追加内容 |
| 分区 Lag 抓取频率 | 1 分钟 | 30 秒 / 1 分钟 / 2 分钟 / 5 分钟 | 写入 `kafka_partition_lag` |
| 文件明细保留 | 30 天 | 7/30/90 天 | `kafka_topic_minute` |
| Lag 明细保留 | 7 天 | 3/7/14 天 | `kafka_partition_lag` |
| Lag 小时聚合保留 | 30 天 | 30/90/180 天 | `kafka_partition_lag_hour` |

“抓取频率”在采集配置页的“分区消费进度采集”卡片中修改，保存后立即重建调度，不需要重启 Server。修改动作写审计日志。

---

## 6. 存储设计

### 6.1 配置存储

- 路径：`${JARBOOT_HOME}/conf/kafka-monitor/config.json`。
- 内容：全局采集参数、监控目录、Kafka 集群、Lag 采集组策略。
- 写入：临时文件 + `ATOMIC_MOVE`，保留 `config.json.bak`；POSIX 下权限 600。
- 密码字段以 `AES:` 前缀保存 `AesUtils.encrypt` 结果；接口返回 `******`。
- 不使用 JPA 存配置，避免频繁改表；顶层 `schemaVersion` 从 1 开始，旧文件缺省按 1 处理，读取后按版本迁移再写回。

> 注意：`AesUtils` 的密钥与当前机器绑定。把 `config.json` 拷到另一台机器后，密码需要重新输入；备份/迁移文档必须写明。

### 6.2 数据库表

所有时间字段用 `BIGINT` 存 epoch 毫秒（UTC），避免 Derby `TIMESTAMP` 的时区歧义。表名统一 `kafka_` 前缀。

#### 6.2.1 `kafka_topic_minute`

```sql
CREATE TABLE kafka_topic_minute (
    node_id       VARCHAR(64)  NOT NULL,
    topic         VARCHAR(249) NOT NULL,
    stat_minute   BIGINT       NOT NULL,
    produced      BIGINT       NOT NULL,
    consumed      BIGINT       NOT NULL,
    failed        BIGINT       NOT NULL,
    lag           BIGINT,
    partitions    VARCHAR(8192),
    interval_sec  INT          NOT NULL,
    updated_at    BIGINT       NOT NULL,
    PRIMARY KEY (node_id, topic, stat_minute)
);
CREATE INDEX idx_ktm_minute ON kafka_topic_minute (stat_minute);
CREATE INDEX idx_ktm_topic_minute ON kafka_topic_minute (topic, stat_minute);
```

`partitions` 存升序、逗号分隔的分区号（如 `0,1,2,3`）；只上报 `partitionCount` 时该列为空，页面只显示数量，不推断具体分区号。

#### 6.2.2 `kafka_file_cursor`

```sql
CREATE TABLE kafka_file_cursor (
    source_id    VARCHAR(64)   NOT NULL,
    file_path    VARCHAR(1024) NOT NULL,
    byte_offset  BIGINT        NOT NULL,
    file_size    BIGINT        NOT NULL,
    file_mtime   BIGINT        NOT NULL,
    fingerprint  VARCHAR(64),
    status       VARCHAR(16)   NOT NULL,
    last_error   VARCHAR(512),
    updated_at   BIGINT        NOT NULL,
    PRIMARY KEY (source_id, file_path)
);
```

#### 6.2.3 `kafka_partition_lag`

```sql
CREATE TABLE kafka_partition_lag (
    cluster_id      VARCHAR(64)  NOT NULL,
    group_id        VARCHAR(255) NOT NULL,
    topic           VARCHAR(249) NOT NULL,
    partition_no    INT          NOT NULL,
    collect_time    BIGINT       NOT NULL,
    log_end_offset  BIGINT       NOT NULL,
    committed_offset BIGINT,
    lag             BIGINT       NOT NULL,
    collected_at    BIGINT       NOT NULL,
    PRIMARY KEY (cluster_id, group_id, topic, partition_no, collect_time)
);
CREATE INDEX idx_kpl_topic_time ON kafka_partition_lag (cluster_id, topic, collect_time);
CREATE INDEX idx_kpl_group_time ON kafka_partition_lag (cluster_id, group_id, collect_time);
CREATE INDEX idx_kpl_time ON kafka_partition_lag (collect_time);
```

#### 6.2.4 `kafka_partition_lag_hour`

```sql
CREATE TABLE kafka_partition_lag_hour (
    cluster_id      VARCHAR(64)  NOT NULL,
    group_id        VARCHAR(255) NOT NULL,
    topic           VARCHAR(249) NOT NULL,
    partition_no    INT          NOT NULL,
    hour_time       BIGINT       NOT NULL,
    avg_lag         BIGINT       NOT NULL,
    max_lag         BIGINT       NOT NULL,
    sample_count    INT          NOT NULL,
    PRIMARY KEY (cluster_id, group_id, topic, partition_no, hour_time)
);
```

#### 6.2.5 `kafka_collect_run`

```sql
CREATE TABLE kafka_collect_run (
    run_id       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_id    VARCHAR(64),
    started_at   BIGINT NOT NULL,
    finished_at  BIGINT,
    files        INT,
    lines        BIGINT,
    inserted     BIGINT,
    failed       BIGINT,
    error        VARCHAR(512)
);
```

#### 6.2.6 `kafka_schema_version`

```sql
CREATE TABLE kafka_schema_version (
    version INT NOT NULL
);
```

启动时读取版本，按 `1,2,3...` 顺序执行迁移；Derby 不支持 `ADD COLUMN IF NOT EXISTS`，迁移脚本先查 `DatabaseMetaData`。

### 6.3 容量估算

以 `prod-east` 为例：128 Topic、1,536 分区、24 消费者组、2 个上报节点。

| 表 | 行数公式 | 估算 |
| --- | --- | --- |
| `kafka_topic_minute` | Topic 数 × 节点数 × 1440 | 128 × 2 × 1440 ≈ 36.9 万行/天；30 天约 1,107 万行，约 1.7 GB |
| `kafka_partition_lag`（单组） | 分区数 × 1440 | 1,536 × 1440 ≈ 221 万行/天；7 天约 1,550 万行，约 1.6 GB |
| `kafka_partition_lag`（8 组） | × 8 | 约 1,770 万行/天；7 天约 1.24 亿行，不建议 |
| `kafka_partition_lag_hour` | 分区数 × 24 | 约 3.7 万行/天；30 天约 111 万行，约 120 MB |
| `kafka_file_cursor` | 文件数 | 每目录数千行，可忽略 |

结论：

- 默认 **一个 Topic 只采集一个主消费者组**，把 Lag 行数控制在“分区数 × 1440”。
- 抓取频率改成 30 秒时行数约 ×2，改成 2 分钟时约 ÷2；容量评估按实际频率折算，不能只看默认值。
- 如果开启“全部活跃组”，必须在页面提示容量风险，并把默认频率降为 5 分钟；超过 8 个组时拒绝开启，除非管理员二次确认。
- Derby 单库建议总数据量控制在 10 GB 内；超过时优先缩短 Lag 保留天数，而不是删监控明细。

### 6.4 保留与归档

- 每天 03:10 执行清理：
  - `kafka_topic_minute` 删除早于 `topicRetentionDays` 的数据；
  - `kafka_partition_lag` 删除早于 `lagRetentionDays` 的数据；
  - `kafka_collect_run` 保留 30 天。
- 每小时第 5 分钟把上一小时的 Lag 聚合写入 `kafka_partition_lag_hour`；小时表只做长期趋势，明细仍按 7 天保留，不提前删除。
- 清理按主键分页：先 `SELECT` 过期主键 `FETCH FIRST 5000 ROWS ONLY`，再按主键列表 `DELETE`，循环直到查不到数据；避免一条长事务锁表。
- 清理失败不阻塞采集，记录状态，下次重试。

### 6.5 升级与迁移

- 插件启动时检查 `kafka_schema_version`；空库先建表再写入版本 1。
- 后续加字段：新增列允许 NULL，旧数据读取时补默认值；不做破坏性改名。
- 配置 `schemaVersion` 字段用于 JSON 迁移；未知字段保留，避免回滚丢配置。
- 插件卸载不自动删表，避免误删历史；提供“清理插件数据”运维脚本说明。

---

## 7. 指标口径

### 7.1 时间与窗口

- 所有查询使用左闭右开 `[from, to)`，参数为 epoch 毫秒。
- 页面默认时区 `Asia/Shanghai`；时间选择器显示本地时间，提交时转毫秒。
- 概览预设：近 1 小时、近 6 小时、今日（00:00 至当前）。
- Topic 明细与概览共享同一个 `from/to`；从概览下钻时带入，返回时保留。
- 时间窗口内的“累计”指对该窗口内所有分钟求和，不是取最后一分钟，也不是对速率求平均。

### 7.2 生产/消费

| 指标 | 口径 |
| --- | --- |
| 生产成功 | `SUM(produced)`，窗口内 |
| 消费成功 | `SUM(consumed)`，窗口内 |
| 失败 | `SUM(failed)`，窗口内 |
| 消费差额 | `生产成功 - 消费成功`。这是窗口内的吞吐差额，**不是 Kafka consumer lag** |
| 消费延迟（窗口） | 同“消费差额”；页面文案标注“窗口生产-消费”，避免与 Admin Lag 混淆 |

### 7.3 KPI

概览 4 张卡：

1. 生产成功（窗口）——累计值 + 较上一窗口百分比；今日窗口显示“00:00 起累计”。
2. 消费成功（窗口）——累计值 + 落后生产条数（或单节点消费占比）。
3. 当前生产速率——最后一分钟 `produced / intervalSec`，副文案给均值、峰值。
4. 采集状态——正常/延迟/异常，展示监听目录数、最新入库时间。

Topic 明细 4 张卡：

1. 该 Topic 生产成功（窗口）。
2. 该 Topic 消费成功（窗口）。
3. 当前生产速率。
4. 全部节点：窗口消费差额 + 失败数 + 分区数；单节点：负责分区数（`partitions` 长度或 `partitionCount`）+ 消费占比 + 消费条数。没有分区字段时显示 `—`，并提示“采集端未上报分区”。

### 7.4 速率

- 分钟速率 = 该分钟条数 ÷ `intervalSec`（默认 60）。
- 窗口平均速率 = 窗口累计 ÷ 窗口秒数。
- 当前速率 = 窗口内最后一个有数据分钟的速率；无数据时为 0，不沿用上一窗口。
- 曲线只画一条：生产速率或消费速率，通过分段按钮切换；不做双线同屏。
- 纵轴单位固定“条/秒”，前端按最大值取整刻度。

### 7.5 节点视角

- `node=all`：按分钟汇总所有节点；Topic 表按 Topic 汇总。
- `node=<id>`：只取该节点；Topic 表只显示该节点有数据的 Topic。
- 节点下拉的数据来源：配置中的 `nodeId` + 数据库中窗口内有数据的 `node_id` 并集。
- 节点显示名：`nodeId` + 主机地址（来自目录配置）；没有地址时只显示 `nodeId`。
- rebalance 说明：节点视角展示的是“该分钟由谁上报”，不是“该分区当前归谁”。当前归属以 Admin 实时分区 leader/消费者组分配为准。

### 7.6 Admin Lag

| 指标 | 口径 |
| --- | --- |
| Log End Offset | `ListOffsets` 取分区最新 offset |
| Committed Offset | 指定消费者组在该分区的已提交 offset |
| Lag | `max(0, logEnd - committed)`；没有提交位点时 Lag = `logEnd`，并标记“无提交位点” |
| 总 Lag | 该 Topic 在所选组下所有分区 Lag 之和 |
| 最大分区 Lag | 所有分区 Lag 的最大值及分区号 |
| 消费速率 | `Δcommitted / Δt`，取最近两个采集点；不足两个点显示 `—` |
| 分区状态 | `lag > 5000` 标“落后”，否则“正常”；阈值可配置 |

**Topic 消费情况必须绑定消费者组。** 同一个 Topic 可能被多个组消费，Lag 不同。设计上：

- 页面在 Topic 下拉旁增加“消费者组”下拉（待确认项，见 16.1-3）；
- 默认选“该 Topic 的主组”（见 8.6）；
- 切换组时，趋势和分区进度都按新组查询；
- 若该组没有历史采集，显示“未纳入 Lag 采集”，提供“加入采集”入口（管理员）。

### 7.7 趋势与 Top N

- 时间范围：起止时间可选，支持 `00:00:00`–`23:59:59` 秒级；默认 `00:00:00` 至当前时刻。
- 采样点：按时间跨度自动降密：
  - ≤ 2 小时：1 分钟；
  - 2–6 小时：2 分钟；
  - 6–24 小时：5 分钟；
  - > 24 小时：15 分钟，且单序列最多 2,000 点。
- 多分区同时展示时，总点数上限 2 万；超出按“阶段步长 × 序列数”继续降密，优先保留窗口末端点，避免 48 条曲线把浏览器画卡。
- 分区很多时默认只画 **Lag 最高的前 8 个分区**；排序依据是所选窗口最后一个采集点的 Lag，若该点缺失则取窗口内最大值。
- 提供“显示全部分区”开关；开启后画全部曲线，图例前 8 条 + `+N`。
- 分区数 ≤ 8 时开关置灰并默认全画，避免“开了也没变化”的误解。
- 单分区模式只画一条曲线，带面积填充和末端数值；多分区模式不填充面积，避免遮挡。
- 分区颜色按固定调色板 + 黄金角 HSL 生成，48 个分区也不会只循环 12 种颜色；颜色在同一 Topic 内稳定，切换时间范围不变。

### 7.8 空值与异常

- 窗口内无数据：KPI 显示 `0`，曲线显示空态“该时间范围没有采集数据”，不显示上一窗口数据冒充。
- 部分分钟缺失：曲线断开处不做插值；表格该分钟不出现，避免伪造。
- 采集延迟：最新数据超过 3 分钟，页面顶部显示“数据延迟 N 分钟”黄色提示；超过 15 分钟红色。
- Admin 集群不可达：保留上次快照，标记 `stale=true`，页面显示“快照时间 + 连接错误”，不把列表清空。

---

## 8. Admin 设计

### 8.1 只读边界

- 后端只调用以下读 API：`describeCluster`、`describeTopics`、`describeConfigs`、`listTopics`、`listConsumerGroups`、`describeConsumerGroups`、`listConsumerGroupOffsets`、`listOffsets`、`describeLogDirs`。
- 不调用：`createTopics`、`deleteTopics`、`createPartitions`、`alterConfigs`、`incrementalAlterConfigs`、`deleteGroups`、`resetConsumerGroupOffsets`。
- 页面明确显示“只读”，不提供 Kafka 写按钮。
- 集群的新增/编辑/删除只改插件本地 `config.json`，删除确认文案必须写明“只删除本地连接配置，不影响 Kafka 集群”。

### 8.2 快照模型

`ClusterSnapshot` 是 Admin 头部与“集群概览”的数据源，包含：

```json
{
  "clusterId": "prod-east",
  "generatedAt": 1764900000000,
  "stale": false,
  "error": null,
  "cluster": {
    "kafkaClusterId": "kafka-prod-east",
    "controllerId": 1,
    "brokers": [
      {"id": 1, "host": "10.20.8.11", "port": 9092, "rack": "az-a", "controller": true,
       "leaderCount": 512, "replicaCount": 1536, "status": "UP"}
    ]
  },
  "counts": {
    "topics": 128,
    "partitions": 1536,
    "replicas": 4608,
    "groups": 24,
    "underReplicated": 0,
    "offline": 0,
    "defaultReplicationFactor": 3
  }
}
```

说明：

- 快照只包含**集群级摘要 + Broker 分布**，不包含 Topic 列表、Group 列表和任何分区明细。
- Topics / 消费者组 Tab 使用各自的分页接口，不再依赖快照；这样切集群不会被 128 个 Topic 的摘要拖慢。
- `counts.topics` / `counts.groups` 是真实总数，用于 Tab 角标；前端不能显示“10 / 128”这种截断计数。
- `sizeBytes`、`retentionMs` 等 Topic 级字段在 Topics 列表接口返回，可能为空（没有权限或未开启日志目录扫描），页面显示 `—`。
- 元数据缓存尚未就绪时，`counts.partitions`/`underReplicated`/`offline`/`defaultReplicationFactor` 返回 `null`，页面显示“计算中”；`counts.topics`/`groups` 仍可由 `listTopics`/`listConsumerGroups` 立即返回。

### 8.3 刷新节奏

- 进入 Admin 或切换集群：拉一次集群摘要快照。
- 页面激活期间：前端每 60 秒请求一次 `GET /snapshot`；后端缓存 TTL 60 秒，命中直接返回。
- 当前 Tab 的列表（Topics / 消费者组）按同一 60 秒节奏刷新已加载页；未加载页不主动拉，避免为了“全量”每 60 秒扫全库。
- 手动“刷新”：带 `force=true`，跳过缓存，单飞执行。
- 60 秒刷新与监控页的“每分钟文件解析”完全独立，不共享调度器，不因为 Admin 慢而阻塞采集。
- 页面失焦/隐藏时暂停轮询（`document.visibilityState`），重新可见时立即拉一次。
- 快照构建超过 20 秒仍未完成：返回旧快照 + `stale=true`，后台继续完成并更新缓存，避免请求堆积。

### 8.4 元数据获取策略

为满足“列表分页 + 抽屉懒加载”，把**页面请求**和**后台元数据缓存**分开：页面只按页或单实体取数；全量元数据由后台缓存任务分批维护，不阻塞首屏，也不进快照。

1. **集群摘要**：`describeCluster` 拿 Broker/Controller；Topic 名称用 `listTopics`；分区数、leader、副本、ISR 用 `describeTopics` 按 50 个一批构建元数据缓存（TTL 10 分钟），只用于 Broker leader/replica 统计和 URP 计数，不在快照里返回 Topic 列表。
2. **Topic 列表**：分页接口按当前页 Topic 名称从元数据缓存取分区数/URP；保留策略、清理策略用 `describeConfigs` 按当前页批量获取（每批最多 50 个，缓存 10 分钟）；大小取 `describeLogDirs` 缓存。缓存未命中时只对当前页 Topic 调 API，不拉全量。
3. **Topic 抽屉**：只对单个 Topic 调 `describeTopics` + `describeConfigs`；不读全量。
4. **Group 列表**：`listConsumerGroups` 拿名称/状态；`describeConsumerGroups` 按 50 个一批拿成员与订阅；Lag 按页/按需计算，单组缓存 60 秒。
5. **Group 抽屉**：只对该组调 `describeConsumerGroups` + `listConsumerGroupOffsets`，再对订阅的 Topic 批量 `describeTopics`（只取分区元数据）。
6. **日志目录大小**：`describeLogDirs` 单独任务，5 分钟刷新一次，失败不影响主快照；页面显示 `—`。
7. **配置项**：快照不拉全量配置；Topic 抽屉单次 `describeConfigs`，组抽屉不需要配置。

这样：

- 首屏只做一次集群摘要，不会被 128 个 Topic 的详情拖慢；
- Topic/Group 列表按页取数，抽屉只拉一个实体，符合懒加载；
- Broker leader/replica 和 URP 仍然准确，代价是后台有一份 10 分钟的元数据缓存。

### 8.5 集群 CRUD

| 操作 | 规则 |
| --- | --- |
| 新增 | 名称唯一；bootstrap 必填；协议必选；保存前可“测试连接”；保存后立即构建快照 |
| 编辑 | 名称、bootstrap、环境、协议、认证字段可改；密码留空表示不修改；保存后关闭旧 AdminClient，重建连接 |
| 删除 | 二次确认；只删本地配置；删当前集群后自动切到列表第一个；删除最后一个后显示空态 + “添加集群”入口 |
| 测试连接 | `AdminClient.describeCluster`，8 秒超时；返回 broker 数、controller、clusterId；失败返回可读原因 |
| 切换 | 取消进行中的旧集群请求（前端 AbortController）；关闭旧抽屉；清空旧快照；加载新集群 |

认证字段：

- `PLAINTEXT`：无认证。
- `SASL_PLAINTEXT` / `SASL_SSL`：`saslMechanism` = `PLAIN` / `SCRAM-SHA-256` / `SCRAM-SHA-512`；用户名、密码。
- `SSL`：truststore 路径/密码；可选 keystore（双向认证）；默认 `ssl.endpoint.identification.algorithm=https`，如内网证书主机名不匹配，需管理员显式关闭并在页面标风险。
- 所有密码/口令 AES 加密，接口脱敏。

`AdminClientPool` 规则：

- 每个集群一个 `AdminClient`，`client.id=kafka-monitor-{clusterId}`；
- 空闲 10 分钟关闭；编辑/删除集群立即关闭；
- 请求超时 15 秒，`default.api.timeout.ms=15000`，`request.timeout.ms=10000`；
- 插件停止时关闭全部连接，等待 5 秒。

### 8.6 消费者组与 Topic 消费

**主组选择**：一个 Topic 可能被多个组消费，Lag 趋势只能按组计算。默认策略：

1. 如果 Topic 只被一个活跃组订阅，选它；
2. 否则选“分配分区数最多”的组；
3. 再相同则按组名排序；
4. 允许管理员在消费页切换组；切换后若该组未纳入采集，提示并支持加入。

**Lag 采集范围**：

- 默认 `PRIMARY_PER_TOPIC`：每个 Topic 只采集一个主组，控制行数。
- 可选 `ALL_ACTIVE`：采集所有 `Stable`/`PreparingRebalance` 且有分配分区的组，最多 8 个；超过时拒绝并提示。
- 采集组列表写入集群配置；修改后下一次采集生效。

**组详情筛选**：

- 组可能订阅很多 Topic；抽屉顶部提供 Topic 筛选下拉（全部 / 单 Topic）。
- 选择单 Topic 后：成员分配只显示该 Topic 的分区；分区 Lag 表只显示该 Topic；顶部“筛选内 Lag”同步更新。
- 不筛选时：成员分配显示“Topic#partition · +N Topic”，Lag 表显示全部订阅 Topic。
- 筛选只影响展示，不改变底层数据。

### 8.7 Kafka ACL 要求

Admin 只读也需要最小权限。部署前确认账号具备：

| 操作 | 需要的 ACL |
| --- | --- |
| 查看集群/Broker | `DESCRIBE` on cluster |
| 查看 Topic 列表与分区 | `DESCRIBE` on topic（或 `DESCRIBE` on cluster 的兼容授权） |
| 查看 Topic 配置 | `DESCRIBE_CONFIGS` on topic |
| 查看消费者组 | `DESCRIBE` on group |
| 读取提交位点 | `READ` on group（部分版本要求 `DESCRIBE` + `READ`） |
| 查看日志目录大小 | `DESCRIBE` on cluster + `DESCRIBE` on topic |

无权限时不要显示空列表，要区分“没有 Topic”和“没有权限”：返回 `FORBIDDEN` 并在页面提示缺失的 ACL。

---

## 9. API 设计

### 9.1 通用约定

- 前缀：`/api/jarboot/plugin-kafka`。
- 认证：JWT Cookie；写接口 `@PreAuthorize("hasRole('ADMIN')")`。
- 响应：`ResponseVo{code,msg,success,data}`；成功 `code=0`。
- 分页：`page` 从 1 开始，`pageSize` 默认 50、最大 500；返回 `{total,page,pageSize,items}`。
- 时间：请求 `from`/`to` 为 epoch 毫秒；返回时间字段为毫秒，前端本地化。
- 列表排序：`sort` 字段白名单，禁止拼接 SQL。
- 所有写操作加 `@EnableAuditLog`。

### 9.2 监控接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/status` | 采集状态：线程、目录数、最新入库、队列、错误计数 |
| GET | `/nodes?from=&to=` | 节点列表：nodeId、地址、最新上报、Topic 数、消费占比 |
| GET | `/stats/overview?from=&to=&node=` | 概览 KPI、速率序列、Topic 汇总 |
| GET | `/stats/topics?from=&to=&node=&keyword=&page=&pageSize=&sort=` | Topic 列表分页 |
| GET | `/stats/topics/{topic}?from=&to=&node=` | 单 Topic KPI、速率序列、分钟明细首屏 |
| GET | `/stats/topics/{topic}/minutes?from=&to=&node=&page=&pageSize=` | 分钟明细分页 |
| GET | `/stats/sources` | 目录运行状态（脱敏） |
| POST | `/stats/refresh` | 触发一次采集（管理员），返回任务状态 |

`/stats/overview` 响应示例：

```json
{
  "from": 1764896400000,
  "to": 1764900000000,
  "node": "all",
  "windowSeconds": 3600,
  "kpis": {
    "produced": 1284000,
    "consumed": 1279800,
    "failed": 26,
    "produceRate": 356.7,
    "consumeRate": 355.5,
    "topicCount": 6,
    "lastIngestAt": 1764899996000
  },
  "series": [
    {"time": 1764896400000, "produced": 21000, "consumed": 20900, "produceRate": 350.0, "consumeRate": 348.3}
  ],
  "topics": [
    {"topic": "order-events", "produced": 477000, "consumed": 475000, "failed": 5,
     "produceRate": 132.5, "consumeRate": 131.9, "partitions": 48, "nodes": ["node-1", "node-2"]}
  ]
}
```

### 9.3 配置接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/config` | 全局配置（密码脱敏） |
| PUT | `/config` | 修改扫描间隔、Lag 频率、保留天数（管理员） |
| GET | `/directories` | 目录列表 + 运行状态 |
| POST | `/directories` | 新增目录（管理员） |
| PUT | `/directories/{id}` | 编辑目录（管理员） |
| DELETE | `/directories/{id}` | 删除目录（管理员，需确认） |
| POST | `/directories/{id}/enable` | 启用/暂停 |
| POST | `/directories/{id}/test` | 测试连接并解析样例 |
| POST | `/directories/{id}/sync` | 手动同步 |

`POST /directories/{id}/test` 响应：

```json
{
  "connected": true,
  "elapsedMs": 412,
  "files": 1284,
  "latestFile": "stats-2026-12-04.jsonl",
  "latestModifiedAt": 1764899514000,
  "sample": {"topic": "order-events", "minute": "2026-12-04T14:31:00+08:00", "produced": 1280, "consumed": 1244},
  "parseErrors": 0,
  "message": "连接成功"
}
```

### 9.4 Admin 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/admin/clusters` | 集群列表（不含密码） |
| POST | `/admin/clusters` | 新增集群 |
| PUT | `/admin/clusters/{id}` | 编辑集群 |
| DELETE | `/admin/clusters/{id}` | 删除集群（只删本地配置） |
| POST | `/admin/clusters/{id}/test` | 测试连接 |
| GET | `/admin/clusters/{id}/snapshot?force=` | 快照（60s 缓存） |
| GET | `/admin/clusters/{id}/topics?keyword=&onlyUnhealthy=&includeInternal=&page=&pageSize=` | Topic 分页；“仅看异常”按 URP/离线过滤 |
| GET | `/admin/clusters/{id}/topics/{topic}` | 单 Topic 分区/副本/配置（抽屉） |
| GET | `/admin/clusters/{id}/groups?keyword=&state=&topic=&page=&pageSize=` | 消费者组分页；`topic` 用于筛出订阅该 Topic 的组 |
| GET | `/admin/clusters/{id}/groups/{group}?topic=` | 单组详情/成员/分区 Lag（抽屉） |
| GET | `/admin/clusters/{id}/consumption/{topic}/partitions?group=` | 分区消费进度（最新快照，读库） |
| GET | `/admin/clusters/{id}/consumption/{topic}/trend?group=&from=&to=&partitions=&topN=&showAll=` | Lag 趋势 |
| POST | `/admin/clusters/{id}/consumption/{topic}/collect-now?group=` | 立即抓取一次（只写插件数据库，不写 Kafka） |

> `collect-now` 属于本地采集动作，不改变 Kafka 状态；仍需管理员权限并记录审计。

`GET /snapshot` 说明：

- 返回集群摘要（Broker、计数、健康），不返回 Topic/Group 列表。
- `force=false` 命中 60 秒缓存；`force=true` 单飞刷新。
- 集群不可达且存在旧快照：HTTP 200，`stale=true`，`error` 给可读原因。
- 没有旧快照且连接失败：HTTP 200，`stale=true`，`cluster=null`，前端显示错误页。

`GET /topics/{topic}` 响应：

```json
{
  "name": "order-events",
  "partitions": 48,
  "rf": 3,
  "urp": 0,
  "configs": {
    "retention.ms": "604800000",
    "cleanup.policy": "delete",
    "min.insync.replicas": "2",
    "max.message.bytes": "1048576"
  },
  "partitionDetails": [
    {"partition": 0, "leader": 1, "replicas": [1,2,3], "isr": [1,2,3], "beginOffset": 0, "endOffset": 1280222}
  ]
}
```

`GET /groups/{group}` 响应要点：

```json
{
  "name": "user-etl",
  "state": "Stable",
  "coordinator": 3,
  "members": [
    {"memberId": "consumer-1-...", "clientId": "etl-1", "host": "/10.20.8.31",
     "assignments": [{"topic": "user-behavior", "partitions": [0,1,2]}]}
  ],
  "subscriptions": ["user-behavior", "clickstream-raw", "order-events"],
  "lag": [
    {"topic": "user-behavior", "partition": 0, "committed": 1278102, "logEnd": 1280222, "lag": 2120}
  ]
}
```

`GET /consumption/{topic}/trend` 说明：

- `group` 必填；不传时用主组。
- `partitions=P0,P2` 可选；不传且 `showAll=false` 时后端按窗口末端 Lag 取前 `topN`（默认 8）。
- 返回 `series:[{partition, points:[{time,lag}]}]`，points 已降采样。
- 单次响应控制在 2 MB 内；超过时降低采样精度并返回 `downsampled=true`。

### 9.5 错误码

沿用 `ResultCodeConst`，插件补充：

| code | 含义 | 前端处理 |
| --- | --- | --- |
| 0 | 成功 | 正常 |
| 400 | 参数错误 | 表单提示 |
| 401 | 未登录 | 交给控制台 |
| 403 | 非管理员/无权限 | 隐藏写按钮，提示 |
| 404 | 资源不存在 | 空态/返回列表 |
| 409 | 名称冲突、最后一个集群不可删 | 表单提示 |
| 500 | 内部错误 | 通用错误 + traceId |
| 5101 | Kafka 连接失败 | 集群错误页，保留旧快照 |
| 5102 | Kafka 认证失败 | 提示检查 SASL/SSL |
| 5103 | Kafka 权限不足 | 列出缺失 ACL |
| 5104 | SFTP 连接失败 | 目录卡片红色状态 |
| 5105 | 文件解析失败 | 展示坏行样例 |
| 5106 | 数据库写入失败 | 采集状态异常，停止推进游标 |

### 9.6 分页与全量展示的配合

- API 始终分页，避免一次返回上万行。
- 前端 Topic/Group 列表使用“自动翻页直到 total”策略：`pageSize=200`，串行请求，渲染虚拟列表；计数显示 `total / total`，不出现 `10 / 128`。
- 如果 `total > 5000`，显示“已加载 5000 / N，继续加载”按钮，避免浏览器内存爆掉；这是极端保护，不是默认截断。
- 抽屉中的分区表同样分页/虚拟滚动，不固定“前 8 个分区”；原型里的“前 8”只是示意，落地改为完整分页。

---

## 10. 页面设计

### 10.1 信息架构

一级 Tab（插件页面内）：

1. **概览**：全集群/全节点分钟监控。
2. **Kafka Admin**：多集群只读元数据。
3. **采集配置**：目录、频率、存储、跨机器方式。

Admin 二级 Tab：

1. 集群概览
2. Topics
3. 消费者组
4. Topic 消费情况

路由（hash，便于 iframe 内前进/后退）：

```text
#/overview?from=&to=&node=
#/topic/{topic}?from=&to=&node=
#/config
#/admin/{clusterId}/{tab}
```

### 10.2 概览

自上而下：

1. 页头：标题、采集状态、最后更新时间、立即刷新。
2. 工具栏：时间范围（近 1 小时 / 近 6 小时 / 今日）、节点下拉、窗口说明（起止时间 + 采样点数）。
3. KPI 四卡：生产成功、消费成功、当前生产速率、采集状态。
4. 速率曲线：单线，生产/消费切换；右上角当前/均值/峰值；底部数据源与单位。
5. Topic 明细表：Topic、生产成功、消费成功、生产速率、消费速率、失败、趋势、更新时间、合计行；支持搜索、仅看失败、按列排序。
6. 页脚：刷新说明、接口前缀。

交互：

- Topic 名称可点击，进入 `#/topic/{topic}`，带上当前 `from/to/node`。
- 节点切换后 KPI、曲线、表格、合计全部联动。
- 时间范围切换后保留节点；KPI 文案带上范围标签。
- “立即刷新”只触发一次采集并刷新当前查询，不重置时间范围。

### 10.3 Topic 明细

结构与概览一致，差异：

- 面包屑“概览 / Topic 名称”；标题带分区数、状态。
- 工具栏时间范围与概览共享；节点下拉只列该 Topic 有数据的节点。
- 节点消费分布条：每个节点显示负责分区数/总分区数；点击切节点，“全部”回到汇总。
- KPI 第四卡：全部节点显示窗口消费差额 + 失败；单节点显示负责分区 + 消费占比。
- 曲线标题“Topic 速率曲线”，同样单线切换。
- 每分钟明细表：时间、生产条数、消费条数、生产速率、消费速率、失败、消费延迟/负责分区；分页展示，合计行是窗口合计。分钟表的“消费延迟”是该分钟 `produced - consumed`，不是 consumer lag。
- 数据源提示：`stats-*.json · 已按 Topic 过滤`；节点视角追加节点名。

### 10.4 采集配置

布局：左侧目录列表 + 右侧状态卡。

左侧“已配置目录”：

- 每行：名称、类型标签（SFTP/本地/共享/节点）、路径、状态、最新文件时间、今日入库、文件数/大小、编辑、暂停/启用。
- 底部“添加监控目录”。
- 计数显示“4 个目录 · 3 个监听中 · 1 个已暂停”，不截断。

右侧：

1. **采集运行状态**：扫描间隔、文件游标、今日入库、最近写入、解析失败、数据库、明细存储条。
2. **分区消费进度采集**：抓取频率下拉（30 秒/1 分钟/2 分钟/5 分钟）、覆盖集群/分区数、每次写入行数、保留天数、最近抓取、写入表。
3. **跨机器采集**：SFTP（默认，推荐）、共享挂载、Jarboot 节点，三段说明。

添加/编辑弹窗：

- 名称、采集方式（四选一，SFTP 默认且标“推荐”）、目录路径、主机/端口、用户名、认证方式、私钥路径/密码、扫描间隔、文件匹配、高级项（递归、编码、host key 校验）。
- “测试连接”展示：连接耗时、文件数、最新文件、解析样例、坏行数。
- 保存后立即生效；密码留空表示不修改。
- 删除目录需确认，提示“不会删除远程文件，只停止采集并保留历史数据”。

### 10.5 Kafka Admin

#### 10.5.1 布局

- 左侧集群栏：集群名、环境标签、broker 数/bootstrap、健康点、添加集群；底部“只读获取元数据”。
- 右侧头部：集群名、环境、健康状态、bootstrap、最后同步时间、刷新/编辑/删除。
- 二级 Tab + 四个面板。

#### 10.5.2 集群概览

- KPI：Broker 数、Topic 数、分区总数、副本总数/副本不足/离线。
- Broker 表：Broker、Host、Rack、角色（Controller）、Leader 分区、副本数、状态。
- 集群信息卡：Cluster ID、Controller、分区总数、默认副本数、URP、离线分区。
- 数据来源标注 `describeCluster + describeTopics`；刷新说明 60 秒。

#### 10.5.3 Topics

- 搜索、仅看异常、计数 `128 / 128`。
- 表：Topic、分区、副本、保留、大小、清理策略、状态、箭头。
- 全部加载 + 虚拟滚动；不出现固定“前 N”。
- 点击行打开右侧抽屉：分区与副本（完整分页）、ISR、Leader、Topic 配置；抽屉内“加载中/失败重试”。
- 副本不足的 Topic 状态红色，分区行中 ISR 少于副本数标红。

#### 10.5.4 消费者组

- 搜索、状态筛选、计数 `24 / 24`。
- 表：组名、状态、成员数、订阅 Topic、总 Lag、Coordinator。
- 点击行打开抽屉：成员与分区分配、Topic 筛选下拉、分区消费进度表、筛选内 Lag。
- Empty 组显示“暂无成员”，不显示 Lag 曲线。

#### 10.5.5 Topic 消费情况

- 顶部：Topic 下拉（可搜索）、消费者组下拉（新增，见 7.6）、抓取频率提示、刷新。
- KPI：分区数、总 Lag、消费速率、最大分区 Lag（含分区号）。
- 分区消费进度表：分区、当前 Offset、Log End、Lag、消费速率、状态；点击行切换单分区曲线；选中行高亮。
- 消费延迟趋势卡：
  - 标题“消费延迟趋势”；
  - 标题下方第一行：曲线分区下拉、起止时间（秒级）、显示全部分区开关；
  - 图例；
  - 图表；
  - 说明：默认前 8 个分区、采样点数量、数据来自每分钟抓取。
- 时间选择：`00:00:00`–`23:59:59`，提交毫秒；非法起止自动纠正并提示。
- 数据来源：数据库最新快照 + 趋势表；不是实时 Admin 查询，避免每次打开页面压 Kafka。

### 10.6 交互细节

| 场景 | 行为 |
| --- | --- |
| 切换集群 | 取消旧请求、关抽屉、清空面板、加载新快照；URL 记录 clusterId |
| 切换 Admin Tab | 保留当前集群；首次进入 Tab 才请求该 Tab 数据；已加载的 60 秒内不重复拉 |
| 打开抽屉 | 立即显示骨架屏；请求单实体；失败显示重试；不阻塞列表 |
| 关闭抽屉 | 释放请求；保留列表滚动位置 |
| 删除当前集群 | 确认后切到列表第一个；删除最后一个后显示空态 + “添加集群” |
| 集群连接失败 | 头部红色状态 + 错误原因；保留旧快照并标“数据可能过期” |
| Topic 搜索 | 前端 300ms 防抖；后端分页搜索；清空恢复全部 |
| 组 Topic 筛选 | 只影响抽屉内成员分配和 Lag 表；顶部“筛选内 Lag”同步 |
| 显示全部分区 | 分区数 > 8 才可用；切换后重新请求 trend，`showAll=true` |
| 时间范围非法 | 结束 ≤ 开始：开始时间调整时自动把结束设为 +60 秒；结束时间调整时把开始设为 -60 秒；边界 00:00:00/23:59:59 做钳制 |

### 10.7 状态与空态

每个面板必须实现：

- 加载：骨架屏/行占位，不显示 `0` 冒充数据。
- 空：说明“没有数据”的原因（未采集/时间范围无数据/没有权限），给下一步动作。
- 错误：错误码、可读原因、重试按钮；Admin 保留旧快照。
- 禁用：无权限时写按钮置灰并提示“需要管理员”。

### 10.8 主题与可访问性

- 复用原型 `--jb-*` 变量；亮色下对比度 ≥ 4.5:1。
- 图表颜色 8 色循环，除颜色外同时用图例文字区分；不只靠颜色表达状态。
- 键盘：Tab 可到所有按钮/下拉；抽屉 Esc 关闭；焦点回到触发元素。
- 表格表头 `scope="col"`；图表 `role="img"` + `aria-label`。
- 数字使用等宽字体，右对齐；时间显示本地时区。

---

## 11. 关键流程

### 11.1 首屏加载

```text
页面 init
  → 解析 theme / hash
  → GET /status（采集状态）
  → GET /stats/overview（默认近 1 小时、node=all）
  → 渲染 KPI / 曲线 / Topic 表
  → 启动 60s 页面刷新定时器（仅页面可见时）
```

失败：状态接口失败不影响概览；概览失败显示错误卡，保留筛选条件。

### 11.2 Topic 下钻

```text
点击 Topic
  → pushState #/topic/{topic}?from&to&node
  → GET /stats/topics/{topic} + /minutes?page=1
  → 渲染与概览相同的 KPI/曲线结构
  → 返回概览时恢复原筛选
```

### 11.3 SFTP 目录接入

```text
添加目录
  → 选择 SFTP（默认）
  → 填主机/用户/私钥
  → 测试连接：登录 → 列目录 → 读最新文件前 3 行 → 解析
  → 保存（密码 AES 加密）→ 立即扫描一次
  → 目录卡片变“监听中”，显示最新文件/今日入库
```

失败：保留表单，展示具体错误（认证失败/目录不存在/无权限/解析 0 条），不保存半成品配置。

### 11.4 HA 节点切换

```text
概览 node=all
  → 汇总两台机器
  → 切 node-1
  → 只查 node_id=node-1
  → KPI/曲线/Topic 表联动
  → Topic 明细页 node 下拉只显示该 Topic 有数据的节点
```

注意：节点切换不改变历史数据归属；rebalance 后的归属变化体现在新分钟的数据里。

### 11.5 Admin 60 秒刷新

```text
进入 Admin / 切集群
  → GET /snapshot（force=false，集群摘要）
  → 后端无缓存则单飞构建，写缓存
  → 前端渲染头部/集群概览
  → 当前 Tab 拉分页列表（Topics 或 消费者组）
  → setInterval 60s，页面可见时才请求
  → 手动刷新 force=true
  → 失败：返回旧快照 stale=true，页面顶部黄色提示
```

### 11.6 Lag 采集

```text
每 N 秒（默认 60）
  → 遍历启用的 Admin 集群
  → AdminClient.listConsumerGroups
  → 选主组（每个 Topic 一个）
  → listConsumerGroupOffsets(group)
  → listOffsets(所有分区)
  → 计算 lag，批量写 kafka_partition_lag
  → 更新内存最新快照，供消费页秒开
```

失败：单集群失败不影响其他集群；连续失败 3 次在集群列表标红；不删除历史数据。

### 11.7 集群编辑/删除

```text
编辑
  → 回填（密码为空，占位“已保存”）
  → 修改 bootstrap/认证
  → 测试连接（可选）
  → 保存 → 关闭旧 AdminClient → 清缓存 → 重新拉快照

删除
  → 二次确认（输入集群名或勾选确认）
  → 删除本地配置 + 关闭连接 + 清缓存
  → 若是当前集群，切到第一个
  → 最后一个集群禁止删除
```

---

## 12. 非功能设计

### 12.1 性能目标

| 场景 | 目标 |
| --- | --- |
| 概览查询（1 小时、128 Topic、2 节点） | P95 < 300 ms |
| 概览查询（24 小时） | P95 < 800 ms |
| Topic 分钟明细（1 页 50 行） | P95 < 150 ms |
| Admin 快照（128 Topic / 1.5k 分区，冷缓存） | < 8 s |
| Admin 快照（命中缓存） | < 50 ms |
| Topic 抽屉（单 Topic，48 分区） | < 1.5 s |
| Group 抽屉（单组，5 Topic） | < 2 s |
| Lag 趋势（48 分区 × 24h，降采样后） | < 1.5 s，响应 < 2 MB |
| 采集入库 | 500 行/批，单批 < 300 ms |

### 12.2 安全

- 认证：沿用 Jarboot JWT Cookie；写接口要求 `ROLE_ADMIN`。
- 授权：Admin 只读接口对所有登录用户开放；目录/集群/频率修改仅管理员。
- 凭据：AES 加密；日志、异常、接口响应全部脱敏；前端不把密码写 localStorage。
- SFTP：默认严格 host key；私钥文件权限校验（POSIX 600）；禁止把私钥内容存 JSON。
- Kafka：优先 TLS；SASL 密码不落日志；`AdminClient` 的 `client.id` 带插件前缀，便于审计。
- Web：所有动态文本 `textContent`/转义，禁止 `innerHTML` 拼接用户输入；抽屉/表格渲染统一转义。
- 审计：新增/编辑/删除目录、修改频率、新增/编辑/删除集群、手动同步、加入 Lag 采集，全部记录操作人、时间、对象、结果。
- SSRF：bootstrap 和 SFTP 主机由管理员配置，普通用户不可写；仍校验端口范围 1–65535，禁止空 host。

### 12.3 可观测性

- 日志：`[kafka-monitor]` 前缀；采集日志带 `sourceId`、文件名、行号；Admin 日志带 `clusterId`、耗时。
- 指标（内存计数器，`/status` 暴露）：
  - 扫描轮次、读取文件数、解析行数、入库行数、坏行数；
  - 队列深度、最近成功/失败时间；
  - Admin 快照耗时、缓存命中率、连接失败次数；
  - Lag 采集耗时、写入行数、失败集群数。
- 线程名统一，jstack 可定位。
- 错误日志限流：同一错误 1 分钟最多 5 条，避免刷爆日志。

### 12.4 兼容性

| 项 | 范围 |
| --- | --- |
| Kafka Broker | 2.6+；重点验证 2.8、3.4、3.6 |
| Kafka 协议 | PLAINTEXT、SSL、SASL_PLAINTEXT、SASL_SSL（PLAIN/SCRAM-SHA-256/512） |
| Kafka 模式 | ZooKeeper 与 KRaft 均可（Admin API 不依赖 ZK） |
| 操作系统 | Linux（主）、Windows（Jarboot 本机） |
| 数据库 | Derby（宿主默认）；SQL 不使用数据库方言特性过强的语法 |
| JDK | 17 |
| 浏览器 | Chrome/Edge 最近两个大版本 |

### 12.5 容量保护

- 单次查询最大时间跨度 7 天；超过返回参数错误。
- 单次趋势查询最多 128 个分区；超过要求先筛选，避免 1,000 条曲线。
- 单次响应序列点上限 2,000/分区；超过降采样。
- 入库队列满时丢弃本轮扫描（不是丢已读数据），下一轮从游标继续。
- 数据库剩余空间 < 200 MB 时停止写入并告警。

---

## 13. 代码结构

### 13.1 目录

```text
plugins/kafka-monitor-plugin/
├── pom.xml
├── README.md
├── docs/
│   ├── design.md
│   └── prototype/
├── src/main/java/io/github/majianzheng/jarboot/plugin/kafka/
│   ├── KafkaMonitorPlugin.java
│   ├── config/
│   │   ├── PluginConfig.java
│   │   ├── PluginConfigStore.java
│   │   ├── SourceConfig.java
│   │   └── ClusterConfig.java
│   ├── collect/
│   │   ├── SourceScanner.java
│   │   ├── FileSource.java
│   │   ├── LocalFileSource.java
│   │   ├── SftpFileSource.java
│   │   ├── IngestService.java
│   │   └── LagCollector.java
│   ├── parse/
│   │   ├── StatsParser.java
│   │   └── SampleRecord.java
│   ├── store/
│   │   ├── SampleRepository.java
│   │   ├── CursorRepository.java
│   │   ├── LagRepository.java
│   │   └── SchemaInitializer.java
│   ├── query/
│   │   ├── StatsQueryService.java
│   │   └── model/...
│   ├── admin/
│   │   ├── AdminClientPool.java
│   │   ├── AdminSnapshotService.java
│   │   └── model/...
│   ├── controller/
│   │   ├── StatsController.java
│   │   ├── ConfigController.java
│   │   └── AdminController.java
│   └── web/
│       └── GlobalExceptionHandler.java
└── src/main/resources/
    ├── META-INF/jarboot-plugin.properties
    └── page/
        ├── index.html
        └── assets/
            ├── prototype.css
            └── prototype.js
```

### 13.2 依赖与打包

`pom.xml` 关键点：

```xml
<artifactId>kafka-monitor-plugin</artifactId>
<finalName>kafka-monitor-plugin</finalName>

<dependencies>
  <dependency>
    <groupId>io.github.majianzheng</groupId>
    <artifactId>jarboot-api</artifactId>
    <scope>provided</scope>
  </dependency>
  <dependency>
    <groupId>io.github.majianzheng</groupId>
    <artifactId>jarboot-common</artifactId>
    <scope>provided</scope>
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-web</artifactId>
    <scope>provided</scope>
  </dependency>
  <dependency>
    <groupId>org.apache.kafka</groupId>
    <artifactId>kafka-clients</artifactId>
    <version>3.6.1</version>
  </dependency>
  <dependency>
    <groupId>com.github.mwiede</groupId>
    <artifactId>jsch</artifactId>
    <version>0.2.20</version>
  </dependency>
  <dependency>
    <groupId>org.slf4j</groupId>
    <artifactId>slf4j-api</artifactId>
    <scope>provided</scope>
  </dependency>
</dependencies>
```

运行参数：

- Kafka 客户端关闭 JMX reporter（`metric.reporters` 设为空），避免与宿主 JMX 命名冲突；
- 所有客户端 `client.id` 带 `kafka-monitor-` 前缀，便于在 broker 侧识别连接。

打包：

- 使用 `maven-shade-plugin` 把 `kafka-clients`、`jsch` 打成普通 uber-jar，排除 `META-INF/*.SF/*.DSA/*.RSA`，`createDependencyReducedPom=false`。
- 不要使用 `spring-boot-maven-plugin` 的 `repackage`；插件必须是普通 jar，不能有 `BOOT-INF/` 嵌套结构。
- `provided` 依赖不进入插件 jar，避免与宿主类冲突。
- 产物 `target/kafka-monitor-plugin.jar`，复制到 `${JARBOOT_HOME}/plugins/server/`。

### 13.3 模块注册与分发

1. 根 `pom.xml` 的 `dev` / `prod` profile 增加：
   ```xml
   <module>plugins/kafka-monitor-plugin</module>
   ```
2. `packaging/src/main/assembly/assembly.xml` 增加插件 jar 与页面分发（按 demo 的格式）。
3. `META-INF/jarboot-plugin.properties`：
   ```properties
   name=Kafka Monitor Plugin
   version=@revision@
   author=majianzheng
   description=Kafka 生产消费监控、Topic 下钻与多集群只读 Admin
   ```
4. 页面入口必须是 `page/index.html`；资源用相对路径 `assets/...`，不要写 `/assets/...`。

---

## 14. 测试与验收

### 14.1 测试矩阵

| 层 | 用例 |
| --- | --- |
| 解析 | 规范 JSONL、字段别名、无时区、epoch 秒/毫秒、坏行、超长行、未知字段、重复分钟 |
| 游标 | 新文件、追加、截断、同名替换、文件删除后恢复、半行 |
| 入库 | 同分钟重复覆盖、批事务回滚、Derby 重启恢复、保留清理 |
| SFTP | 密码/私钥、目录不存在、认证失败、host key 不匹配、断线重连、续读 |
| 查询 | 全部/单节点、时间边界、空窗口、跨天、今日累计、Top N |
| Admin | 三协议连接、认证失败、无权限、128 Topic、24 组、单 Topic 抽屉、组筛选 |
| Lag | 单组/多组、无提交位点、Lag=0、分区新增、分区下线、采集失败 |
| 页面 | 亮/暗主题、空态、错误态、抽屉 Esc、时间非法、显示全部分区、计数不截断 |
| 兼容 | Kafka 2.8/3.4/3.6；Linux/Windows；Chrome/Edge |

集成测试建议：

- Derby 用临时目录启动，测试前建表、测试后删除。
- SFTP 用 Apache MINA SSHD 起一个内嵌服务器，准备测试文件。
- Kafka 用 Testcontainers 或本地 compose；CI 无 Docker 时用 Mock AdminClient 单测快照逻辑。

### 14.2 验收清单

- [ ] 概览 KPI 是所选窗口累计，不是固定“今日累计”。
- [ ] 速率曲线单线，可切换生产/消费，不出现双线同屏。
- [ ] 节点下拉真实联动 KPI、曲线、Topic 表和合计。
- [ ] Topic 名称可点击进入明细，明细结构与概览一致，粒度收敛到 Topic。
- [ ] Topic 明细可选节点，单节点显示负责分区/消费占比。
- [ ] 采集配置默认 SFTP，支持本机/共享挂载；添加目录可测试连接。
- [ ] 分区消费进度抓取频率可配置，落库 Derby，修改后不重启生效。
- [ ] Admin 只读；集群可新增/编辑/删除；删除只删本地配置。
- [ ] Admin 快照进入/切集群拉一次，激活期间 60 秒刷新，与采集独立。
- [ ] Topics 128 个全部可滚动查看，计数 128/128，不截断。
- [ ] 消费者组 24 个全部可查看，计数 24/24，不截断。
- [ ] Topic 抽屉按需加载，分区/副本/配置完整；不一次性拉全部 Topic 详情。
- [ ] 组抽屉支持 Topic 筛选，成员分配和 Lag 表联动，“筛选内 Lag”正确。
- [ ] Topic 消费情况支持组选择、分区进度、Lag 趋势、单分区/多分区、Top 8、显示全部。
- [ ] 消费延迟趋势时间范围可选到秒，非法起止自动纠正。
- [ ] 空态、错误态、权限不足、集群不可达都有明确提示，不显示假数据。

---

## 15. 实施计划

| 阶段 | 内容 | 交付 |
| --- | --- | --- |
| P0 骨架 | pom、插件入口、配置存储、建表、页面壳、`/status` | 可启动、可打开空页面 |
| P1 采集 | 本机/SFTP/挂载、解析、游标、入库、概览/Topic API 与页面 | 监控主链路可用 |
| P2 Admin 基础 | 集群 CRUD、AdminClientPool、快照、Broker/Topic/Group 列表、Topic/Group 抽屉 | Admin 只读可用 |
| P3 消费与 Lag | Lag 采集、分区进度、趋势、组选择、Top N、时间范围、保留清理 | 消费页完整 |
| P4 加固 | 权限/审计、容量保护、错误态、测试、打包、README、截图更新 | 可交付 |

依赖关系：P1 不依赖 Admin；P2 不依赖 Lag 明细；P3 依赖 P2 的集群配置和 AdminClientPool。

“Jarboot 节点”采集模式放在 P4 之后，作为独立迭代；首版页面保留入口但标注“需节点安装插件”，避免用户误以为已可用。

---

## 16. 风险与待确认

### 16.1 需要业务方确认

1. **统计 JSON 的真实字段名**：本文按规范格式定义，并做常见别名兼容。请提供一份真实样例（脱敏即可），确认 `minute`、`produced`、`consumed`、`failed`、`partitions` 的实际命名。
2. **是否上报分区归属**：如果业务程序不输出 `partitions`，Topic 明细的“负责分区”只能显示 `—`；是否需要在业务侧补充。
3. **Topic 消费情况的消费者组**：Lag 必须绑定消费组。本文建议增加“消费者组”下拉，默认每 Topic 主组；是否接受在原型上补这个控件。
4. **Lag 采集范围**：默认“每 Topic 一个主组”。是否允许管理员开启“全部活跃组”（容量风险见 6.3）。
5. **默认 Top N**：暂定 8；是否改成 5 或 10。
6. **保留天数**：Topic 明细 30 天、Lag 明细 7 天、小时聚合 30 天，是否符合运维要求。
7. **节点模式**：首版是否必须支持 Jarboot 节点采集，还是 P4 以后再做。

### 16.2 技术风险

| 风险 | 影响 | 缓解 |
| --- | --- | --- |
| Derby 数据量增长 | 查询变慢、磁盘满 | 保留策略、小时聚合、容量告警、默认单组采集 |
| Admin 全量元数据耗时 | 首屏慢 | 后台分批构建缓存；首屏先返回集群摘要和 Topic/Group 总数，分区/URP 计数为 `null` 时显示“计算中”；60 秒快照不等待全量扫描 |
| 消费者组过多 | Lag 采集放大 | 主组模式、最多 8 组、超限拒绝 |
| SFTP 网络抖动 | 采集延迟 | 游标、退避、断点续读、状态可见 |
| Kafka 版本差异 | 部分 API 不支持 | 以 2.6 为基线，启动时探测，降级字段显示 `—` |
| 业务程序重复写同一分钟 | 数据覆盖/偏大 | 同批次聚合、游标幂等、文档要求一次写全 |
| 两台机器 rebalance 重叠 | 集群合计短暂偏大 | 文档说明；可选按分区去重增强 |
| 密码迁移 | 换机后无法解密 | 文档明确重新输入；配置备份不含可用密钥 |

---

## 附录 A 原型与页面映射

| 原型截图 | 页面 | 说明 |
| --- | --- | --- |
| `01-overview-dark.png` | 概览 | 暗色，KPI/曲线/Topic 表 |
| `02-overview-light.png` | 概览 | 亮色 |
| `03-overview-consume-dark.png` | 概览 | 消费速率切换 |
| `04-topic-dark.png` | Topic 明细 | 全部节点 |
| `05-topic-node1-dark.png` | Topic 明细 | 单节点视角 |
| `06-config-dark.png` | 采集配置 | 目录/状态/抓取频率/跨机器 |
| `07-add-directory-dark.png` | 添加目录 | SFTP 默认 |
| `08-admin-overview-dark.png` | Admin 集群概览 | 暗色 |
| `08b-admin-overview-light.png` | Admin 集群概览 | 亮色 |
| `09-admin-topics-dark.png` | Admin Topics | 128 全量 |
| `10-admin-topic-drawer-dark.png` | Topic 抽屉 | 分区副本 + 配置 |
| `11-admin-groups-dark.png` | Admin 消费者组 | 24 全量 |
| `12-admin-group-drawer-dark.png` | 组抽屉 | 全部 Topic |
| `12b-admin-group-drawer-filter-dark.png` | 组抽屉 | 筛选单 Topic |
| `13-admin-add-cluster-dark.png` | 添加集群 | SASL_SSL 表单 |
| `14-admin-edit-cluster-dark.png` | 编辑集群 | 回填 |
| `15-admin-delete-cluster-dark.png` | 删除集群 | 只删本地配置 |
| `16-admin-consumption-all-dark.png` | Topic 消费情况 | 全部 6 分区 |
| `17-admin-consumption-single-dark.png` | Topic 消费情况 | 单分区 |
| `18-admin-consumption-range-dark.png` | Topic 消费情况 | 自定义时间范围 |
| `19-admin-consumption-topn-dark.png` | Topic 消费情况 | Top 8 |
| `20-admin-consumption-showall-dark.png` | Topic 消费情况 | 显示全部 |

## 附录 B 术语

| 术语 | 含义 |
| --- | --- |
| 上报节点 | 运行业务 Kafka 程序、产出统计文件的机器，如 `node-1` |
| 主组 | 每个 Topic 默认用于 Lag 采集和展示的消费者组 |
| 窗口差额 | 选中时间窗口内“生产成功 - 消费成功”，不是 Kafka Lag |
| Log End Offset | 分区当前最新消息位点 |
| Committed Offset | 消费者组已提交的位点 |
| Lag | `Log End Offset - Committed Offset` |
| URP | Under Replicated Partitions，副本不足分区 |
| 快照 | Admin 一次拉取并缓存的集群摘要数据 |
| 游标 | 每个采集文件已成功入库的字节位置 |
