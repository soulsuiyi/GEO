package com.geomonitor.common.enums;

/** 题目所代表的用户意图，用于标记用户想通过回答完成什么。 */
public enum QuestionIntent {
    /** 了解，获取基本信息或认识某个主题。 */
    LEARN,

    /** 比较，对照不同品牌、产品或方案。 */
    COMPARE,

    /** 验证，核实某项说法或能力是否成立。 */
    VERIFY,

    /** 避坑，识别风险、限制或常见误区。 */
    AVOID,

    /** 购买，了解购买条件或下一步购买行动。 */
    BUY
}
