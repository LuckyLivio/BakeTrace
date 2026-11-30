# BakeTrace

连锁烘焙食品批次追溯与召回系统。根据实际投料记录追踪原料、半成品与成品流向，支持跨门店召回。

第二阶段可在浏览器登记原料入库单，按批号查回 MySQL 中的仓余与单号。[第一阶段设计稿](docs/phase-01-design.md) · [第二阶段实机截图](docs/images/phase-02-receipt.png)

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

Compose 创建 `baketrace` 库、应用账号及持久卷，只监听 `127.0.0.1:13306`。以后可用 `docker compose restart mysql` 重启并保留数据。使用已有 MySQL 8 时，先创建 UTF-8 数据库并授予应用账号该库的建表、修改表和读写权限，再按实际连接填写 `DB_URL`、`DB_USER`、`DB_PASSWORD`，跳过 Compose 命令。Spring Boot 首次连接时由 Flyway 建立四张业务表，预置黄油品种与库存守卫行。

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

打开[本机原料入库页面](http://127.0.0.1:5173/)，选择黄油，填写新批号、入库量、进货凭证号并提交。页面会显示入库单号，可在查询区输入完整批号查回。Vite 将 `/api` 转到 `127.0.0.1:8080`。若调整后端的 `SERVER_PORT`，启动 Vite 前将 `BAKETRACE_API_TARGET` 指向相应地址。

## 测试与生产构建

以下命令从仓库根目录运行。

```sh
mvn -f backend/pom.xml test
(cd frontend && npm ci && npm run build)
```

后端自动化测试使用独立的 H2 内存库，覆盖并发重试、原料类别、数量校验和事务回滚。前端产物位于 `frontend/dist/`。实际业务使用 MySQL InnoDB，入库数量采用定点值。相同请求号与相同内容重试时返回原单。重复批号与请求号冲突各有独立的业务错误码。用后端账号执行以下 SQL 可核对页面结果。

```sql
SELECT VERSION(), DATABASE();
SELECT i.name, l.lot_no, l.on_hand, i.unit, r.receipt_no, r.source_ref
FROM lot AS l
JOIN item AS i ON i.id = l.item_id
JOIN receipt AS r ON r.lot_id = l.id
WHERE l.lot_no = '替换为页面上的批号';
```
