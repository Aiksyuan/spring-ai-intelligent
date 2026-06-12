# 阶段 1：项目骨架 + 用户体系 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 搭建 Maven 多模块骨架，完成 JWT 登录注册的用户体系，应用可启动、接口可调通、测试全绿。

**Architecture:** 三个后端模块 `intelligent-common`（通用工具，无 Spring 依赖）→ `intelligent-domain`（实体/Mapper/DTO）→ `intelligent-server`（Web/安全/启动类），依赖单向。MySQL 走 Docker Compose，鉴权用 Spring Security 无状态 + JWT 过滤器，JWT 用 Hutool 实现。

**Tech Stack:** Java 17、Spring Boot 3.5.5、MyBatis（mybatis-spring-boot-starter 3.0.5）、MySQL 8.4、Hutool 5.8.32、Spring Security、Testcontainers

**前置条件:** 本机已装 Docker（Testcontainers 与 docker compose 需要）、JDK 17、Maven 3.9+。

**对应 spec:** `docs/superpowers/specs/2026-06-12-spring-ai-qa-system-design.md` 第 10 节阶段 1。阶段 2-5 的计划在前一阶段完成后另行编写。

---

## 文件结构总览

```
spring-ai-intelligent/
├── pom.xml                                  # 父 POM：模块、BOM、版本管理
├── docker-compose.yml                       # MySQL 8.4
├── docker/mysql/init/01-schema.sql          # t_user DDL
├── http/auth.http                           # 手动验证请求集
├── intelligent-common/
│   └── src/main/java/com/intelligent/common/
│       ├── result/Result.java               # 统一返回
│       ├── result/ErrorCode.java            # 错误码枚举
│       ├── exception/BizException.java      # 业务异常
│       ├── util/JwtUtil.java                # JWT 创建/解析
│       └── context/UserContext.java         # 登录用户 ThreadLocal
├── intelligent-domain/
│   └── src/main/java/com/intelligent/domain/
│       ├── entity/User.java
│       ├── mapper/UserMapper.java
│       └── dto/auth/{RegisterRequest,LoginRequest,LoginResponse,UserVO}.java
└── intelligent-server/
    ├── src/main/java/com/intelligent/
    │   ├── IntelligentApplication.java      # 启动类（包根 com.intelligent）
    │   ├── server/config/SecurityConfig.java
    │   ├── server/config/JwtProperties.java
    │   ├── server/filter/JwtAuthFilter.java
    │   ├── server/handler/GlobalExceptionHandler.java
    │   ├── server/controller/AuthController.java
    │   └── server/service/AuthService.java
    ├── src/main/resources/application.yml
    └── src/test/
        ├── java/com/intelligent/server/...  # 各测试类
        └── resources/sql/schema.sql         # 测试用 DDL（与 docker init 同步维护）
```

---

### Task 1: 父 POM 与模块骨架

**Files:**
- Create: `pom.xml`
- Create: `intelligent-common/pom.xml`
- Create: `intelligent-domain/pom.xml`
- Create: `intelligent-server/pom.xml`

- [ ] **Step 1: 创建父 POM**

`pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <groupId>com.intelligent</groupId>
    <artifactId>spring-ai-intelligent</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <packaging>pom</packaging>

    <modules>
        <module>intelligent-common</module>
        <module>intelligent-domain</module>
        <module>intelligent-server</module>
    </modules>

    <properties>
        <java.version>17</java.version>
        <maven.compiler.source>17</maven.compiler.source>
        <maven.compiler.target>17</maven.compiler.target>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <spring-boot.version>3.5.5</spring-boot.version>
        <mybatis-boot.version>3.0.5</mybatis-boot.version>
        <hutool.version>5.8.32</hutool.version>
    </properties>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-dependencies</artifactId>
                <version>${spring-boot.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
            <dependency>
                <groupId>org.mybatis.spring.boot</groupId>
                <artifactId>mybatis-spring-boot-starter</artifactId>
                <version>${mybatis-boot.version}</version>
            </dependency>
            <dependency>
                <groupId>org.mybatis.spring.boot</groupId>
                <artifactId>mybatis-spring-boot-starter-test</artifactId>
                <version>${mybatis-boot.version}</version>
            </dependency>
            <dependency>
                <groupId>cn.hutool</groupId>
                <artifactId>hutool-all</artifactId>
                <version>${hutool.version}</version>
            </dependency>
            <dependency>
                <groupId>com.intelligent</groupId>
                <artifactId>intelligent-common</artifactId>
                <version>${project.version}</version>
            </dependency>
            <dependency>
                <groupId>com.intelligent</groupId>
                <artifactId>intelligent-domain</artifactId>
                <version>${project.version}</version>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <build>
        <pluginManagement>
            <plugins>
                <plugin>
                    <groupId>org.springframework.boot</groupId>
                    <artifactId>spring-boot-maven-plugin</artifactId>
                    <version>${spring-boot.version}</version>
                </plugin>
            </plugins>
        </pluginManagement>
    </build>
</project>
```

