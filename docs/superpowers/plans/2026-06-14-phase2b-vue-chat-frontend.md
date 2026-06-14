# 阶段 2b：Vue 聊天前端 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 实现 Vue 3 独立前端：登录/注册、聊天主界面（会话列表、模型切换、SSE 流式渲染、markdown）、会话管理。核心逻辑（API 客户端、SSE 事件分发、Pinia store）用 Vitest 单测覆盖，UI 手动验收。前端通过 Vite dev proxy 对接已合入 main 的后端。

**Architecture:** `intelligent-web-ui` 独立 npm 工程（不进 Maven 构建）。Vue 3 + Vite + Element Plus + Pinia + Vue Router。axios 封装统一 Result 解包与 JWT 注入；SSE 用 `@microsoft/fetch-event-source`（支持自定义 Header，原生 EventSource 不支持）。状态用 Pinia（auth、conversation 两个 store）。

**Tech Stack:** Node ≥18（本机 v25）、Vue 3.5、Vite 6、Vitest 2、Element Plus 2.8+、Pinia 2.2、Vue Router 4.4、axios 1.7、@microsoft/fetch-event-source 2.0.1、markdown-it 14 + highlight.js 11。包管理用 npm。

**关键设计决策：**
1. **先做后端 API 的 JS 安全化（Task 1）**：雪花 ID 是 64 位 Long（约 2e18），超过 JS `Number.MAX_SAFE_INTEGER`（约 9e15），浏览器 `JSON.parse` 丢精度导致 ID 错乱。解法：后端全局把 `Long`/`long` 序列化为 String（Jackson 定制），并把 ChatService 的 done 事件 messageId 改为字符串。前端全程把 id 当字符串。
2. **前端测试**：Vitest 单测 api client / SSE 事件分发 / Pinia store；UI 组件手动验收（已与用户确认）。
3. **前后端集成**：开发期 Vite proxy `/api` → `http://localhost:8080`；不打包进 server static（保持独立工程，符合 spec）。
4. **SSE 鉴权**：`@microsoft/fetch-event-source` 携带 `Authorization: Bearer <token>` Header。

**前置条件：** 阶段 2a 已合入 main。手动验收需后端在 `localhost:8080` 运行（`docker compose up -d` + server `spring-boot:run`；配 `GLM_API_KEY` 才能真实问答，无 key 时流式走 error 事件，前端错误处理仍可验收）。

**对应 spec：** 第 10 节阶段 2 前端部分、第 7 节接口、5.1 流式与会话管理。

**后端真实接口契约（来自已合入的 2a 代码）：**
- `Result<T>`：`{code:int,message:string,data:T}`，成功 `code=0`；未鉴权 HTTP 401 + `{code:40100,...}`。
- `POST /api/auth/register` `{username,password,nickname?}` → `Result<Void>`
- `POST /api/auth/login` `{username,password}` → `Result<{token,user:{id,username,nickname}}>`
- `GET /api/auth/me` → `Result<{id,username,nickname}>`
- `GET /api/models` → `Result<[{provider,model,vision,tools}]>`
- `GET /api/conversations` → `Result<[{id,title,modelProvider,modelName,updatedTime}]>`
- `POST /api/conversations` `{title?,provider,model}` → `Result<{id,title,modelProvider,modelName,updatedTime}>`
- `PUT /api/conversations/{id}` `{title}` → `Result<Void>`
- `DELETE /api/conversations/{id}` → `Result<Void>`
- `GET /api/conversations/{id}/messages` → `Result<[{id,role,content,mediaUrl,interrupted,createdTime}]>`
- `POST /api/chat/stream` `{conversationId,content,provider,model}` + `Authorization` → SSE 事件 `message`(增量文本)/`done`(JSON `{messageId,usage}`)/`error`(可读字符串)。

---

## 文件结构总览

```
spring-ai-intelligent/
├── intelligent-server/...                 # Task 1：Jackson 配置 + ChatService done + 测试更新
└── intelligent-web-ui/                    # 新增独立 npm 工程
    ├── package.json
    ├── vite.config.js                     # proxy /api -> :8080；Vitest test 配置
    ├── index.html
    ├── .gitignore
    ├── src/
    │   ├── main.js
    │   ├── App.vue
    │   ├── router/index.js                # 路由 + 鉴权守卫
    │   ├── api/{client,auth,model,conversation,chat}.js
    │   ├── utils/sse.js                     # SSE 事件分发（纯函数，可测）
    │   ├── stores/{auth,conversation}.js
    │   ├── views/{LoginView,ChatView}.vue
    │   └── components/{ConversationList,ModelSelector,MessageList,MessageInput}.vue
    └── test/{client,sse,auth-store,conversation-store}.test.js
```

---

### Task 1: 后端 API JS 安全化（Long→String 序列化）

**Files:**
- Create: `intelligent-server/src/main/java/com/intelligent/server/config/JacksonConfig.java`
- Modify: `intelligent-ai-core/src/main/java/com/intelligent/ai/chat/ChatService.java`
- Modify: `intelligent-server/src/test/java/com/intelligent/server/controller/ConversationControllerTest.java`
- Modify: `intelligent-server/src/test/java/com/intelligent/server/controller/ChatFlowTest.java`

- [ ] **Step 1: Jackson 把 Long 序列化为 String**

`JacksonConfig.java`：

```java
package com.intelligent.server.config;

import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 雪花 ID 为 64 位 Long，超过 JS Number.MAX_SAFE_INTEGER（2^53-1），浏览器 JSON.parse 丢精度。
 * 全局把 Long/long 序列化为 String，使 API 对 JS 客户端安全。
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer longToStringCustomizer() {
        return builder -> {
            SimpleModule module = new SimpleModule();
            module.addSerializer(Long.class, ToStringSerializer.instance);
            module.addSerializer(Long.TYPE, ToStringSerializer.instance);
            builder.modules(module);
        };
    }
}
```

