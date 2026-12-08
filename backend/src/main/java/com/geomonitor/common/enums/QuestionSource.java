package com.geomonitor.common.enums;

/** 记录问题进入问题库的来源。 */
public enum QuestionSource {
    /** 由人员在问题库手工录入。 */
    MANUAL,

    /** 通过 Excel 等导入流程录入。 */
    IMPORT,

    /** 由 AI 辅助出题流程生成，确认启用后才能纳入监测。 */
    AI
}
