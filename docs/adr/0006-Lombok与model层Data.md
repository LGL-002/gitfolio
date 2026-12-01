# ADR-0006: 引入 Lombok，model 层用 @Data 消除样板代码

- 状态：已采纳
- 日期：2026-12-01

## 背景

`model` 层三个实体（CaptureRecord / ManualNote / KnowledgeDoc）共 30+ 个手写 getter/setter，纯样板代码，改字段时要同步改两处，容易漏。用户要求引入 Lombok 并使用 `@Data`。

## 决策

引入 `org.projectlombok:lombok`，仅作用于 `model` 层纯数据载体，类上标注 `@Data`，删除全部手写 getter/setter。

### 版本与构建配置（为什么这样配）

- **版本不写死**：由 `spring-boot-starter-parent` 3.2.12 的 BOM 管理（当前 `lombok.version=1.18.36`，兼容 JDK 17），符合 ADR-0002「版本集中管理」的约束，不自行指定版本。
- **`<optional>true</optional>`**：Lombok 是编译期工具，不应传递给下游依赖，也不应打进运行时 jar；同时在 `spring-boot-maven-plugin` 的 `excludes` 中显式排除。
- **`maven-compiler-plugin` 的 `annotationProcessorPaths` 显式列出 lombok**：不依赖 javac 从 classpath 自动发现注解处理器，构建结果可复现；当前项目无其他注解处理器，列一个即可。
- **`lombok.config` 开启 `lombok.addLombokGeneratedAnnotation = true`**：让 Lombok 生成的方法带 `@lombok.Generated`，JaCoCo 0.8.2+ 会自动忽略它们。

### 覆盖率影响（关键）

`@Data` 生成 getter/setter/equals/hashCode/toString 共约 60 个方法。JaCoCo 会把这些生成代码算进 LINE 分母且大部分未被调用。

- **对门禁无影响**：ADR-0005 的 check 已通过 `<excludes>**/model/**</excludes>` 把 model 排除，60% 门槛的分母本来就不含这些类。
- **仍要加 `lombok.config` 的理由**：一是 coverage report 不再出现大片未覆盖的样板方法，报告可信；二是若将来调整 excludes 范围，不会因生成代码意外拉低指标。

实测：开启后 JaCoCo report 分析的 bundle 从 9 个类降到 7 个类（model 类被 `@lombok.Generated` 过滤），check 的 6 个类门禁仍全部通过。

## 取舍（已按用户要求选择 @Data，此处记录代价）

| 方案 | 优点 | 代价 |
| --- | --- | --- |
| `@Data`（本次采用） | 最少注解，getter/setter/equals/hashCode/toString 一次到位 | `equals/hashCode` 基于**所有字段**；若实体将来出现双向关联或懒加载代理，可能触发递归或意外相等判断 |
| `@Getter` + `@Setter` | 不生成 equals/hashCode，实体更安全 | 注解多两个，日志/断言时无 toString |

当前三个实体均为标量字段、无关联关系，风险不成立。若后续 `model` 引入关联实体，应改用 `@Getter/@Setter` 或 `@EqualsAndHashCode(onlyExplicitlyIncluded = true)`，届时需另立 ADR。`service` / `config` / `controller` 层不使用 `@Data`——这些层不应靠生成方法隐藏行为。

## 白名单同步

AGENTS.md 第 5 节白名单同步追加 `org.projectlombok:lombok`。本 ADR 满足「新增依赖必须先在 ADR 中记录理由」的红牌前置条件。

## 验证

```bash
mvn clean verify   # 7 个测试 + 60% 覆盖率门禁
```