- [ ] **Step 2: 创建 common 模块 POM**

`intelligent-common/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.intelligent</groupId>
        <artifactId>spring-ai-intelligent</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>

    <artifactId>intelligent-common</artifactId>

    <dependencies>
        <dependency>
            <groupId>cn.hutool</groupId>
            <artifactId>hutool-all</artifactId>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <scope>provided</scope>
        </dependency>
        <dependency>
            <groupId>org.junit.jupiter</groupId>
            <artifactId>junit-jupiter</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.assertj</groupId>
            <artifactId>assertj-core</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>
</project>
```

- [ ] **Step 3: 创建 domain 模块 POM**

`intelligent-domain/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.intelligent</groupId>
        <artifactId>spring-ai-intelligent</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>

    <artifactId>intelligent-domain</artifactId>

    <dependencies>
        <dependency>
            <groupId>com.intelligent</groupId>
            <artifactId>intelligent-common</artifactId>
        </dependency>
        <dependency>
            <groupId>org.mybatis.spring.boot</groupId>
            <artifactId>mybatis-spring-boot-starter</artifactId>
        </dependency>
        <dependency>
            <groupId>jakarta.validation</groupId>
            <artifactId>jakarta.validation-api</artifactId>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <scope>provided</scope>
        </dependency>
    </dependencies>
</project>
```

- [ ] **Step 4: 创建 server 模块 POM**

`intelligent-server/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.intelligent</groupId>
        <artifactId>spring-ai-intelligent</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>

    <artifactId>intelligent-server</artifactId>

    <dependencies>
        <dependency>
            <groupId>com.intelligent</groupId>
            <artifactId>intelligent-domain</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-security</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>
        <dependency>
            <groupId>org.mybatis.spring.boot</groupId>
            <artifactId>mybatis-spring-boot-starter</artifactId>
        </dependency>
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <scope>provided</scope>
        </dependency>

        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.mybatis.spring.boot</groupId>
            <artifactId>mybatis-spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-testcontainers</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.testcontainers</groupId>
            <artifactId>mysql</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.testcontainers</groupId>
            <artifactId>junit-jupiter</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

- [ ] **Step 5: 验证构建**

Run: `mvn -q clean compile`
Expected: BUILD SUCCESS（无源码，仅验证 POM 与依赖解析；若 3.5.5 / 3.0.5 / 5.8.32 任一版本拉取失败，到 Maven Central 查同主线最新版替换后重跑）

- [ ] **Step 6: Commit**

```bash
git add pom.xml intelligent-common intelligent-domain intelligent-server
git commit -m "feat: Maven 多模块骨架

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 2: common 模块 — Result / ErrorCode / BizException

**Files:**
- Create: `intelligent-common/src/main/java/com/intelligent/common/result/ErrorCode.java`
- Create: `intelligent-common/src/main/java/com/intelligent/common/result/Result.java`
- Create: `intelligent-common/src/main/java/com/intelligent/common/exception/BizException.java`
- Test: `intelligent-common/src/test/java/com/intelligent/common/result/ResultTest.java`

- [ ] **Step 1: 写失败测试**

`ResultTest.java`：

```java
package com.intelligent.common.result;

import com.intelligent.common.exception.BizException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ResultTest {

    @Test
    void okShouldCarryDataAndSuccessCode() {
        Result<String> result = Result.ok("hello");
        assertThat(result.getCode()).isEqualTo(ErrorCode.SUCCESS.getCode());
        assertThat(result.getData()).isEqualTo("hello");
    }

    @Test
    void failShouldCarryErrorCodeAndMessage() {
        Result<Void> result = Result.fail(ErrorCode.USERNAME_EXISTS);
        assertThat(result.getCode()).isEqualTo(ErrorCode.USERNAME_EXISTS.getCode());
        assertThat(result.getMessage()).isEqualTo(ErrorCode.USERNAME_EXISTS.getMessage());
    }

    @Test
    void bizExceptionShouldExposeCodeAndMessage() {
        BizException e = new BizException(ErrorCode.LOGIN_FAILED);
        assertThat(e.getCode()).isEqualTo(ErrorCode.LOGIN_FAILED.getCode());
        assertThat(e.getMessage()).isEqualTo(ErrorCode.LOGIN_FAILED.getMessage());

        BizException custom = new BizException(ErrorCode.FORBIDDEN, "账号已禁用");
        assertThat(custom.getMessage()).isEqualTo("账号已禁用");
    }
}
```

- [ ] **Step 2: 运行确认编译失败**

Run: `mvn -q -pl intelligent-common test`
Expected: COMPILATION ERROR（Result / ErrorCode / BizException 不存在）

