package br.com.futuremc.browser;

import de.keksuccino.rinku.Rinku;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import br.com.futuremc.browser.config.BrowserAutoConfig;
import br.com.futuremc.browser.feature.BrowserFeatureUtil;
import br.com.futuremc.browser.screen.BrowserScreen;
import br.com.futuremc.browser.screen.LinkPromptScreen;
import br.com.futuremc.browser.util.TabHolder;
import br.com.futuremc.browser.util.TabManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.Util;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import java.net.URI;
import java.net.URISyntaxException;
import org.lwjgl.glfw.GLFW;

@Mod(MCBrowser.MOD_ID)
public final class MCBrowser {
    public static final String MOD_ID = "fmcbrowser";
    public static final Logger LOGGER = LogUtils.getLogger();
    public static final KeyMapping BROWSER_KEY = new KeyMapping("key.mcbrowser.open", KeyConflictContext.UNIVERSAL,
        KeyModifier.CONTROL, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_TAB, "key.categories.mcbrowser");

    private static boolean firstOpen = true;
    public static boolean isShuttingDown = false;

    public MCBrowser(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, BrowserAutoConfig.SPEC);
        modBus.addListener(MCBrowser::registerKeys);
        NeoForge.EVENT_BUS.addListener(MCBrowser::registerClientCommands);
        NeoForge.EVENT_BUS.addListener(MCBrowser::onChatLinkClicked);
        NeoForge.EVENT_BUS.addListener(MCBrowser::onLinkedSystemMessage);
        NeoForge.EVENT_BUS.addListener(MCBrowser::onClientTick);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) { event.register(BROWSER_KEY); }

    private static void onClientTick(ClientTickEvent.Post event) {
        while (BROWSER_KEY.consumeClick()) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level != null && minecraft.screen == null) openBrowser();
        }
    }

    public static boolean isBrowserKey(int key, int scan) {
        return BROWSER_KEY.isActiveAndMatches(InputConstants.getKey(key, scan));
    }

    private static void onChatLinkClicked(ScreenEvent.MouseButtonPressed.Pre event) {
        if (!(event.getScreen() instanceof ChatScreen chat) || event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT || Screen.hasShiftDown()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (!getConfig().openLinkInBrowser || !minecraft.options.chatLinks().get()) return;
        Style style = minecraft.gui.getChat().getClickedComponentStyleAt(event.getMouseX(), event.getMouseY());
        if (style == null || style.getClickEvent() == null || style.getClickEvent().getAction() != ClickEvent.Action.OPEN_URL) return;
        try {
            URI uri = Util.parseAndValidateUntrustedUri(style.getClickEvent().getValue());
            if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) return;
            event.setCanceled(true);
            if (minecraft.options.chatLinksPrompt().get()) {
                minecraft.setScreen(new LinkPromptScreen(uri.toString(), confirmed -> {
                    if (confirmed) openChatLink(uri.toString());
                    else minecraft.setScreen(chat);
                }));
            } else {
                openChatLink(uri.toString());
            }
        } catch (URISyntaxException exception) {
            LOGGER.warn("Invalid chat link", exception);
        }
    }

    private static void onLinkedSystemMessage(ClientChatReceivedEvent.System event) {
        String url = findDirectUrl(event.getMessage(), null);
        if (url == null) return;
        try {
            URI uri = Util.parseAndValidateUntrustedUri(url);
            if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) return;
            Minecraft minecraft = Minecraft.getInstance();
            Screen previous = minecraft.screen;
            String target = uri.toString();
            minecraft.execute(() -> {
                if (minecraft.screen instanceof LinkPromptScreen) return;
                minecraft.setScreen(new LinkPromptScreen(target, confirmed -> {
                    if (confirmed) openChatLink(target);
                    else minecraft.setScreen(previous instanceof LinkPromptScreen ? null : previous);
                }));
            });
        } catch (URISyntaxException exception) {
            LOGGER.warn("Link de mensagem do servidor inválido", exception);
        }
    }

    private static final String PROMPT_LINK = "open-prompt";

    private static String findDirectUrl(Component component, String insertion) {
        String marked = component.getStyle().getInsertion();
        if (marked != null) insertion = marked;
        ClickEvent click = component.getStyle().getClickEvent();
        if (PROMPT_LINK.equals(insertion) && click != null && click.getAction() == ClickEvent.Action.OPEN_URL) return click.getValue();
        for (Component child : component.getSiblings()) {
            String url = findDirectUrl(child, insertion);
            if (url != null) return url;
        }
        return null;
    }

    private static void openChatLink(String url) {
        if (!ensureRinkuReady()) return;
        if (TabManager.tabs.isEmpty()) {
            TabManager.tabs.add(new TabHolder(url));
            TabManager.activeTab = 0;
        } else {
            TabManager.activeTab = Math.max(0, Math.min(TabManager.activeTab, TabManager.tabs.size() - 1));
            TabManager.currentBrowser().loadURL(url);
        }
        openBrowser();
    }

    private static void registerClientCommands(RegisterClientCommandsEvent event) {
        for (String command : new String[] {"browser", "br"}) {
            event.getDispatcher().register(Commands.literal(command)
                .executes(context -> { openBrowser(); return 1; })
                .then(Commands.literal("url").then(Commands.argument("url", StringArgumentType.greedyString())
                    .executes(context -> {
                        TabManager.openNewTab(BrowserFeatureUtil.prediffyURL(StringArgumentType.getString(context, "url")));
                        return 1;
                    })))
                .then(Commands.literal("close").executes(context -> { TabManager.reset(); return 1; })));
        }
        event.getDispatcher().register(Commands.literal("wiki").executes(context -> {
            TabManager.openNewTab(getConfig().wikiPage);
            return 1;
        }));
    }

    public static void openBrowser() {
        if (!ensureRinkuReady()) return;
        if (firstOpen) {
            if (getConfig().saveTabs && TabManager.tabs.isEmpty()) TabManager.loadTabsFromJson();
            TabManager.setActiveTab(Math.max(0, TabManager.tabs.size() - 1));
            firstOpen = false;
        }
        if (TabManager.tabs.isEmpty()) {
            TabManager.tabs.add(new TabHolder(BrowserFeatureUtil.prediffyURL(getConfig().homePage)));
        }
        Minecraft.getInstance().execute(() -> Minecraft.getInstance().setScreen(new BrowserScreen()));
    }

    private static boolean ensureRinkuReady() {
        if (Rinku.isInitialized()) return true;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) minecraft.player.displayClientMessage(
            Component.literal(net.minecraft.client.resources.language.I18n.get("fmcbrowser.browser.starting")), false);
        return false;
    }

    public static BrowserAutoConfig getConfig() {
        return new BrowserAutoConfig();
    }

    public static void sendToastMessage(Component title, Component description) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(title.copy().append(": ").append(description), false);
        } else {
            LOGGER.info("{}: {}", title.getString(), description.getString());
        }
    }
}
