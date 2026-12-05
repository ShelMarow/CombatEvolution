package net.shelmarow.combat_evolution.config.screen;

import com.google.gson.JsonObject;
import net.shelmarow.combat_evolution.config.CEClientConfig;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/** 统一编辑器功能说明，避免同名参数在不同条件中显示错误的单位或含义。 */
@OnlyIn(Dist.CLIENT)
final class CEDatapackHelp {
    private static final String PREFIX = "config.combat_evolution.datapack_help.";
    // 弱引用仅跟踪仍被界面持有的控件，切换说明时无需重建页面或丢弃输入。
    private static final Map<AbstractWidget, HelpContent> CONTENT = new WeakHashMap<>();
    private static final Set<CEDatapackButton> TOGGLES = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<Screen, CEDatapackTooltip> POPUPS = new WeakHashMap<>();

    private CEDatapackHelp() { }

    static Component text(String key) {
        return I18n.exists(PREFIX + key) ? Component.translatable(PREFIX + key) : null;
    }

    static Component condition(String id) {
        Component help = text("condition." + id.replace(':', '.'));
        return help != null ? help : Component.translatable(PREFIX + "condition.unknown", id);
    }

    static Component option(String value) {
        if (value.contains(":")) return text("condition." + value.replace(':', '.'));
        return text("event." + value);
    }

    static Component field(JsonObject target, String key) {
        String type = CEBehaviorGroupData.text(target, "type", "");
        if (key.equals("type")) {
            if (type.contains(":")) return condition(type);
            return text("field." + (type.equals("SUCCESS") || type.equals("BLOCKED") || type.equals("MISSED")
                    ? "hitType" : "timeType"));
        }
        if (key.equals("min") || key.equals("max")) {
            if (type.contains("distance")) return text("field.distance_" + key);
            if (type.contains("angle")) return text("field.angle_" + key);
            if (type.endsWith("phase_between") || type.endsWith("attack_level")) return text("field.integer_" + key);
        }
        if (key.equals("interruptedWindow")) {
            return text("field." + (CEBehaviorGroupData.text(target, "interruptType", "TIME").equalsIgnoreCase("LEVEL")
                    ? "interruptedLevels" : "interruptedWindow"));
        }
        return text("field." + key.replace('.', '_'));
    }

    static Component label(Component label) {
        if (!(label.getContents() instanceof TranslatableContents contents)) return null;
        String key = contents.getKey();
        String base = "config.combat_evolution.";
        if (!key.startsWith(base)) return null;
        String suffix = key.substring(base.length());
        if (suffix.equals("datapack_counted_section") && contents.getArgs().length > 0
                && contents.getArgs()[0] instanceof Component section) {
            Component help = label(section);
            if (help != null) return help;
        }
        if (suffix.startsWith("datapack_field.")) return text("field." + suffix.substring("datapack_field.".length()));
        if (suffix.startsWith("datapack_behavior_type.")) return text("behavior." + suffix.substring("datapack_behavior_type.".length()));
        if (suffix.startsWith("datapack_condition.")) return text("condition." + suffix.substring("datapack_condition.".length()));
        if (suffix.startsWith("datapack_event_key.")) return text("event." + suffix.substring("datapack_event_key.".length()));
        return text("ui." + suffix);
    }

    static boolean enabled() {
        return CEClientConfig.SHOW_DATAPACK_HELP.get();
    }

    static void attach(AbstractWidget widget, Component help) {
        validation(widget, help, null);
    }

    static void validation(AbstractWidget widget, Component help, Component error) {
        if (help == null && error == null) CONTENT.remove(widget);
        else CONTENT.put(widget, new HelpContent(help, error));
        // 原版提示由控件自动提交；编辑器统一在页面裁剪结束后绘制自定义浮层。
        widget.setTooltip(null);
    }

    static void hint(AbstractWidget widget, Component hint) {
        validation(widget, null, hint);
    }

    private static Component content(HelpContent entry) {
        return entry.error == null ? (enabled() ? entry.help : null)
                : entry.error.copy().append(enabled() && entry.help != null
                ? Component.literal("\n").append(entry.help) : Component.empty());
    }

    static int toggleWidth(int panelWidth) {
        return Math.max(1, Math.min(86, panelWidth / 3));
    }

    private static Component toggleLabel() {
        return Component.translatable(PREFIX + "toggle", Component.translatable("config.combat_evolution." + (enabled() ? "on" : "off")));
    }

    static CEDatapackButton toggle(int left, int top, int panelWidth) {
        int buttonWidth = toggleWidth(panelWidth);
        CEDatapackButton button = new CEDatapackButton(left + panelWidth - buttonWidth - 10, top + 4, buttonWidth, 18,
                toggleLabel(),
                enabled(), () -> {
            CEClientConfig.SHOW_DATAPACK_HELP.set(!enabled());
            CEClientConfig.CLIENT_SPEC.save();
            POPUPS.values().forEach(CEDatapackTooltip::clear);
            TOGGLES.forEach(toggle -> {
                toggle.setMessage(toggleLabel());
                toggle.setPrimary(enabled());
            });
        });
        TOGGLES.add(button);
        return button;
    }

    static void drawTitle(GuiGraphics graphics, Font font, Component title, int left, int panelWidth, int y) {
        int available = Math.max(1, panelWidth - toggleWidth(panelWidth) - 36);
        graphics.drawCenteredString(font, font.plainSubstrByWidth(title.getString(), available),
                left + 12 + available / 2, y, 0xFFF1F5F9);
    }

    static Component withTitle(Component title, Component help) {
        return help == null ? null : title.copy().append("\n").append(help);
    }

    private record HelpContent(Component help, Component error) { }

    static void render(Screen screen, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        render(screen, graphics, font, mouseX, mouseY, null, false, widget -> true);
    }

    static void render(Screen screen, GuiGraphics graphics, Font font, int mouseX, int mouseY,
                       Component areaHelp, boolean always, Predicate<AbstractWidget> allowed) {
        Component help = always || enabled() ? areaHelp : null;
        // 后加入的控件处于上层；裁剪区域外的控件不参与悬停判定。
        var children = screen.children();
        for (int index = children.size() - 1; index >= 0; index--) {
            if (children.get(index) instanceof AbstractWidget widget && widget.visible
                    && widget.isMouseOver(mouseX, mouseY) && allowed.test(widget)) {
                HelpContent entry = CONTENT.get(widget);
                if (entry != null) help = content(entry);
                break;
            }
        }
        POPUPS.computeIfAbsent(screen, ignored -> new CEDatapackTooltip())
                .render(graphics, font, help, mouseX, mouseY, screen.width, screen.height);
    }
}