- [ ] **Step 3: 实现三个类**

`ErrorCode.java`：

```java
package com.intelligent.common.result;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    SUCCESS(0, "成功"),
    BAD_REQUEST(40000, "参数错误"),
    USERNAME_EXISTS(40001, "用户名已存在"),
    LOGIN_FAILED(40002, "用户名或密码错误"),
    UNAUTHORIZED(40100, "未登录或登录已过期"),
    FORBIDDEN(40300, "无权访问"),
    NOT_FOUND(40400, "资源不存在"),
    SYSTEM_ERROR(50000, "系统繁忙，请稍后重试");

    private final int code;
    private final String message;
}
```

`Result.java`：

```java
package com.intelligent.common.result;

import lombok.Data;

@Data
public class Result<T> {

    private int code;
    private String message;
    private T data;

    public static <T> Result<T> ok() {
        return ok(null);
    }

    public static <T> Result<T> ok(T data) {
        Result<T> result = new Result<>();
        result.code = ErrorCode.SUCCESS.getCode();
        result.message = ErrorCode.SUCCESS.getMessage();
        result.data = data;
        return result;
    }

    public static <T> Result<T> fail(ErrorCode errorCode) {
        return fail(errorCode.getCode(), errorCode.getMessage());
    }

    public static <T> Result<T> fail(int code, String message) {
        Result<T> result = new Result<>();
        result.code = code;
        result.message = message;
        return result;
    }
}
```

`BizException.java`：

```java
package com.intelligent.common.exception;

import com.intelligent.common.result.ErrorCode;
import lombok.Getter;

@Getter
public class BizException extends RuntimeException {

    private final int code;

    public BizException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.code = errorCode.getCode();
    }

    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.code = errorCode.getCode();
    }
}
```

- [ ] **Step 4: 运行测试通过**

Run: `mvn -q -pl intelligent-common test`
Expected: Tests run: 3, Failures: 0

- [ ] **Step 5: Commit**

```bash
git add intelligent-common
git commit -m "feat: 统一返回 Result 与业务异常

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 3: common 模块 — JwtUtil（TDD）与 UserContext

**Files:**
- Create: `intelligent-common/src/main/java/com/intelligent/common/util/JwtUtil.java`
- Create: `intelligent-common/src/main/java/com/intelligent/common/context/UserContext.java`
- Test: `intelligent-common/src/test/java/com/intelligent/common/util/JwtUtilTest.java`

- [ ] **Step 1: 写失败测试**

`JwtUtilTest.java`：

```java
package com.intelligent.common.util;

import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtUtilTest {

    private static final String SECRET = "test-secret-0123456789abcdef";

    @Test
    void createAndParseRoundTrip() {
        String token = JwtUtil.create(123L, "alice", SECRET, 60_000L);
        JwtUtil.TokenPayload payload = JwtUtil.parse(token, SECRET);
        assertThat(payload.userId()).isEqualTo(123L);
        assertThat(payload.username()).isEqualTo("alice");
    }

    @Test
    void expiredTokenShouldThrowUnauthorized() {
        String token = JwtUtil.create(123L, "alice", SECRET, -60_000L);
        assertThatThrownBy(() -> JwtUtil.parse(token, SECRET))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.UNAUTHORIZED.getCode());
    }

    @Test
    void wrongSecretShouldThrowUnauthorized() {
        String token = JwtUtil.create(123L, "alice", SECRET, 60_000L);
        assertThatThrownBy(() -> JwtUtil.parse(token, "another-secret"))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.UNAUTHORIZED.getCode());
    }

    @Test
    void garbageTokenShouldThrowUnauthorized() {
        assertThatThrownBy(() -> JwtUtil.parse("not-a-jwt", SECRET))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.UNAUTHORIZED.getCode());
    }
}
```

- [ ] **Step 2: 运行确认编译失败**

Run: `mvn -q -pl intelligent-common test`
Expected: COMPILATION ERROR（JwtUtil 不存在）

- [ ] **Step 3: 实现 JwtUtil 与 UserContext**

`JwtUtil.java`：

```java
package com.intelligent.common.util;

import cn.hutool.jwt.JWT;
import cn.hutool.jwt.JWTUtil;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;

import java.nio.charset.StandardCharsets;
import java.util.Date;

public class JwtUtil {

    private static final String CLAIM_USER_ID = "userId";
    private static final String CLAIM_USERNAME = "username";

    private JwtUtil() {
    }

    public record TokenPayload(Long userId, String username) {
    }

    public static String create(Long userId, String username, String secret, long ttlMillis) {
        return JWT.create()
                .setPayload(CLAIM_USER_ID, userId)
                .setPayload(CLAIM_USERNAME, username)
                .setExpiresAt(new Date(System.currentTimeMillis() + ttlMillis))
                .setKey(secret.getBytes(StandardCharsets.UTF_8))
                .sign();
    }

