package net.shelmarow.combat_evolution.config.screen;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.List;

@OnlyIn(Dist.CLIENT)
final class CEBehaviorGroupsScreen extends CEBehaviorListScreen {
    private final JsonObject document;
    private String selectedStyle = "";

    CEBehaviorGroupsScreen(Screen parent, JsonObject document) {
        super(parent, tr("behavior_groups_title"));
        this.document = document;
    }

    @Override protected Component searchHint() { return tr("search_groups_hint"); }
    @Override protected Component addLabel() { return tr("add_behavior_set"); }
    @Override protected Component emptyHint() { return tr(totalEntries() == 0 ? "groups_empty" : "list_no_matches"); }
    @Override protected int totalEntries() { return CEBehaviorGroupData.entries(document, "combatBehaviors").size(); }
    @Override protected Component filterLabel() { return selectedStyle.isEmpty() ? tr("all_styles") : tr("style_filter", selectedStyle); }

    @Override
    protected void openFilter() {
        List<String> options = new ArrayList<>(List.of(""));
        options.addAll(CEBehaviorGroupData.styles(document));
        minecraft.setScreen(new CEDatapackOptionSelectionScreen(this, tr("style"), options, selectedStyle,
                selected -> { selectedStyle = selected; refreshRows(true); },
                value -> value.isEmpty() ? tr("all_styles") : Component.literal(value), tr("search_styles_hint")));
    }

    @Override
    protected List<Row> collectRows(String query) {
        return CEBehaviorGroupData.groups(document, query, selectedStyle).stream().map(entry -> {
            JsonObject group = entry.value();
            Component label = tr("behavior_group", entry.number());
            return new Row(tr("group_scope", categoryLabel(group), CEBehaviorGroupData.style(group)),
                    tr("group_counts", CEBehaviorGroupData.entries(group, "behaviorRoots").size(),
                            CEDatapackEditorData.stunEventCount(group)), label,
                    () -> minecraft.setScreen(new CEBehaviorGroupScreen(this, document, group, entry.number())),
                    () -> confirmDeletion(tr("remove_group_title", label), tr("remove_group_detail"),
                            () -> CEBehaviorGroupData.remove(document, "combatBehaviors", group)));
        }).toList();
    }

    static Component categoryLabel(JsonObject group) {
        String categories = CEBehaviorGroupData.categories(group);
        return categories.isBlank() ? tr("no_weapon_category") : Component.literal(categories);
    }

    @Override
    protected void addEntry() {
        JsonObject group = CEBehaviorGroupData.addGroup(document);
        minecraft.setScreen(new CEBehaviorGroupScreen(this, document, group,
                CEBehaviorGroupData.entries(document, "combatBehaviors").get(totalEntries() - 1).number()));
    }

    @Override
    protected void addMiddleAction(int x, int y, int width) {
        button(tr("all_behavior_roots"), x, y, width, false,
                () -> minecraft.setScreen(new CEBehaviorRootsOverviewScreen(this, document)));
    }
}
