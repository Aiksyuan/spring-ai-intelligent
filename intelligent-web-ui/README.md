# intelligent-web-ui

智能问答系统前端（Vue 3 + Vite + Element Plus + Pinia）。

## 开发运行

前置：后端在 `localhost:8080` 运行（见项目根 `docker-compose.yml` 与 `intelligent-server`）。

```bash
npm install
npm run dev      # http://localhost:5173，/api 代理到 :8080
```

启动后端（项目根目录）：

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
export GLM_API_KEY=<真实 key>      # 真实问答需要；不配则流式返回 error 事件（前端有兜底展示）
docker compose up -d
mvn install -pl intelligent-common,intelligent-domain,intelligent-ai-core -DskipTests
mvn -f intelligent-server/pom.xml spring-boot:run
```

## 测试

```bash
npm test         # Vitest 单测：api client / SSE 事件分发 / Pinia store（auth、conversation）
```

## 构建

```bash
npm run build    # 产物在 dist/
```

## 说明

- **鉴权**：登录后 JWT 存 localStorage，axios 拦截器注入 `Authorization` 头，401 自动跳登录。
- **流式问答**：`@microsoft/fetch-event-source` 携带 JWT Header，处理 `message`/`done`/`error` 事件；切换会话或重新发送时中止上一个流。
- **多模型**：模型下拉从 `GET /api/models` 动态获取；发送时按 `provider:model` 路由。
- **会话**：列表/新建/删除/切换，消息历史从后端加载。
- **雪花 ID**：后端把 Long 序列化为 String（避免 JS 大整数精度丢失），前端全程把 id 当字符串。

## 已知后续事项

- 真实问答需后端配置 `GLM_API_KEY` / `MINIMAX_API_KEY` 环境变量。
- 各 Provider 的 OpenAI 兼容 completions 路径可能需按厂商微调 base-url（配真实 key 后若返回 404，调整 `intelligent-server` 的 `app.ai.providers[].base-url`）。