注：仅影响响应序列化（Long 字段输出为 JSON 字符串）。`@RequestBody` 反序列化不受影响（请求里裸数字仍能解析为 Long）。token 计数是 int/Integer，不受影响。

- [ ] **Step 2: ChatService done 事件 messageId 改字符串**

`ChatService.java` 的 `doneJson` 方法，把
```java
        return "{\"messageId\":" + messageId + ",\"usage\":" + (usage == null ? "null" : usage) + "}";
```
改为
```java
        return "{\"messageId\":\"" + messageId + "\",\"usage\":" + (usage == null ? "null" : usage) + "}";
```

- [ ] **Step 3: 更新受影响的后端测试**

`ConversationControllerTest.java`：所有 `Number id = JsonPath.read(created, "$.data.id");` 改为 `String id = JsonPath.read(created, "$.data.id");`（jsonPath 读取的 id 现在是字符串）。URL 拼接 `"/api/conversations/" + id` 不变。其它 `jsonPath("$.data[0].id")` 类断言若存在按字符串处理。注意 `jsonPath("$.data.length()").value(0)` 这类不涉 id 的断言不动。

`ChatFlowTest.java`：`Number convId = JsonPath.read(created, "$.data.id");` 改为 `String convId = JsonPath.read(created, "$.data.id");`。SSE 请求体 `"{\"conversationId\":" + convId + ",\"content\":...}"` 不变（convId 是字符串 "2065..."，拼进 JSON 即裸数字，被后端解析为 Long 正确）。

- [ ] **Step 4: 全量后端测试**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn clean test`
Expected: 42 全绿。失败则按 Step 3 修正 id 读取类型（改测试读取方式，不改断言行为语义）。

- [ ] **Step 5: 启动验证 id 为字符串**

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
docker compose up -d
mvn install -pl intelligent-common,intelligent-domain,intelligent-ai-core -DskipTests -q
mvn -f intelligent-server/pom.xml spring-boot:run > /tmp/p2b.log 2>&1 &
for i in $(seq 1 40); do grep -q "Tomcat started on port" /tmp/p2b.log && break; sleep 2; done
curl -s -X POST http://localhost:8080/api/auth/register -H 'Content-Type: application/json' -d '{"username":"demo2b","password":"demo123456"}' >/dev/null
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login -H 'Content-Type: application/json' -d '{"username":"demo2b","password":"demo123456"}' | python3 -c 'import sys,json;print(json.load(sys.stdin)["data"]["token"])')
curl -s -X POST http://localhost:8080/api/conversations -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"provider":"glm","model":"glm-5.1"}'
lsof -ti:8080 | xargs kill -9 2>/dev/null
```
Expected: 返回的 `"id"` 是带引号字符串（如 `"id":"2065..."`）。确认后 8080 已释放。

- [ ] **Step 6: Commit**

```bash
git add intelligent-server intelligent-ai-core
git commit -m "feat: API 把 Long 序列化为 String 适配 JS 前端

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 2: Vue 工程脚手架

**Files:** 新建 `intelligent-web-ui/` 下：`package.json`、`vite.config.js`、`index.html`、`.gitignore`、`src/main.js`、`src/App.vue`、`src/router/index.js`、`src/stores/.gitkeep`（占位）。

- [ ] **Step 1: package.json**

`intelligent-web-ui/package.json`：

```json
{
  "name": "intelligent-web-ui",
  "version": "1.0.0",
  "private": true,
  "type": "module",
  "scripts": {
    "dev": "vite",
    "build": "vite build",
    "preview": "vite preview",
    "test": "vitest run"
  },
  "dependencies": {
    "@microsoft/fetch-event-source": "^2.0.1",
    "axios": "^1.7.0",
    "element-plus": "^2.8.0",
    "highlight.js": "^11.10.0",
    "markdown-it": "^14.1.0",
    "pinia": "^2.2.0",
    "vue": "^3.5.0",
    "vue-router": "^4.4.0"
  },
  "devDependencies": {
    "@vitejs/plugin-vue": "^5.1.0",
    "happy-dom": "^15.0.0",
    "vite": "^6.0.0",
    "vitest": "^2.1.0"
  }
}
```

注：版本若与本机 Node 25 不兼容（npm install 报错），用 `npm install <pkg>@latest` 取兼容版并记录。

- [ ] **Step 2: vite.config.js（含 proxy 与 Vitest）**

```javascript
import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'happy-dom',
    globals: true,
  },
});
```

- [ ] **Step 3: index.html**

```html
<!DOCTYPE html>
<html lang="zh-CN">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
    <title>智能问答</title>
  </head>
  <body>
    <div id="app"></div>
    <script type="module" src="/src/main.js"></script>
  </body>
</html>
```

- [ ] **Step 4: .gitignore**

```
node_modules
dist
*.local
.DS_Store
```

- [ ] **Step 5: main.js**

```javascript
import { createApp } from 'vue';
import { createPinia } from 'pinia';
import ElementPlus from 'element-plus';
import 'element-plus/dist/index.css';
import App from './App.vue';
import router from './router';

const app = createApp(App);
app.use(createPinia());
app.use(router);
app.use(ElementPlus);
app.mount('#app');
```

- [ ] **Step 6: App.vue**

```vue
<template>
  <router-view />
</template>
```

- [ ] **Step 7: router/index.js（守卫在 Task 5 完善，先放占位路由）**

```javascript
import { createRouter, createWebHistory } from 'vue-router';

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/chat' },
    { path: '/login', name: 'login', component: () => import('../views/LoginView.vue') },
    { path: '/chat', name: 'chat', component: () => import('../views/ChatView.vue') },
  ],
});

