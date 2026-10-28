# 智练健身系统（SMARTFIT GYM）

基于 **Spring Boot 3 + Vue 3** 的智能健身房管理系统（毕业设计），覆盖"课程预约 → 支付 → 核销 → 评价"全业务闭环，并集成 RAG 智能问答、协同过滤推荐、智能排课三大智能化模块。

## 技术栈

| 层 | 技术 |
|---|---|
| 后端 | Spring Boot 3.5.5、MyBatis-Plus 3.5.7、Sa-Token 1.39（JWT Simple 模式）、MySQL 8、Apache POI、Spring AOP |
| 前端 | Vue 3.5、Vite 8、Element Plus、ECharts、Pinia、Axios |
| 智能化 | 智谱 GLM-4-Flash + Embedding-3（RAG 问答）、User-CF 协同过滤推荐、规则+负载均衡智能排课 |
| 质量 | JUnit 5（54 项集成测试）、JMeter 5.6.3 压测（四场景零超卖） |

## 环境要求

- JDK 17+
- MySQL 8.0（账号 root / 123456，可改 `smartfit_backend/src/main/resources/application.yml`）
- Node.js 18+
- **环境变量 `OPENAI_API_KEY`**：智谱开放平台 API Key（RAG 智能问答需要）。设置方式：Windows"系统属性→环境变量"新增用户变量后**重新打开终端**再启动；缺失时系统其余功能正常，仅智能问答不可用

## 快速启动

### 1. 初始化数据库

```sql
CREATE DATABASE smartfit_gym DEFAULT CHARACTER SET utf8mb4;
```

依次执行：

```
docs/sql/gym_rag_schema.sql   -- 表结构
docs/sql/gym_rag_init_data.sql -- 初始数据（账号/课程/知识库语料等）
```

### 2. 启动后端（端口 8080）

```bash
cd smartfit_backend
mvnw.cmd spring-boot:run        # Windows
./mvnw spring-boot:run          # macOS / Linux
```

或用 IDEA 直接运行 `SmartfitApplication`，或双击项目根目录 `启动系统.bat` 一键起前后端。

### 3. 启动前端（端口 5173）

```bash
cd smartfit_frontend
npm install
npm run dev
```

浏览器访问 **http://localhost:5173**（接口经 Vite 代理转发到 8080）。

## 演示账号（密码均为 `123456`）

| 角色 | 用户名 | 说明 |
|---|---|---|
| 管理员 | `admin` | 数据统计 / 用户管理 / 资源管理 / 智能排课 / 知识库 / 操作日志 |
| 教练 | `coach_wang` | 排班 / 排课邀请 / 核销 / 学员评价 |
| 会员 | `member_li` | 预约课程场地 / VIP / 智能问答 / 我的评价 |

另有 12 位教练（某某某教练）、50+ 会员（真实姓名）演示数据，全部可登录。

## 核心功能

- **预约闭环**：按时段+场地号预约、三层并发防护（应用校验→乐观锁→唯一索引）、候补提醒、取消/爽约判定、包场免审核
- **支付**：余额优先 + 支付宝沙箱双通道（当面付二维码 / 电脑网站支付）
- **核销与评价**：签到码核销、到场/未到名单、一单一评、教练 10 分制均分自动维护（≥8 自动金牌）
- **智能排课**：一键生成未来 7 天团课草案，按"专长匹配 > 周负载 > 评分"推荐教练，含周/日配额防垄断，邀请接受/拒绝/超时顺延
- **RAG 问答**：知识库检索 + 引用溯源 + 拒答兜底 + AI 健身计划 + 管理员实时运营数据问答
- **猜你喜欢**：基于历史预约的 User-Based 协同过滤（冷启动回退热度榜）
- **运营管理**：Excel 用户导入导出、预约流水导出、AOP 操作日志、信用分体系、VIP 时长制

## 目录结构

```
├─ smartfit_backend/   # Spring Boot 后端
├─ smartfit_frontend/  # Vue3 前端
├─ docs/               # 设计文档 / ER图 / 压测报告 / SQL
├─ jmeter_plans/       # JMeter 压测脚本（gen.py 生成）
└─ 启动系统.bat         # Windows 一键启动
```

## 更多文档

- 系统功能设计：`docs/01-系统功能设计汇总.md`
- 数据库 ER 图：`docs/02-数据库ER图说明.md`、`docs/er-diagram.html`
- 压测报告：`docs/压测报告.md`
