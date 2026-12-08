package com.geomonitor.common.enums;

/** 问题库的业务分类，用于维护题集和统计诊断场景覆盖。 */
public enum QuestionCategory {
    /** 品牌认知，了解品牌身份、定位或基本情况。 */
    BRAND,

    /** 产品咨询，了解产品或服务的功能、能力及使用场景。 */
    PRODUCT,

    /** 购买决策，围绕选择、购买和决策依据提问。 */
    PURCHASE,

    /** 纠错，核实容易误传或需要澄清的信息。 */
    CORRECTION
}