export default router;
```

注：LoginView/ChatView 在后续任务创建。为让 `npm run build` 在本任务先过，可临时创建两个最小占位 `.vue`（仅 `<template><div/></template>`），后续任务替换。或本任务暂不跑 build，只跑 `npm install` 验证依赖装上，build 留到视图就绪。建议：创建最小占位 LoginView.vue / ChatView.vue（`<template><div>占位</div></template>`）。

- [ ] **Step 8: 验证依赖安装**

Run（在 intelligent-web-ui 目录）:
```bash
cd intelligent-web-ui && npm install
```
Expected: 安装成功，生成 node_modules + package-lock.json。若某依赖版本与 Node 25 冲突，调整版本重装并记录。

- [ ] **Step 9: Commit**

```bash
git add intelligent-web-ui/package.json intelligent-web-ui/package-lock.json intelligent-web-ui/vite.config.js intelligent-web-ui/index.html intelligent-web-ui/.gitignore intelligent-web-ui/src
git commit -m "feat: Vue 工程脚手架

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 3: API 客户端（axios + 拦截器，TDD）

**Files:**
- Create: `intelligent-web-ui/src/api/client.js`
- Test: `intelligent-web-ui/test/client.test.js`

设计：导出一个 axios 实例与一个 `request` 包装。请求拦截器从 localStorage 读 token 注入 `Authorization`。响应拦截器：HTTP 200 时解包 `Result`，`code===0` 返回 `data`，否则 `throw new Error(message)`；HTTP 401 时清 token 并跳登录（跳转用一个可注入的回调，便于测试）。

- [ ] **Step 1: 写失败测试**

`test/client.test.js`：

```javascript
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { unwrapResult, buildAuthHeader, handleUnauthorized } from '../src/api/client.js';

describe('api client helpers', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('buildAuthHeader returns Bearer header when token present', () => {
    localStorage.setItem('token', 'abc123');
    expect(buildAuthHeader()).toEqual({ Authorization: 'Bearer abc123' });
  });

  it('buildAuthHeader returns empty object when no token', () => {
    expect(buildAuthHeader()).toEqual({});
  });

  it('unwrapResult returns data when code is 0', () => {
    expect(unwrapResult({ code: 0, message: '成功', data: { id: '1' } })).toEqual({ id: '1' });
  });

  it('unwrapResult throws with message when code is non-zero', () => {
    expect(() => unwrapResult({ code: 40001, message: '用户名已存在', data: null }))
      .toThrowError('用户名已存在');
  });

  it('handleUnauthorized clears token and invokes redirect callback', () => {
    localStorage.setItem('token', 'abc');
    const redirect = vi.fn();
    handleUnauthorized(redirect);
    expect(localStorage.getItem('token')).toBeNull();
    expect(redirect).toHaveBeenCalledOnce();
  });
});
```

- [ ] **Step 2: 运行确认失败**

Run: `cd intelligent-web-ui && npx vitest run test/client.test.js`
Expected: FAIL（client.js 不存在/未导出这些函数）。

- [ ] **Step 3: 实现 client.js**

```javascript
import axios from 'axios';

const TOKEN_KEY = 'token';

export function buildAuthHeader() {
  const token = localStorage.getItem(TOKEN_KEY);
  return token ? { Authorization: `Bearer ${token}` } : {};
}

export function unwrapResult(result) {
  if (result.code === 0) {
    return result.data;
  }
  throw new Error(result.message || '请求失败');
}

export function handleUnauthorized(redirect) {
  localStorage.removeItem(TOKEN_KEY);
  if (typeof redirect === 'function') {
    redirect();
  }
}

// 跳转回调由 main/router 注入，避免 client.js 直接依赖 router（便于测试）
let unauthorizedRedirect = () => {
  window.location.href = '/login';
};

export function setUnauthorizedRedirect(fn) {
  unauthorizedRedirect = fn;
}

const instance = axios.create({ baseURL: '/api', timeout: 30000 });

instance.interceptors.request.use((config) => {
  config.headers = { ...config.headers, ...buildAuthHeader() };
  return config;
});

instance.interceptors.response.use(
  (response) => unwrapResult(response.data),
  (error) => {
    if (error.response && error.response.status === 401) {
      handleUnauthorized(unauthorizedRedirect);
    }
    const msg = error.response?.data?.message || error.message || '网络错误';
    return Promise.reject(new Error(msg));
  },
);

export default instance;
```

- [ ] **Step 4: 运行测试通过**

Run: `cd intelligent-web-ui && npx vitest run test/client.test.js`
Expected: 5 passed。

- [ ] **Step 5: Commit**

```bash
git add intelligent-web-ui/src/api/client.js intelligent-web-ui/test/client.test.js
git commit -m "feat: API 客户端 axios 封装与拦截器

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 4: auth store + auth api（TDD）

**Files:**
- Create: `intelligent-web-ui/src/api/auth.js`
- Create: `intelligent-web-ui/src/stores/auth.js`
- Test: `intelligent-web-ui/test/auth-store.test.js`

设计：`api/auth.js` 导出 `login/register/me`（用 client 实例）。`stores/auth.js`（Pinia）持有 `token`、`user`，action `login(username,password)` 调用 api 存 token 到 localStorage 与 state，`logout()` 清除，getter `isAuthenticated`。测试用 mock 的 auth api（vi.mock）验证 store 行为。

- [ ] **Step 1: 写失败测试**

`test/auth-store.test.js`：

```javascript
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { setActivePinia, createPinia } from 'pinia';

vi.mock('../src/api/auth.js', () => ({
  login: vi.fn(),
  register: vi.fn(),
  me: vi.fn(),
}));

import * as authApi from '../src/api/auth.js';
import { useAuthStore } from '../src/stores/auth.js';