    public static TokenPayload parse(String token, String secret) {
        try {
            JWT jwt = JWTUtil.parseToken(token).setKey(secret.getBytes(StandardCharsets.UTF_8));
            if (!jwt.validate(0)) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            Long userId = Long.valueOf(jwt.getPayload(CLAIM_USER_ID).toString());
            String username = (String) jwt.getPayload(CLAIM_USERNAME);
            return new TokenPayload(userId, username);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
    }
}
```

`UserContext.java`：

```java
package com.intelligent.common.context;

import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;

public class UserContext {

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public record LoginUser(Long userId, String username) {
    }

    public static void set(LoginUser loginUser) {
        HOLDER.set(loginUser);
    }

    public static LoginUser get() {
        return HOLDER.get();
    }

    public static Long getUserId() {
        LoginUser loginUser = HOLDER.get();
        if (loginUser == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return loginUser.userId();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
```

- [ ] **Step 4: 运行测试通过**

Run: `mvn -q -pl intelligent-common test`
Expected: Tests run: 7, Failures: 0（含 Task 2 的 3 个）

- [ ] **Step 5: Commit**

```bash
git add intelligent-common
git commit -m "feat: JwtUtil 与 UserContext

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 4: domain 模块 — User 实体与 Auth DTO

**Files:**
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/entity/User.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/dto/auth/RegisterRequest.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/dto/auth/LoginRequest.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/dto/auth/UserVO.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/dto/auth/LoginResponse.java`

纯数据类，无业务逻辑，不单独写测试（由后续 Service/Mapper 测试覆盖）。

- [ ] **Step 1: 创建实体与 DTO**

`User.java`：

```java
package com.intelligent.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class User {

    private Long id;
    private String username;
    private String password;
    private String nickname;
    private Integer status;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}
```

`RegisterRequest.java`：

```java
package com.intelligent.domain.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RegisterRequest {

    @NotBlank(message = "用户名不能为空")
    @Size(min = 3, max = 32, message = "用户名长度需在 3-32 之间")
    private String username;

    @NotBlank(message = "密码不能为空")
    @Size(min = 6, max = 64, message = "密码长度需在 6-64 之间")
    private String password;

    @Size(max = 32, message = "昵称最长 32 个字符")
    private String nickname;
}
```

`LoginRequest.java`：

```java
package com.intelligent.domain.dto.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class LoginRequest {

    @NotBlank(message = "用户名不能为空")
    private String username;

    @NotBlank(message = "密码不能为空")
    private String password;
}
```

`UserVO.java`：

```java
package com.intelligent.domain.dto.auth;

import com.intelligent.domain.entity.User;
import lombok.Data;

@Data
public class UserVO {

    private Long id;
    private String username;
    private String nickname;

    public static UserVO from(User user) {
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setNickname(user.getNickname());
        return vo;
    }
}
```

`LoginResponse.java`：

```java
package com.intelligent.domain.dto.auth;

public record LoginResponse(String token, UserVO user) {
}
```

- [ ] **Step 2: 验证编译**

Run: `mvn -q -pl intelligent-domain -am compile`
Expected: BUILD SUCCESS

- [ ] **Step 3: Commit**

```bash
git add intelligent-domain
git commit -m "feat: User 实体与 Auth DTO

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 5: server 模块 — 可启动应用与基础设施

**Files:**
- Create: `docker-compose.yml`
- Create: `docker/mysql/init/01-schema.sql`
- Create: `intelligent-server/src/main/java/com/intelligent/IntelligentApplication.java`
- Create: `intelligent-server/src/main/resources/application.yml`

- [ ] **Step 1: 创建 docker-compose 与 DDL**

`docker-compose.yml`：

```yaml
services:
  mysql:
    image: mysql:8.4
    container_name: intelligent-mysql
    ports:
      - "13306:3306"
    environment:
      MYSQL_ROOT_PASSWORD: root123
      MYSQL_DATABASE: intelligent
    volumes:
      - ./docker/mysql/init:/docker-entrypoint-initdb.d
      - intelligent-mysql-data:/var/lib/mysql

volumes:
  intelligent-mysql-data:
```

`docker/mysql/init/01-schema.sql`：

```sql
CREATE TABLE IF NOT EXISTS t_user (
    id           BIGINT       NOT NULL PRIMARY KEY,
    username     VARCHAR(64)  NOT NULL,
    password     VARCHAR(100) NOT NULL,
    nickname     VARCHAR(64)  NULL,
    status       TINYINT      NOT NULL DEFAULT 1,
    created_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_username (username)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '用户表';
```

- [ ] **Step 2: 创建启动类与配置**

`IntelligentApplication.java`（注意包是 `com.intelligent` 根包，保证扫描覆盖所有模块）：

```java
package com.intelligent;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.intelligent.domain.mapper")
public class IntelligentApplication {

    public static void main(String[] args) {
        SpringApplication.run(IntelligentApplication.class, args);
    }
}
```

`application.yml`：

```yaml
server:
  port: 8080

spring:
  application:
    name: intelligent-server
  datasource:
    url: jdbc:mysql://localhost:13306/intelligent?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai
    username: root
    password: root123
    driver-class-name: com.mysql.cj.jdbc.Driver

mybatis:
  configuration:
    map-underscore-to-camel-case: true

app:
  jwt:
    secret: dev-only-secret-change-in-prod-0123456789abcdef
    expire-minutes: 10080

logging:
  level:
    com.intelligent: debug
```

注意：此时 domain 下还没有任何 `@Mapper` 接口，`@MapperScan` 扫到空包会在启动日志告警但不报错，Task 6 补上。

- [ ] **Step 3: 启动 MySQL 并验证应用可启动**

Run:
```bash
docker compose up -d
mvn -q -pl intelligent-server -am spring-boot:run
```
Expected: 应用启动成功，日志出现 `Tomcat started on port 8080`。security starter 生效后所有请求默认 401，属预期。验证后 Ctrl+C 停掉。

- [ ] **Step 4: Commit**

```bash
git add docker-compose.yml docker intelligent-server
git commit -m "feat: 可启动应用与 MySQL 基础设施

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 6: UserMapper（TDD，Testcontainers 集成测试）

**Files:**
- Test: `intelligent-server/src/test/java/com/intelligent/server/mapper/UserMapperTest.java`
- Create: `intelligent-server/src/test/resources/sql/schema.sql`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/mapper/UserMapper.java`

- [ ] **Step 1: 准备测试 DDL**

`intelligent-server/src/test/resources/sql/schema.sql`：内容与 `docker/mysql/init/01-schema.sql` 完全一致（两处需同步维护，后续表结构变更时两个文件一起改）：

```sql
CREATE TABLE IF NOT EXISTS t_user (
    id           BIGINT       NOT NULL PRIMARY KEY,
    username     VARCHAR(64)  NOT NULL,
    password     VARCHAR(100) NOT NULL,
    nickname     VARCHAR(64)  NULL,
    status       TINYINT      NOT NULL DEFAULT 1,
    created_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_username (username)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '用户表';
```

- [ ] **Step 2: 写失败测试**

`UserMapperTest.java`：

```java
package com.intelligent.server.mapper;

import com.intelligent.domain.entity.User;
import com.intelligent.domain.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.jdbc.Sql;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Sql("/sql/schema.sql")
class UserMapperTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    UserMapper userMapper;

    @Test
    void insertAndSelectByUsername() {
        User user = new User();
        user.setId(1L);
        user.setUsername("alice");
        user.setPassword("encoded-password");
        user.setNickname("Alice");
        user.setStatus(1);

        int rows = userMapper.insert(user);
        assertThat(rows).isEqualTo(1);

        User found = userMapper.selectByUsername("alice");
        assertThat(found).isNotNull();
        assertThat(found.getId()).isEqualTo(1L);
        assertThat(found.getPassword()).isEqualTo("encoded-password");
        assertThat(found.getCreatedTime()).isNotNull();
    }

    @Test
    void selectByIdShouldReturnNullWhenAbsent() {
        assertThat(userMapper.selectById(999L)).isNull();
    }
}
```

- [ ] **Step 3: 运行确认编译失败**

Run: `mvn -q -pl intelligent-server -am test -Dtest=UserMapperTest`
Expected: COMPILATION ERROR（UserMapper 不存在）

- [ ] **Step 4: 实现 UserMapper**

`intelligent-domain/src/main/java/com/intelligent/domain/mapper/UserMapper.java`：

```java
package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.User;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper {

    @Insert("INSERT INTO t_user(id, username, password, nickname, status) " +
            "VALUES(#{id}, #{username}, #{password}, #{nickname}, #{status})")
    int insert(User user);

    @Select("SELECT * FROM t_user WHERE username = #{username}")
    User selectByUsername(String username);

    @Select("SELECT * FROM t_user WHERE id = #{id}")
    User selectById(Long id);
}
```

- [ ] **Step 5: 运行测试通过**

Run: `mvn -q -pl intelligent-server -am test -Dtest=UserMapperTest`
Expected: Tests run: 2, Failures: 0（首次运行会拉 mysql:8.4 镜像，较慢；需要 Docker 运行中）

- [ ] **Step 6: Commit**

```bash
git add intelligent-domain intelligent-server
git commit -m "feat: UserMapper 与 Testcontainers 集成测试

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 7: AuthService（TDD）

**Files:**
- Create: `intelligent-server/src/main/java/com/intelligent/server/config/JwtProperties.java`
- Create: `intelligent-server/src/main/java/com/intelligent/server/service/AuthService.java`
- Test: `intelligent-server/src/test/java/com/intelligent/server/service/AuthServiceTest.java`

- [ ] **Step 1: 写失败测试**

`AuthServiceTest.java`：

```java
package com.intelligent.server.service;

import com.intelligent.common.context.UserContext;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import com.intelligent.common.util.JwtUtil;
import com.intelligent.domain.dto.auth.LoginRequest;
import com.intelligent.domain.dto.auth.LoginResponse;
import com.intelligent.domain.dto.auth.RegisterRequest;
import com.intelligent.domain.entity.User;
import com.intelligent.domain.mapper.UserMapper;
import com.intelligent.server.config.JwtProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String SECRET = "test-secret-0123456789abcdef";

    @Mock
    UserMapper userMapper;

    PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    AuthService authService;

    @BeforeEach
    void setUp() {
        JwtProperties jwtProperties = new JwtProperties();
        jwtProperties.setSecret(SECRET);
        jwtProperties.setExpireMinutes(60);
        authService = new AuthService(userMapper, passwordEncoder, jwtProperties);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void registerShouldEncodePasswordAndInsert() {
        when(userMapper.selectByUsername("alice")).thenReturn(null);

        RegisterRequest request = new RegisterRequest();
        request.setUsername("alice");
        request.setPassword("password123");
        authService.register(request);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getPassword()).isNotEqualTo("password123");
        assertThat(passwordEncoder.matches("password123", saved.getPassword())).isTrue();
        assertThat(saved.getNickname()).isEqualTo("alice");
        assertThat(saved.getStatus()).isEqualTo(1);
    }

    @Test
    void registerDuplicateUsernameShouldThrow() {
        when(userMapper.selectByUsername("alice")).thenReturn(new User());

        RegisterRequest request = new RegisterRequest();
        request.setUsername("alice");
        request.setPassword("password123");

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.USERNAME_EXISTS.getCode());
    }

    @Test
    void loginSuccessShouldReturnParseableToken() {
        User user = new User();
        user.setId(123L);
        user.setUsername("alice");
        user.setPassword(passwordEncoder.encode("password123"));
        user.setStatus(1);
        when(userMapper.selectByUsername("alice")).thenReturn(user);

        LoginRequest request = new LoginRequest();
        request.setUsername("alice");
        request.setPassword("password123");
        LoginResponse response = authService.login(request);

        JwtUtil.TokenPayload payload = JwtUtil.parse(response.token(), SECRET);
        assertThat(payload.userId()).isEqualTo(123L);
        assertThat(response.user().getUsername()).isEqualTo("alice");
    }

    @Test
    void loginWrongPasswordShouldThrow() {
        User user = new User();
        user.setUsername("alice");
        user.setPassword(passwordEncoder.encode("password123"));
        user.setStatus(1);
        when(userMapper.selectByUsername("alice")).thenReturn(user);

        LoginRequest request = new LoginRequest();
        request.setUsername("alice");
        request.setPassword("wrong");

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.LOGIN_FAILED.getCode());
    }

