package com.geomonitor.monitoring.repository.projection;

/**
 * 用于本轮监测的已确认问题，包含采集与汇总需要的字段。
 *
 * @param id {@code question.id}，主键，系统自动生成。
 * @param category {@code question.category}，问题分类，如品牌认知、产品咨询、购买决策或纠错。
 * @param priority {@code question.priority}，问题优先级，CORE 为核心，GENERAL 为一般。
 * @param questionText {@code question.question_text}，可用于发起监测的问题正文。
 * @param standardAnswer {@code question.standard_answer}，问题对应的人工维护标准答案，尚未填写时为空。
 */
public record MonitoringQuestionRow(long id, String category, String priority, String questionText, String standardAnswer) {}
