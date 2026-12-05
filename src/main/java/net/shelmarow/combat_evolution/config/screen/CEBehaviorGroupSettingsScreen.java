package net.shelmarow.combat_evolution.config.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import yesman.epicfight.world.capabilities.item.Style;

@OnlyIn(Dist.CLIENT)
final class CEBehaviorGroupSettingsScreen extends CEBehaviorLayoutScreen {
    private final JsonObject group;
    private final Component groupLabel;

    CEBehaviorGroupSettingsScreen(Screen parent, JsonObject group, Component groupLabel) {
        super(parent, Component.translatable("config.combat_evolution.datapack_group_scope_settings"));
        this.group = group;
        this.groupLabel = groupLabel;
    }

    @Override
    protected int buildContent(int y) {
        y = addHint(groupLabel, y);
        y = addHint(Component.translatable("config.combat_evolution.datapack_group_scope_hint"), y);
        y = addHeading(Component.translatable("config.combat_evolution.datapack_weapon_category"), y);
        y = addHint(CEBehaviorGroupsScreen.categoryLabel(group), y);
        y = addAction(Component.translatable("config.combat_evolution.datapack_choose_group_categories"), y, innerWidth, false, () -> {
            JsonArray categories = CEBehaviorGroupData.writableArray(group, "weaponCategories");
            minecraft.setScreen(new CEDatapackWeaponCategorySelectionScreen(this, categories));
        });
        y = addCategoryGap(y);
        y = addHeading(Component.translatable("config.combat_evolution.datapack_style"), y);
        String style = CEBehaviorGroupData.style(group);
        y = addAction(Component.literal(style), y, innerWidth, false,
                () -> minecraft.setScreen(new CEDatapackOptionSelectionScreen(this,
                        Component.translatable("config.combat_evolution.datapack_style"),
                        Style.ENUM_MANAGER.universalValues().stream().map(Object::toString).sorted().toList(), style,
                        selected -> group.addProperty("style", selected))));
        return y;
    }
}
