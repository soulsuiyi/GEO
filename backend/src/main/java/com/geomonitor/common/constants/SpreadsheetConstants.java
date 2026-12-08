package com.geomonitor.common.constants;

import java.util.List;

/** 问题库和云知识库的 Excel 导入导出约定。 */
public final class SpreadsheetConstants {
    /** 下载 XLSX 文件时使用的 HTTP 媒体类型。 */
    public static final String XLSX_MEDIA_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    /** 知识库模板列名，顺序与导入时读取的位置一致。 */
    public static final List<String> KNOWLEDGE_HEADERS = List.of("事实内容", "证据链接");
    /** 问题库模板列名，顺序与导入时读取的位置一致。 */
    public static final List<String> QUESTION_HEADERS = List.of("分类", "用户视角", "意图", "问题", "标准答案", "优先级");

    private SpreadsheetConstants() {}
}
