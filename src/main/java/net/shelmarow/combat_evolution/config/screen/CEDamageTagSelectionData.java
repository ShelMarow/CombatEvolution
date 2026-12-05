package net.shelmarow.combat_evolution.config.screen;

import com.google.gson.JsonArray;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.shelmarow.combat_evolution.damage_source.CEDamageTypeTags;
import yesman.epicfight.world.damagesource.EpicFightDamageTypeTags;

import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** 伤害标签候选与选择数据，无需客户端或世界即可使用。 */
final class CEDamageTagSelectionData {
    private CEDamageTagSelectionData() { }

    static List<String> options(Collection<String> loaded, Collection<String> selected) {
        Set<String> result = new TreeSet<>();
        // 运行时标签可能没有对应的标签文件，主菜单中也需要提供内置候选。
        for (Class<?> owner : List.of(DamageTypeTags.class, EpicFightDamageTypeTags.class, CEDamageTypeTags.class)) {
            for (var field : owner.getFields()) {
                if (!Modifier.isStatic(field.getModifiers()) || field.getType() != TagKey.class) continue;
                try {
                    TagKey<?> tag = (TagKey<?>) field.get(null);
                    if (tag.registry().equals(Registries.DAMAGE_TYPE)) result.add(tag.location().toString());
                } catch (IllegalAccessException exception) {
                    throw new IllegalStateException("无法读取伤害标签：" + field.getName(), exception);
                }
            }
        }
        result.addAll(loaded);
        // 保留尚未加载或来自其他整合包的标签，允许继续查看和取消选择。
        result.addAll(selected);
        return List.copyOf(result);
    }

    static List<String> selection(String raw) {
        Set<String> result = new LinkedHashSet<>();
        for (String item : raw.split(",")) {
            String id = item.trim();
            if (!id.isEmpty()) result.add(id);
        }
        return List.copyOf(result);
    }

    static JsonArray toJson(Collection<String> selected) {
        JsonArray result = new JsonArray();
        new LinkedHashSet<>(selected).forEach(result::add);
        return result;
    }
}
