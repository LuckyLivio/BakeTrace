# BakeTrace

连锁烘焙食品批次追溯与召回系统。品控员从两家门店的投诉查到共同原料，沿实际投料单追踪间接受影响的成品，确认召回后冻结仓余并向门店下发核查任务。中文页面使用 Vue 3 + Vite，后端使用 Spring Boot 3 + MyBatis，业务数据保存在 MySQL 8 InnoDB。[业务设计与完整演示账本](docs/phase-01-design.md)

## 本机启动

准备 JDK 17、Maven 3.9、Node.js 22.12+、npm 和 Python 3.9+。已有 MySQL 8 或 Docker Compose 二选一。取得源码后，以下命令都从仓库根目录执行。

1. 首次克隆后准备本机配置。已有 `.env` 时复用原文件。

   ```sh
   git clone https://github.com/LuckyLivio/BakeTrace.git
   cd BakeTrace
   test -f .env || cp .env.example .env
   python3 scripts/setup-demo-accounts.py
   ```

   使用 Compose 时，在 `.env` 填入 `DB_PASSWORD` 和 `MYSQL_ROOT_PASSWORD`，两项可各用一次 `openssl rand -hex 24` 生成，然后运行 `docker compose up -d --wait`。默认端口为 `127.0.0.1:13306`，数据库使用持久卷。已有 MySQL 8 时，准备 UTF-8 业务库，授予应用账号该库的建表、修改表和读写权限，填写 `DB_URL`、`DB_USER`、`DB_PASSWORD`。Flyway 会在后端启动时升级已有数据表。

2. 在终端一载入连接和账号配置，启动后端。在新终端运行后面的演示脚本时，也先执行这里的前两行。

   ```sh
   . ./.env
   export DB_URL DB_USER DB_PASSWORD BT_WAREHOUSE_PASSWORD BT_QC_PASSWORD BT_EAST_PASSWORD BT_WEST_PASSWORD
   mvn -f backend/pom.xml spring-boot:run
   ```

