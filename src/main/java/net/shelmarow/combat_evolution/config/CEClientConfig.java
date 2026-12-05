package net.shelmarow.combat_evolution.config;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.ForgeConfigSpec;
import net.shelmarow.combat_evolution.client.hud.execution.HUDAlignment;

@OnlyIn(Dist.CLIENT)
public class CEClientConfig {
    public static final ForgeConfigSpec CLIENT_SPEC;
    public static final ForgeConfigSpec.BooleanValue PLAY_CE_MUSIC;
    public static final ForgeConfigSpec.BooleanValue ENABLE_SHADER_RENDERING;
    public static final ForgeConfigSpec.BooleanValue ENABLE_SCREEN_SHAKE;
    public static final ForgeConfigSpec.DoubleValue SCREEN_SHAKE_STRENGTH;
    public static final ForgeConfigSpec.ConfigValue<String> HUD_TYPE;
    public static final ForgeConfigSpec.BooleanValue ICON_DISPLAY;
    public static final ForgeConfigSpec.BooleanValue ASSASSINATION_ICON_DISPLAY;
    public static final ForgeConfigSpec.BooleanValue SHOW_TEXT_DISPLAY;
    public static final ForgeConfigSpec.BooleanValue SHOW_DATAPACK_HELP;

    public static final ForgeConfigSpec.EnumValue<HUDAlignment> ICON_ALIGNMENT;
    public static final ForgeConfigSpec.DoubleValue ICON_X;
    public static final ForgeConfigSpec.DoubleValue ICON_Y;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.push("music");

        PLAY_CE_MUSIC = builder
                .comment("Should CE Music Play (Such as Boss BGM)")
                .define("playCEMusic", true);

        builder.pop();

        builder.push("rendering");

        ENABLE_SHADER_RENDERING = builder
                .comment("Whether to render Combat Evolution shader effects")
                .define("enableShaderRendering", true);

        ENABLE_SCREEN_SHAKE = builder
                .comment("是否启用战斗进化的屏幕晃动效果")
                .define("enableScreenShake", true);

        SCREEN_SHAKE_STRENGTH = builder
                .comment("屏幕晃动的全局强度倍率，设为零时关闭，默认值为一")
                .defineInRange("screenShakeStrength", 1.0D, 0.0D, 2.0D);

        builder.pop();

        builder.push("hud");

        HUD_TYPE = builder
                .comment("The execution HUD type used for rendering, e.g. 'combat_evolution:default'")
                .define("hudType", "combat_evolution:default");

        ICON_DISPLAY = builder
                .comment("Whether to show the icon in the execution HUD")
                .define("iconDisplay", true);

        ASSASSINATION_ICON_DISPLAY = builder
                .comment("Whether to show the icon for available assassinations")
                .define("assassinationIconDisplay", true);

        SHOW_TEXT_DISPLAY = builder
                .comment("Whether to show text display in the execution HUD")
                .define("showTextDisplay", true);

        ICON_ALIGNMENT = builder
                .comment("Icon Alignment")
                .defineEnum("iconAlignment", HUDAlignment.CENTER);

        ICON_X = builder
                .comment("Position X of Execution Icon")
                        .defineInRange("iconX", 30D, -Double.MAX_VALUE, Double.MAX_VALUE);

        ICON_Y = builder
                .comment("Position Y of Execution Icon")
                .defineInRange("iconY", 30D, -Double.MAX_VALUE, Double.MAX_VALUE);

        builder.pop();

        builder.push("datapackEditor");
        SHOW_DATAPACK_HELP = builder
                .comment("是否显示数据包编辑器中的功能说明提示")
                .define("showHelpTooltips", true);
        builder.pop();

        CLIENT_SPEC = builder.build();
    }
}
