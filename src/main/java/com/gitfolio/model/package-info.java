/**
 * 数据模型：实体 / DTO / VO。禁止在模型类中夹带业务方法（AGENTS.md 第 2 节）。
 *
 * <p>本包有两套风格，看类型就知道用途：
 *
 * <ul>
 *   <li>实体（CaptureRecord / ManualNote / KnowledgeDoc）：带 MyBatis-Plus 注解，映射数据库表，用 Lombok
 *       {@code @Data} 省去样板方法（ADR-0006）；
 *   <li>LLM 协议对象（model.llm 子包）：用 Java record 承载不可变数据，只负责 JSON 序列化/反序列化，不含状态变更。
 * </ul>
 *
 * <p>字段注释统一回答三件事：从哪里来、在业务里干什么、为什么这样设计。读某个字段拿不准时，按字段名搜本包注释即可。
 */
package com.gitfolio.model;
