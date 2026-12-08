package com.geomonitor.common.enums;

/** 诊断报告中用于标记回答问题的四类缺口。 */
public enum GapType {
    /** 没看见，回答未提及目标品牌或关键信息。 */
    NOT_SEEN,

    /** 没看懂，回答提及相关内容，但误解了事实或问题。 */
    NOT_UNDERSTOOD,

    /** 不相信，回答缺少足够的可信证据，或对相关信息表达怀疑。 */
    NOT_TRUSTED,

    /** 不是答案，回答偏离问题或未解决用户的实际疑问。 */
    NOT_ANSWERED
}