    @Test
    void loginUnknownUserShouldThrowSameError() {
        when(userMapper.selectByUsername("ghost")).thenReturn(null);

        LoginRequest request = new LoginRequest();
        request.setUsername("ghost");
        request.setPassword("whatever");

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.LOGIN_FAILED.getCode());
    }

    @Test
    void loginDisabledUserShouldThrowForbidden() {
        User user = new User();
        user.setUsername("alice");
        user.setPassword(passwordEncoder.encode("password123"));
        user.setStatus(0);
        when(userMapper.selectByUsername("alice")).thenReturn(user);

        LoginRequest request = new LoginRequest();
        request.setUsername("alice");
        request.setPassword("password123");

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.FORBIDDEN.getCode());
    }

    @Test
    void meShouldReturnCurrentUser() {
        User user = new User();
        user.setId(123L);
        user.setUsername("alice");
        when(userMapper.selectById(123L)).thenReturn(user);

        UserContext.set(new UserContext.LoginUser(123L, "alice"));
        assertThat(authService.me().getUsername()).isEqualTo("alice");
    }
}
```

- [ ] **Step 2: 运行确认编译失败**

Run: `mvn -q -pl intelligent-server -am test -Dtest=AuthServiceTest`
Expected: COMPILATION ERROR（JwtProperties / AuthService 不存在）

- [ ] **Step 3: 实现 JwtProperties 与 AuthService**

`JwtProperties.java`：

```java
package com.intelligent.server.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.jwt")
public class JwtProperties {

