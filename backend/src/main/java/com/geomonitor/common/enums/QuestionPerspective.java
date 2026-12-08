package com.geomonitor.common.enums;

/** 题目模拟的用户视角，用于区分提问人的角色。 */
public enum QuestionPerspective {
    /** 决策者，关注选择依据及适用条件。 */
    DECIDER,

    /** 使用者，关注实际使用、功能和体验。 */
    USER,

    /** 对比者，关注不同品牌、产品或方案的差异。 */
    COMPARER
}