describe('auth store', () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    localStorage.clear();
    vi.clearAllMocks();
  });

  it('login stores token and user', async () => {
    authApi.login.mockResolvedValue({ token: 'tok', user: { id: '1', username: 'alice', nickname: 'Alice' } });
    const store = useAuthStore();
    await store.login('alice', 'password123');
    expect(store.token).toBe('tok');
    expect(store.user.username).toBe('alice');
    expect(localStorage.getItem('token')).toBe('tok');
    expect(store.isAuthenticated).toBe(true);
  });

  it('logout clears token and user', async () => {
    const store = useAuthStore();
    store.token = 'tok';
    store.user = { id: '1', username: 'alice' };
    localStorage.setItem('token', 'tok');
    store.logout();
    expect(store.token).toBe('');
    expect(store.user).toBeNull();
    expect(localStorage.getItem('token')).toBeNull();
    expect(store.isAuthenticated).toBe(false);
  });

  it('initializes token from localStorage', () => {
    localStorage.setItem('token', 'persisted');
    const store = useAuthStore();
    expect(store.token).toBe('persisted');
    expect(store.isAuthenticated).toBe(true);
  });
});
```

- [ ] **Step 2: 运行确认失败**

Run: `cd intelligent-web-ui && npx vitest run test/auth-store.test.js`
Expected: FAIL。

- [ ] **Step 3: 实现 api/auth.js**

```javascript
import client from './client.js';

export function login(username, password) {
  return client.post('/auth/login', { username, password });
}

export function register(username, password, nickname) {
  return client.post('/auth/register', { username, password, nickname });
}

export function me() {
  return client.get('/auth/me');
}
```

- [ ] **Step 4: 实现 stores/auth.js**

```javascript
import { defineStore } from 'pinia';
import * as authApi from '../api/auth.js';

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem('token') || '',
    user: null,
  }),
  getters: {
    isAuthenticated: (state) => !!state.token,
  },
  actions: {
    async login(username, password) {
      const data = await authApi.login(username, password);
      this.token = data.token;
      this.user = data.user;
      localStorage.setItem('token', data.token);
    },
    async register(username, password, nickname) {
      await authApi.register(username, password, nickname);
    },
    logout() {
      this.token = '';
      this.user = null;
      localStorage.removeItem('token');
    },
  },
});
```

- [ ] **Step 5: 运行测试通过**

Run: `cd intelligent-web-ui && npx vitest run test/auth-store.test.js`
Expected: 3 passed。

- [ ] **Step 6: Commit**

```bash
git add intelligent-web-ui/src/api/auth.js intelligent-web-ui/src/stores/auth.js intelligent-web-ui/test/auth-store.test.js
git commit -m "feat: auth store 与登录注册 API

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 5: 登录页 + 路由守卫（手动验收）

**Files:**
- Create: `intelligent-web-ui/src/views/LoginView.vue`（替换占位）
- Modify: `intelligent-web-ui/src/router/index.js`（加守卫）
- Modify: `intelligent-web-ui/src/main.js`（注入 unauthorized 跳转）

- [ ] **Step 1: LoginView.vue**

```vue
<template>
  <div class="login-wrap">
    <el-card class="login-card">
      <h2>{{ isRegister ? '注册' : '登录' }}</h2>
      <el-form @submit.prevent="submit">
        <el-form-item>
          <el-input v-model="username" placeholder="用户名" />
        </el-form-item>
        <el-form-item v-if="isRegister">
          <el-input v-model="nickname" placeholder="昵称（可选）" />
        </el-form-item>
        <el-form-item>
          <el-input v-model="password" type="password" placeholder="密码" show-password />
        </el-form-item>
        <el-button type="primary" :loading="loading" @click="submit" style="width: 100%">
          {{ isRegister ? '注册并登录' : '登录' }}
        </el-button>
        <el-button link @click="isRegister = !isRegister" style="margin-top: 8px">
          {{ isRegister ? '已有账号？去登录' : '没有账号？去注册' }}
        </el-button>
      </el-form>
    </el-card>
  </div>
</template>

<script setup>
import { ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { useAuthStore } from '../stores/auth.js';

const router = useRouter();
const auth = useAuthStore();
const isRegister = ref(false);
const username = ref('');
const password = ref('');
const nickname = ref('');
const loading = ref(false);

async function submit() {
  if (!username.value || !password.value) {
    ElMessage.warning('请输入用户名和密码');
    return;
  }
  loading.value = true;
  try {
    if (isRegister.value) {
      await auth.register(username.value, password.value, nickname.value);
    }
    await auth.login(username.value, password.value);
    router.push('/chat');
  } catch (e) {
    ElMessage.error(e.message);
  } finally {
    loading.value = false;
  }
}
</script>

<style scoped>
.login-wrap { display: flex; justify-content: center; align-items: center; height: 100vh; background: #f5f7fa; }
.login-card { width: 360px; }
</style>
```

- [ ] **Step 2: router 守卫**

`router/index.js` 末尾（export 前）加：

```javascript
import { useAuthStore } from '../stores/auth.js';

router.beforeEach((to) => {
  const auth = useAuthStore();
  if (to.name !== 'login' && !auth.isAuthenticated) {
    return { name: 'login' };
  }
  if (to.name === 'login' && auth.isAuthenticated) {
    return { name: 'chat' };
  }
});
```

- [ ] **Step 3: main.js 注入 401 跳转**

`main.js` 在 `app.use(router)` 之后加：

```javascript
import { setUnauthorizedRedirect } from './api/client.js';
setUnauthorizedRedirect(() => router.push('/login'));
```

- [ ] **Step 4: 手动验收**

后端需运行（见前置条件）。
```bash
cd intelligent-web-ui && npm run dev
```
浏览器开 `http://localhost:5173`：
- 未登录访问 `/chat` 自动跳 `/login`。
- 注册新用户 → 自动登录 → 跳 `/chat`（此时 ChatView 还是占位也无妨）。
- 刷新页面仍保持登录（token 持久化）。
- 退出（Task 8 加退出按钮后验）或手动清 localStorage 后访问 `/chat` 跳登录。

- [ ] **Step 5: Commit**

