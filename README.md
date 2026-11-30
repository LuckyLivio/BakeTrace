# BakeTrace

连锁烘焙食品批次追溯与召回系统。根据实际投料记录追踪原料、半成品与成品流向，支持跨门店召回。

第三阶段已接通原料入库、生产投料和成品出库。生产单可把原料制成半成品，再把半成品投入成品。按批号可查仓余、单位和来源单据。[业务设计](docs/phase-01-design.md) · [原料查询截图](docs/images/phase-03-receipt.png) · [生产单截图](docs/images/phase-03-production.png)

## 本地启动

准备 JDK 17（本机也已用 JDK 24 验证）、Maven 3.9、Node.js 22.12 或更高版本及 npm。以下命令使用两个终端。数据库可选择 Docker Compose 或已有的 MySQL 8 实例。

**1. 取得源码，准备数据库。**

```sh
git clone https://github.com/LuckyLivio/BakeTrace.git
cd BakeTrace
cp .env.example .env
```

首次使用时，在本机 `.env` 中为 `DB_PASSWORD` 和 `MYSQL_ROOT_PASSWORD` 分别填写随机值，可用 `openssl rand -hex 24` 生成。之后启动时直接复用这份配置。Docker 会从仓库根目录的这份配置读取初始化参数。

```sh
docker compose up -d --wait
```

Compose 创建 `baketrace` 库、应用账号及持久卷，只监听 `127.0.0.1:13306`。以后可用 `docker compose restart mysql` 重启并保留数据。使用已有 MySQL 8 时，先创建 UTF-8 数据库并授予应用账号该库的建表、修改表和读写权限，再按实际连接填写 `DB_URL`、`DB_USER`、`DB_PASSWORD`，跳过 Compose 命令。Spring Boot 启动时由 Flyway 执行尚未应用的迁移。第二阶段的数据库直接升级到 V2，会保留已有入库单，再增加生产、出库相关的表以及所需品种、门店。

本次验收的 Mac 使用独立的 MySQL 8.4.13，与上面的 Compose 方案共用端口和应用配置。在这台机器上再次启动时，从仓库根目录执行以下命令即可复用现有数据。实例已运行时可直接进入第 2 步。

```sh
.local/mysql84/server/bin/mysqld --defaults-file="$PWD/.local/mysql84/my.cnf" --daemonize
```

**2. 在仓库根目录启动 Java 后端。**

```sh
. ./.env
export DB_URL DB_USER DB_PASSWORD
mvn -f backend/pom.xml spring-boot:run
```

运行前用 `mvn -version` 核对实际 JDK。macOS 上如需指定本次实测的 JDK，可先执行 `export JAVA_HOME=$(/usr/libexec/java_home -v 24)` 和 `export PATH="$JAVA_HOME/bin:$PATH"`。编译目标由 Maven 固定为 Java 17。

**3. 在第二个终端启动页面。**

```sh
cd BakeTrace/frontend          # 从克隆仓库的上级目录执行
npm ci
npm run dev
```

打开[本机工作台](http://127.0.0.1:5173/)。先在「原料入库」登记原料，再到「生产投料」选择产出品种和新批号，逐行登记实投。在「仓库出库」选择门店，按成品批号填写件数。提交成功后可打开单据。按完整批号查询，可从原料打开入库单，从半成品、成品打开生产单。

Vite 将 `/api` 转到 `127.0.0.1:8080`。若调整后端的 `SERVER_PORT`，启动 Vite 前将 `BAKETRACE_API_TARGET` 指向相应地址。

## 测试与生产构建

以下命令从仓库根目录运行。

```sh
mvn -f backend/pom.xml test
(cd frontend && npm ci && npm run build)
```

后端自动化测试使用独立的 H2 内存库。前端产物位于 `frontend/dist/`。日常运行使用 MySQL InnoDB。每张单据在一个事务内锁住同一条库存守卫记录。同批号多行先合计校验和扣仓，明细仍按原顺序保存。相同请求号与相同内容重试时返回原单。克数允许最多三位小数，成品产出及出库数量使用整数件。

**在真实 MySQL 上复核最后一件库存。** 启动数据库和后端后，从仓库根目录执行以下命令。脚本要求 Python 3.9+ 和 MySQL 命令行客户端。它会经 API 新建带随机后缀的 `QA-P3-RACE-` 批次，投料生产一件蛋糕。两个独立请求同时出库，脚本在 MySQL 中观察两方均已请求守卫锁才放行，再核对一张出库单、一行明细、实发一件及零仓余。单据保存在本机业务库，便于按脚本输出的批号复查。

```sh
. ./.env
export DB_URL DB_USER DB_PASSWORD
python3 scripts/verify-stock-race.py
```

当 MySQL 客户端不在 PATH 时，可先设置 `MYSQL_BIN` 为客户端可执行文件的路径。业务库中可使用以下 SQL 核对页面显示的来源与库存。

```sql
SELECT VERSION(), DATABASE();
SELECT i.name, i.category, l.lot_no, l.on_hand, i.unit,
       COALESCE(r.receipt_no, p.document_no) AS source_no
FROM lot AS l
JOIN item AS i ON i.id = l.item_id
LEFT JOIN receipt AS r ON r.lot_id = l.id
LEFT JOIN production AS p ON p.output_lot_id = l.id
WHERE l.lot_no = '替换为页面上的批号';
```

### 本机第三阶段验收记录

以下编号来自本机浏览器实际过账并经 MySQL 核对的记录。新克隆的空库可使用自己的批号走同一流程。

| 单据 | 实际业务 | 过账后仓余 |
| --- | --- | --- |
| RK-2、RK-3、RK-4 | 分别入库黄油 QA-P3-BUTTER 1000 g、淡奶油 QA-P3-CREAM 800 g、预拌粉 QA-P3-MIX 600 g | 1000 g、800 g、600 g |
| SC-1 | 黄油分两行领用 250 g、150 g，另领淡奶油 600 g，制成 QA-P3-FILL 奶油馅 1000 g | 黄油 600 g，淡奶油 200 g，馅 1000 g |
| SC-2 | 领馅 750 g、预拌粉 500 g，产出 QA-P3-CAKE 奶油蛋糕 10 件 | 馅 250 g，预拌粉 100 g，蛋糕 10 件 |
| CK-1 | 向东店发出 QA-P3-CAKE 3 件 | 蛋糕 7 件，同请求号重试仍为 7 件 |

在 SC-1 前试领同批黄油 600 g 和 500 g，在 CK-1 前试发同批蛋糕 6 件和 5 件，均被整单拒绝。独立竞争批 QA-P3-RACE-27843183-CAKE 的两笔出库中，仅 CK-2 成功，实发 1 件，仓余 0 件。旧批 QA-P2-20261130-01 仍可查回 RK-1 和黄油 5000 g。