    private String secret;
    private long expireMinutes = 7 * 24 * 60;
}
```

`AuthService.java`：

```java
package com.intelligent.server.service;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.intelligent.common.context.UserContext;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import com.intelligent.common.util.JwtUtil;
import com.intelligent.domain.dto.auth.LoginRequest;
import com.intelligent.domain.dto.auth.LoginResponse;
import com.intelligent.domain.dto.auth.RegisterRequest;
import com.intelligent.domain.dto.auth.UserVO;
import com.intelligent.domain.entity.User;
import com.intelligent.domain.mapper.UserMapper;
import com.intelligent.server.config.JwtProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtProperties jwtProperties;

    public void register(RegisterRequest request) {
        if (userMapper.selectByUsername(request.getUsername()) != null) {
            throw new BizException(ErrorCode.USERNAME_EXISTS);
        }
        User user = new User();
        user.setId(IdUtil.getSnowflakeNextId());
        user.setUsername(request.getUsername());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setNickname(StrUtil.blankToDefault(request.getNickname(), request.getUsername()));
        user.setStatus(1);
        userMapper.insert(user);
    }

    public LoginResponse login(LoginRequest request) {
        User user = userMapper.selectByUsername(request.getUsername());
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new BizException(ErrorCode.LOGIN_FAILED);
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已禁用");
        }
        String token = JwtUtil.create(user.getId(), user.getUsername(),
                jwtProperties.getSecret(), jwtProperties.getExpireMinutes() * 60_000L);
        return new LoginResponse(token, UserVO.from(user));
    }

    public UserVO me() {
        User user = userMapper.selectById(UserContext.getUserId());
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return UserVO.from(user);
    }
}
```

- [ ] **Step 4: 运行测试通过**

Run: `mvn -q -pl intelligent-server -am test -Dtest=AuthServiceTest`
Expected: Tests run: 7, Failures: 0

- [ ] **Step 5: Commit**

```bash
git add intelligent-server
git commit -m "feat: AuthService 注册登录逻辑

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 8: Spring Security 配置与 JWT 过滤器