```bash
git add intelligent-web-ui/src/views/LoginView.vue intelligent-web-ui/src/router/index.js intelligent-web-ui/src/main.js
git commit -m "feat: 登录注册页与路由守卫

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 6: SSE 事件分发 + 其余 API（TDD sse.js）

**Files:**
- Create: `intelligent-web-ui/src/utils/sse.js`
- Create: `intelligent-web-ui/src/api/model.js`
- Create: `intelligent-web-ui/src/api/conversation.js`
- Create: `intelligent-web-ui/src/api/chat.js`
- Test: `intelligent-web-ui/test/sse.test.js`

设计：`utils/sse.js` 导出纯函数 `dispatchSseEvent({event, data}, handlers)`，按事件名调用 `handlers.onMessage(text)` / `onDone(parsed)` / `onError(msg)`。`api/chat.js` 用 `@microsoft/fetch-event-source` 发起 SSE，内部用 `dispatchSseEvent` 分发（网络部分手动验收，分发逻辑单测）。

- [ ] **Step 1: 写失败测试**

`test/sse.test.js`：

```javascript
import { describe, it, expect, vi } from 'vitest';
import { dispatchSseEvent } from '../src/utils/sse.js';

describe('dispatchSseEvent', () => {
  it('routes message event to onMessage with raw text', () => {
    const h = { onMessage: vi.fn(), onDone: vi.fn(), onError: vi.fn() };
    dispatchSseEvent({ event: 'message', data: '你好' }, h);
    expect(h.onMessage).toHaveBeenCalledWith('你好');
    expect(h.onDone).not.toHaveBeenCalled();
  });

  it('routes done event to onDone with parsed JSON', () => {
    const h = { onMessage: vi.fn(), onDone: vi.fn(), onError: vi.fn() };
    dispatchSseEvent({ event: 'done', data: '{"messageId":"123","usage":{"prompt":5,"completion":7}}' }, h);
    expect(h.onDone).toHaveBeenCalledWith({ messageId: '123', usage: { prompt: 5, completion: 7 } });
  });

  it('routes error event to onError with message string', () => {
    const h = { onMessage: vi.fn(), onDone: vi.fn(), onError: vi.fn() };
    dispatchSseEvent({ event: 'error', data: '对话生成失败：超时' }, h);
    expect(h.onError).toHaveBeenCalledWith('对话生成失败：超时');
  });

  it('ignores unknown event types without throwing', () => {
    const h = { onMessage: vi.fn(), onDone: vi.fn(), onError: vi.fn() };
    expect(() => dispatchSseEvent({ event: 'tool', data: 'x' }, h)).not.toThrow();
  });

  it('done with malformed JSON falls back to onError', () => {
    const h = { onMessage: vi.fn(), onDone: vi.fn(), onError: vi.fn() };
    dispatchSseEvent({ event: 'done', data: 'not-json' }, h);
    expect(h.onDone).not.toHaveBeenCalled();
    expect(h.onError).toHaveBeenCalled();
  });
});
```

- [ ] **Step 2: 运行确认失败**

Run: `cd intelligent-web-ui && npx vitest run test/sse.test.js`
Expected: FAIL。

- [ ] **Step 3: 实现 utils/sse.js**

```javascript
/**
 * 按 SSE 事件名分发到对应回调。done 事件 data 为 JSON，解析失败回退到 onError。
 * handlers: { onMessage(text), onDone(obj), onError(msg) }
 */
export function dispatchSseEvent({ event, data }, handlers) {
  switch (event) {
    case 'message':
      handlers.onMessage?.(data);
      break;
    case 'done':
      try {
        handlers.onDone?.(JSON.parse(data));
      } catch {
        handlers.onError?.('完成事件解析失败');
      }
      break;
    case 'error':
      handlers.onError?.(data);
      break;
    default:
      // tool 等未知事件本阶段忽略
      break;
  }
}
```

- [ ] **Step 4: 实现 api/model.js 与 api/conversation.js**

`api/model.js`：

```javascript
import client from './client.js';

export function listModels() {
  return client.get('/models');
}
```

`api/conversation.js`：

```javascript
import client from './client.js';

export function listConversations() {
  return client.get('/conversations');
}

export function createConversation(provider, model, title) {
  return client.post('/conversations', { provider, model, title });
}

export function renameConversation(id, title) {
  return client.put(`/conversations/${id}`, { title });
}

export function deleteConversation(id) {
  return client.delete(`/conversations/${id}`);
}

export function listMessages(id) {
  return client.get(`/conversations/${id}/messages`);
}
```

- [ ] **Step 5: 实现 api/chat.js（SSE，手动验收网络部分）**

```javascript
import { fetchEventSource } from '@microsoft/fetch-event-source';
import { dispatchSseEvent } from '../utils/sse.js';

/**
 * 发起流式问答。handlers: { onMessage, onDone, onError }
 * 返回 AbortController，调用方可中止。
 */
export function streamChat(req, handlers) {
  const controller = new AbortController();
  const token = localStorage.getItem('token');
  fetchEventSource('/api/chat/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify(req),
    signal: controller.signal,
    openWhenHidden: true,
    onmessage(ev) {
      dispatchSseEvent({ event: ev.event || 'message', data: ev.data }, handlers);
    },
    onerror(err) {
      handlers.onError?.(err?.message || '连接中断');
      throw err; // 抛出以停止 fetch-event-source 自动重试
    },
  });
  return controller;
}
```

注：`fetchEventSource` 的 `onmessage` 回调里 `ev.event` 为空时默认按 `message` 处理。`onerror` 抛出以阻止默认重试。

- [ ] **Step 6: 运行测试通过**

Run: `cd intelligent-web-ui && npx vitest run test/sse.test.js`
Expected: 5 passed。

- [ ] **Step 7: Commit**

```bash
git add intelligent-web-ui/src/utils/sse.js intelligent-web-ui/src/api/model.js intelligent-web-ui/src/api/conversation.js intelligent-web-ui/src/api/chat.js intelligent-web-ui/test/sse.test.js
git commit -m "feat: SSE 事件分发与模型/会话/聊天 API

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 7: conversation store（TDD）

**Files:**
- Create: `intelligent-web-ui/src/stores/conversation.js`
- Test: `intelligent-web-ui/test/conversation-store.test.js`

设计：Pinia store 持有 `conversations`、`models`、`currentId`、`messages`、`streaming`（布尔）。actions：`loadModels`、`loadConversations`、`createConversation`、`select(id)`（加载消息）、`appendDelta(text)`（流式增量追加到最后一条 assistant 消息，若无则新建）、`startAssistant()`（追加空 assistant 占位）、`finishStreaming()`。纯状态逻辑用单测覆盖（mock api）。

