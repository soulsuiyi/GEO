package com.geomonitor.question.entity;

import java.time.LocalDateTime;

/**
 * 数据库表 {@code question}。保存各品牌监测问题、分类和人工确认状态。
 *
 * @param id {@code id}，主键，系统自动生成。
 * @param category {@code category}，问题分类，如品牌认知、产品咨询、购买决策或纠错。
 * @param userPerspective {@code user_perspective}，问题模拟的用户视角，如决策者、使用者或对比者。
 * @param intentType {@code intent_type}，问题意图，如了解、比较、验证、避坑或购买。
 * @param questionText {@code question_text}，可用于发起监测的问题正文。
 * @param standardAnswer {@code standard_answer}，问题对应的人工维护标准答案，尚未填写时为空。
 * @param priority {@code priority}，问题优先级，CORE 为核心，GENERAL 为一般。
 * @param sourceType {@code source_type}，问题来源，MANUAL 为手工录入，IMPORT 为导入，AI 为辅助出题。
 * @param status {@code status}，问题状态，草稿、启用或停用。启用前须记录确认人和时间。
 * @param confirmedBy {@code confirmed_by}，确认问题的本企业成员账号 ID。
 * @param confirmedAt {@code confirmed_at}，问题通过人工确认的时间。
 */
public record Question(long id, String category, String userPerspective, String intentType, String questionText, String standardAnswer, String priority, String sourceType, String status, Long confirmedBy, LocalDateTime confirmedAt) {}