**Files:**
- Create: `intelligent-server/src/main/java/com/intelligent/server/filter/JwtAuthFilter.java`
- Create: `intelligent-server/src/main/java/com/intelligent/server/config/SecurityConfig.java`

安全配置属装配代码，由 Task 9 的 Controller 集成测试整体验证，本任务先保证编译与启动。

- [ ] **Step 1: 实现 JwtAuthFilter**

`JwtAuthFilter.java`：

```java
package com.intelligent.server.filter;

import com.intelligent.common.context.UserContext;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.util.JwtUtil;
import com.intelligent.server.config.JwtProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtProperties jwtProperties;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            try {
                JwtUtil.TokenPayload payload =
                        JwtUtil.parse(header.substring(BEARER_PREFIX.length()), jwtProperties.getSecret());
                UserContext.set(new UserContext.LoginUser(payload.userId(), payload.username()));
                var authentication =
                        new UsernamePasswordAuthenticationToken(payload.username(), null, List.of());
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (BizException ignored) {
                // token 无效则不设置认证，由 Security 的 entryPoint 统一返回 401
            }
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            UserContext.clear();
        }
    }
}
```

- [ ] **Step 2: 实现 SecurityConfig**

`SecurityConfig.java`：

```java
package com.intelligent.server.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.intelligent.common.result.ErrorCode;
import com.intelligent.common.result.Result;
import com.intelligent.server.filter.JwtAuthFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final ObjectMapper objectMapper;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/register", "/api/auth/login").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(handling -> handling.authenticationEntryPoint(this::writeUnauthorized))
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    private void writeUnauthorized(HttpServletRequest request, HttpServletResponse response,
                                   AuthenticationException exception) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.fail(ErrorCode.UNAUTHORIZED)));
    }
}
```

- [ ] **Step 3: 验证编译与启动**

Run: `mvn -q -pl intelligent-server -am compile`，再 `mvn -q -pl intelligent-server -am spring-boot:run`
Expected: 编译通过，启动成功后 `curl -s http://localhost:8080/api/anything` 返回 `{"code":40100,...}` JSON 而非 Security 默认页。验证后停掉。

- [ ] **Step 4: Commit**