- [ ] **Step 1: 写失败测试**

`test/conversation-store.test.js`：

```javascript
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { setActivePinia, createPinia } from 'pinia';

vi.mock('../src/api/conversation.js', () => ({
  listConversations: vi.fn(),
  createConversation: vi.fn(),
  renameConversation: vi.fn(),
  deleteConversation: vi.fn(),
  listMessages: vi.fn(),
}));
vi.mock('../src/api/model.js', () => ({ listModels: vi.fn() }));

import * as convApi from '../src/api/conversation.js';
import * as modelApi from '../src/api/model.js';
import { useConversationStore } from '../src/stores/conversation.js';

describe('conversation store', () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.clearAllMocks();
  });

  it('loadModels populates models', async () => {
    modelApi.listModels.mockResolvedValue([{ provider: 'glm', model: 'glm-5.1', vision: true, tools: true }]);
    const store = useConversationStore();
    await store.loadModels();
    expect(store.models).toHaveLength(1);
    expect(store.models[0].model).toBe('glm-5.1');
  });

  it('select loads messages for a conversation', async () => {
    convApi.listMessages.mockResolvedValue([
      { id: '1', role: 'user', content: '你好' },
      { id: '2', role: 'assistant', content: '你好！' },
    ]);
    const store = useConversationStore();
    await store.select('500');
    expect(store.currentId).toBe('500');
    expect(store.messages).toHaveLength(2);
  });

  it('pushUser + startAssistant + appendDelta builds streaming assistant message', () => {
    const store = useConversationStore();
    store.pushUser('在吗');
    store.startAssistant();
    store.appendDelta('你好');
    store.appendDelta('，世界');
    expect(store.messages).toHaveLength(2);
    expect(store.messages[0]).toMatchObject({ role: 'user', content: '在吗' });
    expect(store.messages[1]).toMatchObject({ role: 'assistant', content: '你好，世界' });
  });

  it('streaming flag toggles', () => {
    const store = useConversationStore();
    expect(store.streaming).toBe(false);
    store.startAssistant();
    expect(store.streaming).toBe(true);
    store.finishStreaming();
    expect(store.streaming).toBe(false);
  });

  it('createConversation prepends new conversation and selects it', async () => {
    convApi.createConversation.mockResolvedValue({ id: '900', title: '新会话', modelProvider: 'glm', modelName: 'glm-5.1' });
    convApi.listMessages.mockResolvedValue([]);
    const store = useConversationStore();
    await store.create('glm', 'glm-5.1');
    expect(store.conversations[0].id).toBe('900');
    expect(store.currentId).toBe('900');
  });
});
```

- [ ] **Step 2: 运行确认失败**

Run: `cd intelligent-web-ui && npx vitest run test/conversation-store.test.js`
Expected: FAIL。

- [ ] **Step 3: 实现 stores/conversation.js**

```javascript
import { defineStore } from 'pinia';
import * as convApi from '../api/conversation.js';
import * as modelApi from '../api/model.js';

export const useConversationStore = defineStore('conversation', {
  state: () => ({
    conversations: [],
    models: [],
    currentId: null,
    messages: [],
    streaming: false,
  }),
  actions: {
    async loadModels() {
      this.models = await modelApi.listModels();
    },
    async loadConversations() {
      this.conversations = await convApi.listConversations();
    },
    async create(provider, model, title) {
      const conv = await convApi.createConversation(provider, model, title);
      this.conversations.unshift(conv);
      await this.select(conv.id);
      return conv;
    },
    async select(id) {
      this.currentId = id;
      this.messages = await convApi.listMessages(id);
    },
    async rename(id, title) {
      await convApi.renameConversation(id, title);
      const c = this.conversations.find((x) => x.id === id);
      if (c) c.title = title;
    },
    async remove(id) {
      await convApi.deleteConversation(id);
      this.conversations = this.conversations.filter((x) => x.id !== id);
      if (this.currentId === id) {
        this.currentId = null;
        this.messages = [];
      }
    },
    pushUser(content) {
      this.messages.push({ id: `tmp-u-${Date.now()}`, role: 'user', content });
    },
    startAssistant() {
      this.messages.push({ id: `tmp-a-${Date.now()}`, role: 'assistant', content: '' });
      this.streaming = true;
    },
    appendDelta(text) {
      const last = this.messages[this.messages.length - 1];
      if (last && last.role === 'assistant') {
        last.content += text;
      }
    },
    finishStreaming() {
      this.streaming = false;
    },
  },
});
```

- [ ] **Step 4: 运行测试通过**

Run: `cd intelligent-web-ui && npx vitest run test/conversation-store.test.js`
Expected: 5 passed。

- [ ] **Step 5: 全部单测回归**

Run: `cd intelligent-web-ui && npm test`
Expected: client 5 + auth-store 3 + sse 5 + conversation-store 5 = 18 passed。

- [ ] **Step 6: Commit**

```bash
git add intelligent-web-ui/src/stores/conversation.js intelligent-web-ui/test/conversation-store.test.js
git commit -m "feat: conversation store 流式状态管理

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 8: 聊天主界面与组件（手动验收）

**Files:**
- Create: `intelligent-web-ui/src/components/ConversationList.vue`
- Create: `intelligent-web-ui/src/components/ModelSelector.vue`
- Create: `intelligent-web-ui/src/components/MessageList.vue`
- Create: `intelligent-web-ui/src/components/MessageInput.vue`
- Create: `intelligent-web-ui/src/views/ChatView.vue`（替换占位）

- [ ] **Step 1: ConversationList.vue**

```vue
<template>
  <div class="conv-list">
    <el-button type="primary" @click="$emit('new')" style="width: 100%; margin-bottom: 8px">+ 新会话</el-button>
    <div
      v-for="c in conversations"
      :key="c.id"
      :class="['conv-item', { active: c.id === currentId }]"
      @click="$emit('select', c.id)"
    >
      <span class="title">{{ c.title }}</span>
      <el-icon class="del" @click.stop="$emit('delete', c.id)"><Delete /></el-icon>
    </div>
  </div>
