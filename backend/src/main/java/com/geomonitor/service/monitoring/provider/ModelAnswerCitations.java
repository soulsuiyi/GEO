package com.geomonitor.service.monitoring.provider;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

import com.geomonitor.common.enums.CitationOrigin;
import com.geomonitor.service.monitoring.provider.PlatformClient.Citation;

/** 从模型明确标注的来源段提取候选引用，保留原文与独立核验状态。 */
final class ModelAnswerCitations {
    private static final int MAX_CITATIONS = 30;
    private static final Pattern SOURCE = Pattern.compile(
            "(?i)^(?:(?:[-*]|[0-9]+[.)])\\s+)?\\*{0,2}(?:sources?|references?|citations?|evidence|来源|出处|引用|参考资料|参考链接|证据)\\*{0,2}\\s*[:：]\\s*\\*{0,2}(.*)$");
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"“”‘’《》，。；！？]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern QUOTE = Pattern.compile("“([^”]+)”|「([^」]+)」|\"([^\"]+)\"");
    private static final Pattern EXCERPT = Pattern.compile("(?im)^\\s*(?:原文(?:片段)?|引文|摘录|excerpt|quote)\\s*[:：]\\s*(.+)$");

    private ModelAnswerCitations() {}

    static List<Citation> merge(String answer, List<Citation> structured) {
        var citations = new LinkedHashMap<String, Citation>();
        structured.forEach(citation -> citations.putIfAbsent(citation.url(), citation));
        String[] lines = answer.split("\\R");
        for (int i = 0; i < lines.length && citations.size() < MAX_CITATIONS; i++) {
            var source = SOURCE.matcher(lines[i].strip());
            if (!source.matches()) continue;
            StringBuilder block = new StringBuilder(source.group(1));
            for (int j = i + 1; j < Math.min(lines.length, i + 7); j++) {
                String line = lines[j].strip();
                if (SOURCE.matcher(line).matches()) break;
                if (line.isBlank()) {
                    if (j + 1 < lines.length && URL.matcher(lines[j + 1].strip()).lookingAt()) continue;
                    break;
                }
                if (!URL.matcher(line).find() && !EXCERPT.matcher(line).matches()
                        && !QUOTE.matcher(line).lookingAt()) break;
                block.append('\n').append(line);
            }
            addSource(block.toString(), citations);
        }
        return citations.values().stream().limit(MAX_CITATIONS).toList();
    }

    private static void addSource(String block, LinkedHashMap<String, Citation> citations) {
        var urls = new LinkedHashSet<String>();
        var matcher = URL.matcher(block);
        while (matcher.find() && urls.size() < MAX_CITATIONS) {
            String url = matcher.group().replaceFirst("[)\\]},.;:!?*]+$", "");
            if (validUrl(url)) urls.add(url);
        }
        // 同一来源段包含多个链接时，引文无法可靠归属，逐条保留链接。
        String snippet = urls.size() == 1 ? snippet(block) : null;
        for (String url : urls) {
            citations.putIfAbsent(url, new Citation(url, snippet, CitationOrigin.MODEL_TEXT));
        }
    }

    private static String snippet(String block) {
        var quotes = QUOTE.matcher(block);
        if (quotes.find()) {
            String text = quotes.group().substring(1, quotes.group().length() - 1).strip();
            return quotes.find() || text.isBlank() || URL.matcher(text).find() ? null : limit(text);
        }
        var excerpt = EXCERPT.matcher(block);
        if (!excerpt.find()) return null;
        String text = excerpt.group(1).strip();
        return URL.matcher(text).find() || excerpt.find() ? null : limit(text);
    }

    private static String limit(String value) {
        return value.substring(0, Math.min(4000, value.length()));
    }

    private static boolean validUrl(String value) {
        if (value.length() > 2048) return false;
        try {
            URI uri = URI.create(value);
            return uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
