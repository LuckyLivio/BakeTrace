# BakeTrace

连锁烘焙食品批次追溯与召回系统。品控员从两家门店的投诉查到共同原料，沿实际投料单追踪间接受影响的成品，确认召回后冻结仓余并向门店下发核查任务。中文页面使用 Vue 3 + Vite，后端使用 Spring Boot 3 + MyBatis，业务数据保存在 MySQL 8 InnoDB。[业务设计与完整演示账本](docs/phase-01-design.md)

## 首次启动

需要 Python 3.9 或更高版本、浏览器，以及已启动的 Docker Desktop（Linux 容器模式）或带 Compose 和 Buildx 插件的 Docker Engine。Compose 需要支持 `up --wait`。首次构建需要联网下载镜像和依赖。取得私有仓库访问权限后执行以下命令。收到源码 ZIP 的同学可以直接解压，在含有 README 的目录执行最后一行。

```sh
git clone https://github.com/LuckyLivio/BakeTrace.git
cd BakeTrace
python3 scripts/start-demo.py
```

Windows 可将 `python3` 换成 `py -3`。启动器会生成本机凭据、启动 MySQL 8 与 Java 后端和中文前端，并通过业务接口准备一轮 `DEMO-` 样例。看到调查编号和批号后，打开 [本机工作台](http://127.0.0.1:5175/)。

| 窗口 | 账号 | 密码位置 |
| --- | --- | --- |
| 普通窗口 · 品控 | `qc` | 本地 `.baketrace-demo/.env` 的 `BT_QC_PASSWORD` |
| 无痕窗口 · 仓库 | `warehouse` | 同一文件的 `BT_WAREHOUSE_PASSWORD` |

店员账号为 `east`、`west`，密码分别见同一文件的 `BT_EAST_PASSWORD`、`BT_WEST_PASSWORD`。普通窗口和无痕窗口分别保存登录身份，同一窗口里的两个标签会共用身份。

在同一源码目录运行 `python3 scripts/start-demo.py --stop` 停机并保留数据卷。请保留该目录和本地凭据，下次在原位置运行启动命令即可查回原单。若网页端口已被占用，可指定 `--port 5176`。想重新演示确认召回，使用新前缀，例如 `python3 scripts/start-demo.py --prefix SHOW2-`。每次以脚本实际输出的调查号和完整批号为准。

## 单人答辩操作表

开发小组共三人，由一名讲者全程切换两个窗口。PPT 加软件演示总目标 **3 分 40 秒**，计划给 PPT **2 分 10 秒**，软件演示 **90 秒**。讲者排练后填写实际用时（PPT ______，软件 ______，合计 ______）。

上场前，在品控窗口打开本轮调查；在仓库窗口选东店，填入启动器输出的间接影响链末端批号（如 `DEMO-CA03`）和 3 件，保持此页。下表用批号末段指代本轮实际批号。

| 计划时段 | 讲者说什么 | 在哪个窗口操作 | 屏幕出现什么 |
| --- | --- | --- | --- |
| 0–15 秒 | “东店投诉可颂，西店投诉曲奇。没有收到投诉的这批蛋糕能发吗？” | 品控窗口，指出两条投诉 | 东店 CR01、西店 CK02 和各自的原出库单。 |
| 15–45 秒 | “共同原料是这批黄油。它先进入奶油馅，这锅馅又进了蛋糕。” | 品控窗口，勾选 B17，追踪到 CA03，点开一条生产单行后返回 | B17 → F03 → CA03；两段分别对应 1500 g 黄油和 3000 g 奶油馅。原单高亮对应的行，返回后仍保留所选路径。 |
| 45–60 秒 | “核实原单后确认召回。仓库冻结剩余成品，门店核查已经发出的数量。” | 品控窗口，填写理由，确认并打开召回单 | CA03 一行依次为仓库 16、东店 8、西店 6 件；合计 56、51、53 件。 |
| 60–90 秒 | “这张出库单提前填好了，现在提交也会被拦。同款另一批蛋糕仍可发货。” | 切回仓库旧页，提交 3 件。将同一行换成启动器给出的正常批号（如 `DEMO-CA04`），数量改为 1 件，再提交 | 首次提交保留东店、批号和 3 件，提示冻结并链接本轮召回单。换批后显示成功出库单号，打开可见东店实发 1 件。 |

| 成品批次 | 仓库冻结（件） | 东店应核查（件） | 西店应核查（件） |
| --- | ---: | ---: | ---: |
| CR01 可颂 | 20 | 18 | 12 |
| CK02 曲奇 | 20 | 25 | 35 |
| CA03 奶油蛋糕 | 16 | 8 | 6 |
| **合计** | **56** | **51** | **53** |

原料 B17 冻结 1700 g，半成品 F03 冻结 500 g。正常蛋糕 CA04 使用 B18 → F04，发 1 件后余 13 件。门店人员可另行登录「门店核查」填写实收、尚存、已售和差异说明。

本次从源码 ZIP 解压启动，使用独立的原生 MySQL 8.4.13 空库和前缀 `DEMO-`。调查 1 关联东店 TS-1、西店 TS-2。SC-3 第 1 行和 SC-5 第 1 行串起黄油、奶油馅和蛋糕。确认后生成 ZH-1，旧页提交 3 件返回 HTTP 409 / `LOT_FROZEN`，改发正常蛋糕 1 件生成 CK-3。以下三张投影截图均来自这一轮。[调查与投料原单](docs/images/delivery-investigation.png) · [召回对账](docs/images/delivery-recall.png) · [旧出库页首次提交被拦](docs/images/delivery-blocked.png)

## 分开启动前后端（开发方式）

准备 MySQL 8、JDK 17 或已验证的 JDK 24、Maven 3.9、Node.js 22.12+、npm 和 Python 3.9+。在源码目录运行 `python3 scripts/setup-demo-accounts.py` 生成本机开发配置 `.env`。已有配置会保留。分开启动使用此文件中的密码。

1. **数据库**。可以用 `docker compose up -d --wait mysql` 启动开发用 MySQL，默认地址为 `127.0.0.1:13306`。若使用自己的 MySQL 8，请先在空库中为应用创建业务库和账号，例如用管理员账号执行以下 SQL，将密码占位符换成新生成的 `DB_PASSWORD`。

   ```sql
   CREATE DATABASE baketrace CHARACTER SET utf8mb4;
   CREATE USER 'baketrace'@'127.0.0.1' IDENTIFIED BY '换成本机的DB_PASSWORD';
   GRANT ALL PRIVILEGES ON baketrace.* TO 'baketrace'@'127.0.0.1';
   ```

   编辑 `.env`，让 `DB_URL`、`DB_USER`、`DB_PASSWORD` 对应该实例。例如本机监听 3306 时，使用 `DB_URL='jdbc:mysql://127.0.0.1:3306/baketrace'`。Flyway 在后端启动时自动建表。

2. **Java 后端**。在终端一从仓库根目录载入配置，运行 Spring Boot。下面的环境变量命令适用于 sh、bash 和 zsh；请用 `mvn -v` 核对 Maven 所用的 JDK。

   ```sh
   . ./.env
   export DB_URL DB_USER DB_PASSWORD BT_WAREHOUSE_PASSWORD BT_QC_PASSWORD BT_EAST_PASSWORD BT_WEST_PASSWORD
   mvn -f backend/pom.xml spring-boot:run
   ```

3. **前端与样例**。在终端二运行以下命令，打开 [开发工作台](http://127.0.0.1:5173/)。在终端三载入步骤 2 的同一组变量，运行 `python3 scripts/prepare-demo.py --prefix DEMO-`。这些批号和单号来自本机业务数据库。

   ```sh
   cd frontend
   npm ci
   npm run dev
   ```

默认后端地址为 `http://127.0.0.1:8080`。若端口被占用，可在启动后端时指定 `SERVER_PORT`，前端设置 `BAKETRACE_API_TARGET=http://127.0.0.1:<后端端口>` 并运行 `npm run dev -- --port <前端端口>`；样例脚本设置 `API_BASE=http://127.0.0.1:<后端端口>/api`。停止开发服务时，在前后端终端分别按 Ctrl+C；通过 Compose 启动的开发数据库可用 `docker compose stop mysql` 停止。

## 两种 MySQL 提交顺序

启动后端，载入与后端相同的数据库及账号环境变量，并确保本机有 `mysql` 客户端（可用 `MYSQL_BIN` 指定其路径）。下列命令各建一组独立批次，由两个 API 会话竞争库存守卫锁，第三个 MySQL 连接控制放行，脚本核对真实出库行、冻结快照及门店任务。请在同一终端执行。

```sh
run_id=$(date +%Y%m%d%H%M%S)
python3 scripts/prepare-demo.py --prefix "S${run_id}-"
python3 scripts/verify-recall-order.py --prefix "S${run_id}-" --first shipment
python3 scripts/prepare-demo.py --prefix "R${run_id}-"
python3 scripts/verify-recall-order.py --prefix "R${run_id}-" --first recall
```

| 先提交的业务 | 额外向东店发 3 件 CA03 | CA03 冻结 | 东店核查 CA03 | 成品冻结 / 东店核查 / 西店核查 |
| --- | --- | ---: | ---: | --- |
| 出库 | HTTP 201，生成出库单 | 13 | 11 | 53 / 54 / 53 件 |
| 召回 | HTTP 409，返回 `LOT_FROZEN` 和召回单号 | 16 | 8 | 56 / 51 / 53 件 |

出库先成功的场景还会在召回后重发原出库请求，核对 HTTP 200、原出库单号以及与重试前相同的仓余、出库行数和门店核查量。两种场景都会重发确认请求，核对原召回单号及任务数量。

执行 `python3 scripts/verify-stock-race.py` 可独立复核第三阶段的库存争用。两个请求同时争用最后一件成品，只有一笔出库成功。以上脚本使用真实 MySQL，过账后保留测试单据。

## 自动化测试与构建

```sh
mvn -f backend/pom.xml test
mvn -f backend/pom.xml package
(cd frontend && npm ci && npm run build)
```

后端自动化测试使用 MockMvc、实际服务与隔离的 H2 内存库，覆盖登录权限、单据幂等、事务回滚与召回并发。项目未使用 Mockito 的 inline mock，测试依赖已排除 Mockito。Oracle JDK 24、Maven 3.9.9 上，标准测试和打包各通过 31 项；在禁用 JVM 动态代理加载与 attach 的条件下也通过了 31 项。编译目标为 Java 17。可执行 JAR 在 `backend/target/baketrace-0.1.0.jar`，前端静态文件在 `frontend/dist/`。

## 导出源码 ZIP

在克隆目录执行下列命令，从当前提交导出源码、迁移、配置模板、演示脚本和截图。本机密码、数据卷和构建目录仅留在本机。接收者解压后进入 `BakeTrace` 文件夹，即可按本文首节启动。

```sh
git archive --format=zip --prefix=BakeTrace/ --output=../BakeTrace-source.zip HEAD
```
