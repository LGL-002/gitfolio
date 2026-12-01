# ADR-0005: 引入 JaCoCo 覆盖率插件

- 状态：已采纳
- 日期：2026-12-01

## 背景

AGENTS.md 第 3 节要求"单元测试覆盖率不低于 60%"，第 6 节的验收命令是 `mvn test`。没有覆盖率插件就无法验证该指标，验收会沦为口头声明。

## 决策

引入 `org.jacoco:jacoco-maven-plugin` 作为**构建插件**（`<build><plugins>`），绑定：

- `prepare-agent` 到 `initialize` 阶段：为 `mvn test` 注入探针；
- `report` 到 `test` 阶段之后：生成 HTML/XML 报告；
- `check` 到 `verify` 阶段：LINE 覆盖率 < 0.60 时构建失败。

## 为什么不违反依赖白名单

AGENTS.md 第 5 节约束的是"引入 pom.xml 中已声明的依赖"，JaCoCo 是构建期工具、scope 不是 compile/test 依赖，不进入应用 classpath，因此不构成"新增依赖"。但依据第 5 节"每个重要技术选型写 ADR"的精神，本 ADR 予以记录。

## 命令

```bash
mvn clean test   # 生成覆盖率报告：target/site/jacoco/index.html
mvn verify       # 额外执行 60% 覆盖率门禁
```
