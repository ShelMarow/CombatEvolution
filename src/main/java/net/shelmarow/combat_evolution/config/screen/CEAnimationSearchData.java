package net.shelmarow.combat_evolution.config.screen;

import java.util.List;
import java.util.Locale;

/** 动画关键词与模组分类共用的筛选规则，不依赖客户端初始化。 */
final class CEAnimationSearchData {
    private CEAnimationSearchData() { }

    static boolean matches(String id, String query, String namespace) {
        return id.toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT))
                && (namespace.isEmpty() || namespace(id).equals(namespace));
    }

    static List<String> namespaces(List<String> ids, String query) {
        // 分类来自关键词的全部结果，切换分类后仍可直接选择其他模组。
        return ids.stream().filter(id -> matches(id, query, ""))
                .map(CEAnimationSearchData::namespace).distinct().sorted().toList();
    }

    private static String namespace(String id) {
        int separator = id.indexOf(':');
        return separator < 0 ? "minecraft" : id.substring(0, separator);
    }
}
