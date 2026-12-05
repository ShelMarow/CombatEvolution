package net.shelmarow.combat_evolution.config.screen;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.List;

@OnlyIn(Dist.CLIENT)
final class CEBehaviorGroupScreen extends CEBehaviorListScreen {
    private final JsonObject document;
    private final JsonObject group;
    private final Component groupLabel;
    private String rootKind = "";

    CEBehaviorGroupScreen(Screen parent, JsonObject document, JsonObject group, int number) {
        super(parent, tr("behavior_group", number));
        this.document = document;
        this.group = group;
        this.groupLabel = tr("behavior_group", number);
    }

    @Override
    protected int buildHeader(int y) {
        int buttonY = y + 17;
        int scopeWidth = Math.max(1, (innerWidth - 6) / 2);
        button(tr("group_scope_settings"), innerX, buttonY, scopeWidth, false,
                () -> minecraft.setScreen(new CEBehaviorGroupSettingsScreen(this, group, groupLabel)));
        CEDatapackButton stun = button(tr("counted_section", tr("stun_events"), CEDatapackEditorData.stunEventCount(group)),
                innerX + scopeWidth + 6, buttonY, Math.max(1, innerWidth - scopeWidth - 6), false,
                () -> minecraft.setScreen(new CEStunEventsScreen(this, group, groupLabel)));
        CEDatapackHelp.attach(stun, CEDatapackHelp.text("ui.datapack_stun_events"));
        return buttonY + 27;
    }

    @Override
    protected void renderHeader(GuiGraphics graphics) {
        graphics.drawString(font, clipped(tr("group_scope", CEBehaviorGroupsScreen.categoryLabel(group),
                CEBehaviorGroupData.style(group)), innerWidth), innerX, top + 34, 0xFFAFC6D9);
    }

    @Override protected Component searchHint() { return tr("search_roots_hint"); }
    @Override protected Component addLabel() { return tr("add_root"); }
    @Override protected Component emptyHint() { return tr(totalEntries() == 0 ? "group_roots_empty" : "list_no_matches"); }
    @Override protected int totalEntries() { return CEBehaviorGroupData.entries(group, "behaviorRoots").size(); }
    @Override protected Component filterLabel() { return tr("root_filter." + (rootKind.isEmpty() ? "all" : rootKind)); }

    @Override
    protected void openFilter() {
        minecraft.setScreen(new CEDatapackOptionSelectionScreen(this, tr("root_filter_title"),
                List.of("", "regular", "global"), rootKind,
                selected -> { rootKind = selected; refreshRows(true); },
                value -> tr("root_filter." + (value.isEmpty() ? "all" : value)), tr("option_search_hint")));
    }

    @Override
    protected List<Row> collectRows(String query) {
        return CEBehaviorGroupData.roots(group, query, rootKind).stream().map(entry -> {
            JsonObject root = entry.value();
            Component name = Component.literal(CEBehaviorGroupData.rootName(entry));
            return new Row(name,
                    tr("root_properties_summary", tr("root_kind." + (CEBehaviorGroupData.isGlobal(root) ? "global" : "regular")),
                            CEBehaviorGroupData.text(root, "priority", "1"), CEBehaviorGroupData.text(root, "weight", "1")),
                    tr("root_children_summary", CEBehaviorGroupData.entries(root, "firstBehaviors").size()),
                    () -> minecraft.setScreen(new CEBehaviorRootScreen(this, root, document)),
                    () -> minecraft.setScreen(new ConfirmScreen(confirmed -> {
                        if (confirmed) CEBehaviorGroupData.remove(group, "behaviorRoots", root);
                        minecraft.setScreen(this);
                    }, tr("remove_root_title", name), tr("remove_root_detail"))));
        }).toList();
    }

    @Override
    protected void addEntry() {
        JsonObject root = CEBehaviorGroupData.addRoot(group);
        if (rootKind.equals("global")) root.addProperty("isGlobal", true);
        minecraft.setScreen(new CEBehaviorRootScreen(this, root, document));
    }
}