```bash
git add intelligent-server
git commit -m "feat: Spring Security 无状态配置与 JWT 过滤器

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 9: AuthController + 全局异常处理（TDD，MockMvc 集成测试）

**Files:**
- Create: `intelligent-server/src/main/java/com/intelligent/server/handler/GlobalExceptionHandler.java`
- Create: `intelligent-server/src/main/java/com/intelligent/server/controller/AuthController.java`
- Test: `intelligent-server/src/test/java/com/intelligent/server/controller/AuthControllerTest.java`
- Create: `http/auth.http`

- [ ] **Step 1: 写失败测试**

`AuthControllerTest.java`（完整上下文 + Testcontainers MySQL，覆盖 Security 过滤链全链路）：

```java
package com.intelligent.server.controller;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Sql("/sql/schema.sql")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthControllerTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    MockMvc mockMvc;

    @Test
    @Order(1)
    void registerThenLoginThenMe() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        String token = com.jayway.jsonpath.JsonPath.read(body, "$.data.token");

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("alice"));
    }

    @Test
    @Order(2)
    void duplicateRegisterShouldReturnBizError() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"bob\",\"password\":\"password123\"}"))
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"bob\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @Order(3)
    void blankPasswordShouldReturnValidationError() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"carol\",\"password\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    @Order(4)
    void meWithoutTokenShouldReturn401() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    @Order(5)
    void meWithBadTokenShouldReturn401() throws Exception {
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer garbage"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `mvn -q -pl intelligent-server -am test -Dtest=AuthControllerTest`
Expected: 失败（/api/auth/register 404，Controller 不存在）

- [ ] **Step 3: 实现 GlobalExceptionHandler 与 AuthController**

`GlobalExceptionHandler.java`：

```java
package com.intelligent.server.handler;

import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import com.intelligent.common.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public Result<Void> handleBiz(BizException e) {
        return Result.fail(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Void> handleValidation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .orElse(ErrorCode.BAD_REQUEST.getMessage());
        return Result.fail(ErrorCode.BAD_REQUEST.getCode(), message);
    }

    @ExceptionHandler(Exception.class)
    public Result<Void> handleOther(Exception e) {
        log.error("unhandled exception", e);
        return Result.fail(ErrorCode.SYSTEM_ERROR);
    }
}
```

`AuthController.java`：

```java
package com.intelligent.server.controller;

import com.intelligent.common.result.Result;
import com.intelligent.domain.dto.auth.LoginRequest;
import com.intelligent.domain.dto.auth.LoginResponse;
import com.intelligent.domain.dto.auth.RegisterRequest;
import com.intelligent.domain.dto.auth.UserVO;
import com.intelligent.server.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    public Result<Void> register(@RequestBody @Valid RegisterRequest request) {
        authService.register(request);
        return Result.ok();
    }

    @PostMapping("/login")
    public Result<LoginResponse> login(@RequestBody @Valid LoginRequest request) {
        return Result.ok(authService.login(request));
    }

    @GetMapping("/me")
    public Result<UserVO> me() {
        return Result.ok(authService.me());
    }
}
```

- [ ] **Step 4: 运行测试通过**

Run: `mvn -q -pl intelligent-server -am test -Dtest=AuthControllerTest`
Expected: Tests run: 5, Failures: 0

- [ ] **Step 5: 创建手动验证请求集**

`http/auth.http`：

```
### 注册
POST http://localhost:8080/api/auth/register
Content-Type: application/json

{"username": "demo", "password": "demo123456", "nickname": "Demo"}

### 登录（复制返回的 token 用于下方请求）
POST http://localhost:8080/api/auth/login
Content-Type: application/json

{"username": "demo", "password": "demo123456"}

### 当前用户
GET http://localhost:8080/api/auth/me
Authorization: Bearer {{token}}
```

- [ ] **Step 6: Commit**

```bash
git add intelligent-server http
git commit -m "feat: 注册登录接口与全局异常处理

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 10: 端到端验收

**Files:** 无新增文件，验证整体。

- [ ] **Step 1: 全量测试**

Run: `mvn -q clean test`
Expected: 所有模块测试全绿（common 7 个、server 14 个）

- [ ] **Step 2: 真实环境手动验证**

Run:
```bash
docker compose up -d
mvn -q -pl intelligent-server -am spring-boot:run &
sleep 15
curl -s -X POST http://localhost:8080/api/auth/register -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo123456"}'
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo123456"}' | python3 -c 'import sys,json;print(json.load(sys.stdin)["data"]["token"])')
curl -s http://localhost:8080/api/auth/me -H "Authorization: Bearer $TOKEN"
```
Expected: 三个请求依次返回 `"code":0`，最后一个返回 demo 用户信息。验证完停掉应用。

- [ ] **Step 3: 收尾提交（如有未提交文件）**

```bash
git status
git add -A && git commit -m "chore: 阶段 1 验收收尾

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

## 自检记录

- spec 覆盖：阶段 1 范围（多模块搭建、MySQL/MyBatis、JWT 登录、统一返回与异常）全部有对应任务；spec 第 6/7/8/9 节中 t_user 表、auth 三接口、全局异常、单测 + Testcontainers 集成测试均已覆盖。
- 版本风险：3.5.5 / 3.0.5 / 5.8.32 均为已发布版本，Task 1 Step 5 留了拉取失败时的处理指引。
- 类型一致性：JwtUtil.TokenPayload / UserContext.LoginUser / LoginResponse(record) 在测试与实现中签名一致。
