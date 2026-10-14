# 技术选型（Spring Boot 路线）

> 核心原则：业务系统用最顺手的成熟栈；RAG 是唯一需要慎重选型的模块，全部用成熟组件，不训练模型。

## 一、总体架构

```
┌────────────────────────────────────────────────────┐
│  前端：Vue 3 + Element Plus + ECharts + Axios       │
└────────────────────┬───────────────────────────────┘
                     │ REST / JSON
┌────────────────────▼───────────────────────────────┐
│  Spring Boot 3.x (Java 17)                         │
│  ├─ Sa-Token / Spring Security + JWT  认证授权      │
│  ├─ MyBatis-Plus                      数据访问       │
│  ├─ Spring AI                         RAG 模块      │
│  ├─ Spring Task (@Scheduled)          超时/提醒/递补 │
│  ├─ Hibernate Validator               参数校验      │
│  ├─ AOP 操作日志 + 全局异常处理器                    │
│  └─ alipay-sdk-java                   沙箱充值      │
├────────────────┬────────────────┬──────────────────┤
│ MySQL 8        │ 向量库          │ 大模型/Embedding  │
│ (业务数据)      │ (RAG检索)      │ API              │
└────────────────┴────────────────┴──────────────────┘
```

## 二、业务系统栈（无争议部分）

| 层 | 选型 | 说明 |
|---|---|---|
| 框架 | Spring Boot 3.2+ / Java 17 | JDK 17 是 Spring Boot 3 门槛，Lombok 配合 |
| ORM | MyBatis-Plus | 国内毕设主流；`@Version` 乐观锁插件直接支撑名额扣减 |
| 数据库 | MySQL 8.0 | 核心业务库，ER 图即其逻辑模型 |
| 认证授权 | **Sa-Token**（推荐）或 Spring Security + jjwt | Sa-Token 注解式 RBAC（`@SaCheckRole`）上手快，适合答辩讲清；Security 更"正统"但配置繁琐，二选一 |
| 参数校验 | Hibernate Validator (JSR-380) | `@Valid` + 统一异常处理 |
| 接口文档 | SpringDoc OpenAPI + knife4j | 演示和自测利器 |
| 定时任务 | Spring Task `@Scheduled` | 支付超时、爽约判定、课前提醒、候补递补；单机够用，不必上 xxl-job |
| 日志 | AOP `@Log` 注解切面 → operation_log；slf4j + logback 文件日志 | 题目考核点 |
| 支付 | alipay-sdk-java（沙箱） | 仅充值动作；异步回调 + 主动查单双保险 |
| 缓存(可选) | Redis | 问答次数限额计数；不引也行，用表计数 |
| 测试 | JUnit 5 + MockMvc / TestRestTemplate + H2 或 Testcontainers | 接口测试 + 异常流程测试，题目硬性要求 |

## 三、RAG 模块选型（关键决策）

### 路线：Spring AI（纯 Java 单服务，推荐）

Spring AI 1.x 已 GA，提供 `EmbeddingModel` / `ChatClient` / `VectorStore` 三大抽象与 RAG Advisor（`QuestionAnswerAdvisor`），与 Spring Boot 无缝集成，毕设工作量最小、答辩叙事完整（"全栈 Spring 生态"）。

备选：**LangChain4j**（功能同样齐全，社区活跃，二选一）；**Python FastAPI 微服务**（仅当 Spring AI 踩坑时的保底方案，Java 通过 HTTP 调用）。

### 向量库

| 选项 | 评价 | 建议 |
|---|---|---|
| **PGVector** | PostgreSQL + pgvector 扩展，一个库同时搞定元数据与向量；SQL 即检索 | ★ 推荐：运维最简，论文好写 |
| Chroma | 轻量，Spring AI 有现成 starter | 备选 |
| Milvus | 工业级，论文听着高级 | 需 Docker 单独部署，毕设偏重 |
| Redis Stack | 若已引入 Redis 可顺带 | 向量功能一般 |

> 简化方案：**全 PostgreSQL**（业务表 + pgvector 一个库）也很合理——如果不在意"毕设必须 MySQL"的惯性，这是运维成本最低的形态。

### 大模型 / Embedding API（OpenAI 兼容接口均可接）

| 提供方 | 对话模型 | Embedding | 特点 |
|---|---|---|---|
| 智谱 GLM | glm-4-flash（**免费**） | embedding-3 | 答辩零成本，注册即用 |
| 阿里 DashScope | qwen-plus / qwen-turbo | text-embedding-v3 | Spring AI Alibaba 生态成熟 |
| Ollama 本地 | qwen2.5:7b | bge-m3 | **完全离线**，答辩断网兜底 |

> 推荐组合：**在线 API（智谱/DashScope）为主 + Ollama 配置留作降级**，`application.yml` 里切换。Embedding 模型版本必须写进 kb_chunk.embedding_model，换模型可识别需重建向量。

### RAG 关键实现点（对应题目要求）

1. **切分**：按 300–500 token 滑窗 + 10% 重叠（Spring AI `TokenTextSplitter`）；
2. **检索**：top-k=5，相似度阈值过滤（如 score < 0.75 不得作为依据）；
3. **引用溯源**：prompt 强制要求回答标注来源块编号，后端把命中 chunk（doc 标题+块号+得分）随答案一起返回，前端展示"引用来源"区；
4. **拒答机制**：召回最高分低于阈值 → 不调大模型，直接返回固定话术（"知识库中暂无依据…"），qa_log.is_refused=1；
5. **一致性测试**：准备 10–15 个代表性问题（含 2–3 个知识库外问题），跑批量测试脚本，结果落 qa_log，截图进论文。

## 四、前端（简述）

Vue 3 + Vite + Element Plus + ECharts + Axios + Pinia。会员端与管理端可同一工程按角色路由区分。课表日历用 Element Plus 或自绘周视图。

## 五、风险提示

| 风险 | 对策 |
|---|---|
| Spring AI 版本迭代快，API 变动 | 锁定版本号；RAG 代码收敛在独立 package，必要时整体替换为 LangChain4j |
| 沙箱回调需公网 | 内网穿透（natapp/cpolar）+ 主动查单兜底；演示录屏备份 |
| 大模型 API 演示现场不稳 | Ollama 本地降级 + 预生成演示对话录屏 |
| 并发冲突演示偶发性 | 用 JMeter/并发测试脚本构造，保证答辩可复现 |
