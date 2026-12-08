package com.geomonitor.common.constants;

import java.util.List;

public final class SpreadsheetConstants {
    public static final String XLSX_MEDIA_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    public static final List<String> KNOWLEDGE_HEADERS = List.of("事实内容", "证据链接");
    public static final List<String> QUESTION_HEADERS = List.of("分类", "用户视角", "意图", "问题", "标准答案", "优先级");

    private SpreadsheetConstants() {}
}