</template>

<script setup>
import { Delete } from '@element-plus/icons-vue';
defineProps({ conversations: Array, currentId: String });
defineEmits(['new', 'select', 'delete']);
</script>

<style scoped>
.conv-list { padding: 8px; }
.conv-item { display: flex; justify-content: space-between; align-items: center; padding: 8px; border-radius: 6px; cursor: pointer; }
.conv-item:hover { background: #f0f2f5; }
.conv-item.active { background: #e6f0ff; }
.title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.del { visibility: hidden; }
.conv-item:hover .del { visibility: visible; }
</style>
```

注：需安装 `@element-plus/icons-vue`（`npm i @element-plus/icons-vue`）。在本任务 Step 0 先装。

- [ ] **Step 2: ModelSelector.vue**

```vue
<template>
  <el-select v-model="selected" placeholder="选择模型" @change="onChange" style="width: 200px">
    <el-option
      v-for="m in models"
      :key="`${m.provider}:${m.model}`"
      :label="`${m.provider} / ${m.model}`"
      :value="`${m.provider}:${m.model}`"
    />
  </el-select>
</template>

<script setup>
import { ref, watch } from 'vue';
const props = defineProps({ models: Array, modelValue: String });
const emit = defineEmits(['update:modelValue']);
const selected = ref(props.modelValue);
watch(() => props.modelValue, (v) => { selected.value = v; });
function onChange(v) { emit('update:modelValue', v); }
</script>
```

- [ ] **Step 3: MessageList.vue（markdown 渲染）**

```vue
<template>
  <div class="msg-list" ref="listEl">
    <div v-for="m in messages" :key="m.id" :class="['msg', m.role]">
      <div class="bubble" v-html="render(m.content)"></div>
      <span v-if="m.interrupted" class="interrupted">（已中断）</span>
    </div>
  </div>
</template>

<script setup>
import { ref, watch, nextTick } from 'vue';
import MarkdownIt from 'markdown-it';
import hljs from 'highlight.js';
import 'highlight.js/styles/github.css';

const props = defineProps({ messages: Array });
const listEl = ref(null);
const md = new MarkdownIt({
  highlight(str, lang) {
    if (lang && hljs.getLanguage(lang)) {
      try { return hljs.highlight(str, { language: lang }).value; } catch {}
    }
    return '';
  },
});

function render(content) {
  return md.render(content || '');
}

// 流式追加时自动滚到底
watch(() => props.messages.map((m) => m.content).join('|'), async () => {
  await nextTick();
  if (listEl.value) listEl.value.scrollTop = listEl.value.scrollHeight;
});
</script>

<style scoped>
.msg-list { flex: 1; overflow-y: auto; padding: 16px; }
.msg { margin-bottom: 16px; display: flex; flex-direction: column; }
.msg.user { align-items: flex-end; }
.msg.assistant { align-items: flex-start; }
.bubble { max-width: 70%; padding: 10px 14px; border-radius: 10px; background: #f0f2f5; }
.msg.user .bubble { background: #d4e7ff; }
.interrupted { font-size: 12px; color: #f56c6c; }
</style>
```

- [ ] **Step 4: MessageInput.vue**

```vue
<template>
  <div class="input-area">
    <el-input
      v-model="text"
      type="textarea"
      :rows="2"
      placeholder="输入消息，Enter 发送，Shift+Enter 换行"
      :disabled="disabled"
      @keydown.enter.exact.prevent="send"
    />
    <el-button type="primary" :disabled="disabled || !text.trim()" @click="send">发送</el-button>
  </div>
</template>

<script setup>
import { ref } from 'vue';
defineProps({ disabled: Boolean });
const emit = defineEmits(['send']);
const text = ref('');
function send() {
  if (!text.value.trim()) return;
  emit('send', text.value.trim());
  text.value = '';
}
</script>

<style scoped>
.input-area { display: flex; gap: 8px; padding: 12px; border-top: 1px solid #eee; }
</style>
```

- [ ] **Step 5: ChatView.vue（组装）**

```vue
<template>
  <el-container class="chat-layout">
    <el-aside width="260px" class="aside">
      <ConversationList
        :conversations="store.conversations"
        :current-id="store.currentId"
        @new="onNew"
        @select="store.select"
        @delete="onDelete"
      />
    </el-aside>
    <el-container>
      <el-header class="header">
        <ModelSelector :models="store.models" v-model="currentModel" />
        <div class="spacer" />
        <span>{{ auth.user?.nickname || auth.user?.username }}</span>
        <el-button link @click="logout">退出</el-button>
      </el-header>
      <el-main class="main">
        <MessageList :messages="store.messages" />
      </el-main>
      <MessageInput :disabled="store.streaming || !store.currentId" @send="onSend" />
    </el-container>
  </el-container>
</template>

<script setup>
import { ref, onMounted } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import ConversationList from '../components/ConversationList.vue';
import ModelSelector from '../components/ModelSelector.vue';
import MessageList from '../components/MessageList.vue';
import MessageInput from '../components/MessageInput.vue';
import { useConversationStore } from '../stores/conversation.js';
import { useAuthStore } from '../stores/auth.js';
import { streamChat } from '../api/chat.js';

const router = useRouter();
const store = useConversationStore();
const auth = useAuthStore();
const currentModel = ref('');

onMounted(async () => {
  await store.loadModels();
  if (store.models.length) {
    currentModel.value = `${store.models[0].provider}:${store.models[0].model}`;
  }
  await store.loadConversations();
});

async function onNew() {
  if (!currentModel.value) { ElMessage.warning('请先选择模型'); return; }
  const [provider, model] = currentModel.value.split(':');
  await store.create(provider, model);
}

async function onDelete(id) {
  await store.remove(id);
}

function onSend(content) {
  if (!currentModel.value) { ElMessage.warning('请先选择模型'); return; }
  const [provider, model] = currentModel.value.split(':');
  store.pushUser(content);
  store.startAssistant();
  streamChat(
    { conversationId: store.currentId, content, provider, model },
    {
      onMessage: (t) => store.appendDelta(t),
      onDone: () => store.finishStreaming(),
      onError: (msg) => { store.appendDelta(`\n\n[错误] ${msg}`); store.finishStreaming(); },
    },
  );
}

function logout() {
  auth.logout();
  router.push('/login');
}
</script>

<style scoped>
.chat-layout { height: 100vh; }
.aside { border-right: 1px solid #eee; background: #fafafa; }
.header { display: flex; align-items: center; gap: 12px; border-bottom: 1px solid #eee; }
.spacer { flex: 1; }
.main { padding: 0; display: flex; flex-direction: column; }
</style>
```

- [ ] **Step 6: 安装图标依赖并验证 build**

```bash
cd intelligent-web-ui
npm i @element-plus/icons-vue
npm run build
```
Expected: build 成功（无类型/导入错误）。

- [ ] **Step 7: 手动验收（后端运行 + 建议配 GLM_API_KEY）**

```bash
cd intelligent-web-ui && npm run dev
```
浏览器 `http://localhost:5173`，登录后：
- 顶部模型下拉显示 glm-5.1、minimax-3。
- 点「+ 新会话」→ 左侧出现新会话并选中。
- 输入消息发送 → 若配了 GLM_API_KEY：助手气泡流式逐字出现，markdown/代码块正常渲染，结束后输入框恢复可用；若没配 key：助手气泡显示 `[错误] ...`，输入框恢复（验证 error 事件处理）。
- 切换会话 → 加载该会话历史消息。
- 删除会话 → 列表移除。
- 退出 → 回登录页。

- [ ] **Step 8: Commit**

```bash
git add intelligent-web-ui/src/components intelligent-web-ui/src/views/ChatView.vue intelligent-web-ui/package.json intelligent-web-ui/package-lock.json
git commit -m "feat: 聊天主界面与会话/消息/模型组件

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 9: 端到端验收与运行说明

**Files:**
- Create: `intelligent-web-ui/README.md`（运行说明）

- [ ] **Step 1: 全部前端单测**

Run: `cd intelligent-web-ui && npm test`
Expected: 18 passed（client 5 + auth-store 3 + sse 5 + conversation-store 5）。

- [ ] **Step 2: 完整链路手动验收（前后端联调）**

后端：
```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
export GLM_API_KEY=<真实key>   # 没有则跳过，验 error 路径
docker compose up -d
mvn install -pl intelligent-common,intelligent-domain,intelligent-ai-core -DskipTests -q
mvn -f intelligent-server/pom.xml spring-boot:run
```
前端另开终端：`cd intelligent-web-ui && npm run dev`。
按 Task 8 Step 7 清单逐项验收，重点确认：
- 雪花 ID 不丢精度：建会话后改名/删除/查消息都能命中正确会话（验证 Long→String 修复生效）。
- 刷新页面保持登录与当前会话列表。
- 多轮对话记忆生效（连续问答，模型记得上文——需真实 key）。

- [ ] **Step 3: README.md**

```markdown
# intelligent-web-ui

智能问答系统前端（Vue 3 + Vite + Element Plus）。

## 开发运行

前置：后端在 localhost:8080 运行（见项目根 docker-compose 与 intelligent-server）。

```bash
npm install
npm run dev      # http://localhost:5173，/api 代理到 :8080
```

## 测试

```bash
npm test         # Vitest 单测（api client / SSE 分发 / Pinia store）
```

## 构建

```bash
npm run build    # 产物在 dist/
```

## 说明

- 鉴权：登录后 JWT 存 localStorage，axios 拦截器注入 Authorization 头，401 自动跳登录。
- 流式问答：@microsoft/fetch-event-source 携带 JWT Header，处理 message/done/error 事件。
- 真实问答需后端配置 GLM_API_KEY / MINIMAX_API_KEY 环境变量。
```

- [ ] **Step 4: Commit**

```bash
git add intelligent-web-ui/README.md
git commit -m "docs: 前端运行说明

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

## 自检记录

- **spec 覆盖**（阶段 2 前端部分）：登录注册（Task 5）、模型下拉动态获取（Task 8 ModelSelector + loadModels）、聊天主界面（Task 8）、SSE 流式渲染（Task 6+8）、markdown 渲染（Task 8 MessageList）、会话列表/新建/删除/切换（Task 7+8）、多轮记忆（后端已实现，前端透传 conversationId）。
- **跨切面修复**：雪花 ID 精度（Task 1 后端 Long→String + done messageId 字符串），这是前端能正确工作的前提。
- **本阶段不含**（明确推迟）：会话重命名 UI（store.rename 已实现，UI 入口可后续加；本阶段删除/新建/切换已够验收，YAGNI）、自动生成标题、多模态图片上传（阶段 5）、token 用量展示（阶段 5）、工具开关 UI（阶段 4）。
- **测试策略**：Vitest 单测覆盖 api client（拦截器/解包/401）、SSE 事件分发（含 done JSON 解析与异常回退）、auth store、conversation store（流式增量拼接）；UI 组件手动验收清单。符合用户确认的策略。
- **风险**：Node 25 较新，依赖版本若不兼容，Task 2 Step 8 指示取兼容版并记录。Element Plus 图标包单独安装（Task 8 Step 1）。fetch-event-source onerror 抛出停重试。
- **类型/契约一致性**：前端全程把 id 当字符串（与 Task 1 后端序列化一致）；SSE 事件名 message/done/error 与后端 SseEvent 常量一致；ChatRequest 字段 conversationId/content/provider/model 与后端 DTO 一致；store action 名（loadModels/loadConversations/create/select/rename/remove/pushUser/startAssistant/appendDelta/finishStreaming）在测试与组件调用中一致。
```
