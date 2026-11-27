package br.com.futuremc.browser.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client-only MCBrowser settings stored in config/mcbrowser-client.toml. */
public final class BrowserAutoConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.BooleanValue OPEN_LINK_IN_BROWSER = BUILDER.define("openLinkInBrowser", true);
    private static final ModConfigSpec.ConfigValue<String> HOME_PAGE = BUILDER
            .comment("Página inicial. Usada quando o navegador abre sem abas salvas e nos botões de início e nova aba.")
            .define("homePage", "https://www.google.com");
    private static final ModConfigSpec.ConfigValue<String> WIKI_PAGE = BUILDER
            .comment("Página aberta pelo comando /wiki.")
            .define("wikiPage", "https://minecraft.wiki/");
    private static final ModConfigSpec.BooleanValue ASYNC_BROWSER_INPUT = BUILDER.comment("performance").define("asyncBrowserInput", true);
    private static final ModConfigSpec.BooleanValue SAVE_TABS = BUILDER.define("saveTabs", true);
    private static final ModConfigSpec.BooleanValue LIMIT_BROWSER_FRAMERATE = BUILDER.comment("performance").define("limitBrowserFramerate", false);
    private static final ModConfigSpec.IntValue BROWSER_FPS = BUILDER.defineInRange("browserFPS", 60, 1, 240);
    private static final ModConfigSpec.DoubleValue ZOOM_SCALING_FACTOR = BUILDER.defineInRange("zoomScalingFactor", 0.5D, 0.1D, 5.0D);
    private static final ModConfigSpec.BooleanValue SAVE_COOKIES = BUILDER.comment("privacyandsafety; restart required").define("saveCookies", false);
    private static final ModConfigSpec.BooleanValue ENABLE_MEDIA_STREAM = BUILDER.comment("privacyandsafety; restart required").define("enableMediaStream", false);
    private static final ModConfigSpec.BooleanValue ALLOW_DOWNLOADS = BUILDER.comment("privacyandsafety").define("allowDownloads", false);
    private static final ModConfigSpec.BooleanValue KILL_JCEF_HELPER_ON_CLOSE = BUILDER.define("killJcefHelperOnClose", true);
    private static final ModConfigSpec.ConfigValue<String> CUSTOM_SWITCHES = BUILDER.comment("restart required").define("customSwitches", "");
    private static final ModConfigSpec.BooleanValue OPEN_EXTERNAL_APPLICATIONS = BUILDER.comment("privacyandsafety").define("openExternalApplications", false);

    public static final ModConfigSpec SPEC = BUILDER.build();

    public final boolean openLinkInBrowser = OPEN_LINK_IN_BROWSER.get();
    public final String homePage = configured(HOME_PAGE, "https://www.google.com");
    public final String wikiPage = configured(WIKI_PAGE, "https://minecraft.wiki/");
    public final boolean asyncBrowserInput = ASYNC_BROWSER_INPUT.get();
    public final boolean saveTabs = SAVE_TABS.get();
    public final boolean limitBrowserFramerate = LIMIT_BROWSER_FRAMERATE.get();
    public final int browserFPS = BROWSER_FPS.get();
    public final double zoomScalingFactor = ZOOM_SCALING_FACTOR.get();
    public final boolean saveCookies = SAVE_COOKIES.get();
    public final boolean enableMediaStream = ENABLE_MEDIA_STREAM.get();
    public final boolean allowDownloads = ALLOW_DOWNLOADS.get();
    public final boolean killJcefHelperOnClose = KILL_JCEF_HELPER_ON_CLOSE.get();
    public final String customSwitches = CUSTOM_SWITCHES.get();
    public final boolean openExternalApplications = OPEN_EXTERNAL_APPLICATIONS.get();

    private static String configured(ModConfigSpec.ConfigValue<String> value, String fallback) {
        String current = value.get();
        return current == null || current.isBlank() ? fallback : current.trim();
    }
}