3. 在终端二启动前端，浏览器打开 [BakeTrace 工作台](http://127.0.0.1:5173/)。

   ```sh
   (cd frontend && npm ci && npm run dev)
   ```

| 登录账号 | 本机密码所在字段 | 页面操作 |
| --- | --- | --- |
| `warehouse` | `BT_WAREHOUSE_PASSWORD` | 原料入库、生产投料、成品出库、查看召回单 |
| `qc` | `BT_QC_PASSWORD` | 双批次调查、核对原始单据、确认召回、查看门店回执 |
| `east` | `BT_EAST_PASSWORD` | 东店登记投诉、核查本店任务、提交回执 |
| `west` | `BT_WEST_PASSWORD` | 西店登记投诉、核查本店任务、提交回执 |

密码由上面的脚本分别生成，保存在 Git 忽略的 `.env`。首次启动后端时创建账号，数据库保存加盐密码哈希，后续重启复用这些账号。答辩时可用两个独立浏览器会话分别登录仓管和品控，保留仓管的出库页面。

本机实测使用 MySQL 8.4.13 与 JDK 24，编译目标为 Java 17。本机已有的独立 MySQL 实例停止后可从仓库根目录执行 `.local/mysql84/server/bin/mysqld --defaults-file="$PWD/.local/mysql84/my.cnf" --daemonize`。若调整后端 `SERVER_PORT`，同时更新 Vite 的 `BAKETRACE_API_TARGET` 与脚本的 `API_BASE`，例如 `http://127.0.0.1:8081` 和 `http://127.0.0.1:8081/api`。

## 三人答辩演示（软件操作约 90 秒）

上场前，在已载入环境变量的终端为本轮准备一个新前缀。脚本通过 Java 接口建立原料、生产、出库和投诉的实际单据，输出本轮的 `investigationId`、完整批号 `lots` 和两张投诉单 `complaints`。同一前缀重跑会打开原调查，已确认的召回也会保留。

```sh
python3 scripts/prepare-demo.py --prefix "SHOW-$(date +%m%d%H%M%S)-"
```

使用普通窗口和无痕窗口分别登录 `qc` 和 `warehouse`。品控在「双批次调查」打开脚本返回的调查编号。仓管在「仓库出库」选东店，粘贴 `lots.CA03` 的完整批号，填 3 件，保留页面到第三段再提交。下表用批号末段表示本轮的相应批次。

| 谁操作 / 计划时段 | 说什么 | 操作及屏幕上应看到什么 |
| --- | --- | --- |
| 成员一 · 0–15 秒 | “东店投诉可颂，西店投诉曲奇。没有收到投诉的这批蛋糕能发吗？” | 指出两条投诉摘要中的门店、品名和批号 CR01、CK02。 |
| 成员二 · 15–60 秒 | “两批都用了这批黄油。黄油进了奶油馅，这锅馅又进了蛋糕。” | 勾选 B17，沿 B17 → F03 → CA03 点开生产单，看高亮的行号和用量。返回调查，填写核实理由，确认召回并打开对账表，指出 CA03 的 16、8、6 件。 |
| 成员三 · 60–90 秒 | “刚才填的 3 件已被冻结。换用另一锅馅的蛋糕可以发。” | 切回仓管旧页，点击「确认出库」，指出保留的 3 件和关联召回单。把同一行改为 CA04、1 件，提交后打开新出库单，展示东店实发 1 件。 |

小组排练后填写人工讲解实际用时（第 1 轮 ______ 秒，第 2 轮 ______ 秒）。

本机已用两个独立登录会话连续走完下列两轮。两轮旧页都保留了东店、原批号和 3 件；查看原始生产单后返回，仍选中先前的原料和目标批次。

| 实测尺寸与批号前缀 | 调查 / 投诉 | 旧页提交 CA03 的结果 | CA04 发 1 件 |
| --- | --- | --- | --- |
| 1366×768 · `D5-` | 调查 5，TS-10 / TS-11 | HTTP 409，关联 ZH-5 | CK-18，东店 |
| 390×844 · `BAKETRACE-2026-DEMO-` | 调查 6，TS-12 / TS-13 | HTTP 409，关联 ZH-6 | CK-19，东店 |

| 成品批次 | 本次冻结（件） | 东店核查（件） | 西店核查（件） |
| --- | ---: | ---: | ---: |
| CR01 可颂 | 20 | 18 | 12 |
| CK02 曲奇 | 20 | 25 | 35 |
| CA03 奶油蛋糕 | 16 | 8 | 6 |
| 合计 | 56 | 51 | 53 |

原料 `B17` 冻结 1700 g，半成品 `F03` 冻结 500 g。未受影响的 `CA04` 由 `B18 → F04` 生产，从 14 件发 1 件后余 13 件。门店人员可从「门店核查」填写回执。历史召回 `ZH-4` 的确认快照仍为东店应核查 51 件；其回执实收 50 件，展开可查看少 1 件的原因。

在「直接比较批号」中，`CR01` 与 `CA04` 没有共同原料，两侧都可以展开来源。`CA03` 与 `CA04` 共有 `E01`、`M01`、`W13`。同时勾选 `E01` 和 `M01` 后，`CA03` 的直接投料和经过 `F03` 的投料都可打开原单，东店的 8 件只计一次。[调查证据路径](docs/images/phase-05-investigation.png) · [召回数量对账](docs/images/phase-05-recall.png) · [旧出库页拦截](docs/images/phase-05-blocked.png)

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

后端自动化测试使用隔离的 H2 内存库，覆盖登录权限、单据幂等、事务回滚与召回并发。可执行 JAR 在 `backend/target/baketrace-0.1.0.jar`，前端静态文件在 `frontend/dist/`。

已有验收数据可继续按号回查。第二阶段的 `QA-P2-20261130-01` 对应入库单 RK-1、黄油 5000 g。第三阶段的 SC-1、SC-2 记录黄油制馅、奶油馅投入蛋糕的两次生产，CK-1 向东店发出 3 件，蛋糕仓余 7 件。[原料查询截图](docs/images/phase-03-receipt.png) · [生产单截图](docs/images/phase-03-production.png)
