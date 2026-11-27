package br.com.futuremc.browser.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import br.com.futuremc.browser.MCBrowser;
import br.com.futuremc.browser.feature.BrowserFeatureUtil;
import br.com.futuremc.browser.util.BrowserImpl;
import br.com.futuremc.browser.util.ImageClipboard;
import br.com.futuremc.browser.util.TabHolder;
import br.com.futuremc.browser.util.TabManager;
import de.keksuccino.rinku.RinkuBrowserTextureBlitter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.win32.StdCallLibrary;
import org.cef.handler.CefJSDialogHandler.JSDialogType;
import org.cef.browser.CefFrame;
import org.cef.callback.CefContextMenuParams.EditStateFlags;
import org.cef.handler.CefMediaAccessPermissionTypes;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Multiple independent Rinku windows over the game, in GUI coordinates. */
public final class BrowserScreen extends Screen {
    private static final int TITLE = 22;
    private static final int TABBAR = 0;
    private static final int TOOLBAR = 26;
    private static final int BORDER = 3;
    private static final int FOOTER = 16;
    private static final int TAB_WIDTH = 100;
    private static final int TAB_TOP = 6;
    private static final int TAB_BUTTON_SIZE = 15;
    private static final int TAB_BUTTON_Y = TITLE - TAB_BUTTON_SIZE;
    private static final int MIN_WIDTH = 330;
    private static final int MIN_HEIGHT = 140;
    private static final List<BrowserWindow> WINDOWS = new ArrayList<>();
    private static BrowserWindow active;
    private BrowserWindow dragging;
    private BrowserWindow mouseCapture;
    private BrowserWindow addressCapture;
    private int addressAnchor;
    private long lastAddressClick;
    private double lastAddressClickX;
    private BrowserWindow lastAddressWindow;
    private BrowserWindow lastTitleWindow;
    private long lastTitleClick;
    private double lastTitleClickX, lastTitleClickY;
    private boolean resizing;
    private double dragStartX, dragStartY;
    private int initialX, initialY, initialWidth, initialHeight;
    private long handCursor, textCursor;
    private boolean cursorInPage;
    private long resizeCursor;
    private static final int MENU_WIDTH = 150;
    private static final int MENU_ROW = 20;
    private record MenuItem(String action, String label, boolean enabled) { }
    private record AddressMenu(BrowserWindow window, int x, int y) { }
    private AddressMenu addressMenu;
    private BrowserWindow tabMenu;
    private int tabMenuScroll;
    private static final int TAB_MENU_ROW = 20;

    public BrowserScreen() { super(Component.literal("MCBrowser")); }

    private static final class BrowserWindow {
        final List<TabHolder> tabs = new ArrayList<>();
        TabHolder tab;
        int x, y, width, height;
        int restoreX, restoreY, restoreWidth, restoreHeight;
        boolean maximized;
        EditBox address;
        boolean addressEditing;
        EditBox prompt;
        BrowserImpl.Dialog shownDialog;

        BrowserWindow(TabHolder tab, int x, int y, int width, int height) {
            this.tab = tab;
            this.tabs.add(tab);
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        int pageX() { return x + BORDER; }
        int pageY() { return y + TITLE + TABBAR + TOOLBAR; }
        int pageWidth() { return Math.max(1, width - BORDER * 2); }
        int pageHeight() { return Math.max(1, height - TITLE - TABBAR - TOOLBAR - FOOTER); }
        boolean contains(double mx, double my) { return mx >= x && my >= y && mx < x + width && my < y + height; }
        boolean inPage(double mx, double my) { return mx >= pageX() && mx < pageX() + pageWidth() && my >= pageY() && my < pageY() + pageHeight(); }
        int localX(double mx) { return (int) ((mx - pageX()) * Minecraft.getInstance().getWindow().getGuiScale()); }
        int localY(double my) { return (int) ((my - pageY()) * Minecraft.getInstance().getWindow().getGuiScale()); }
        void resizeBrowser() {
            double scale = Minecraft.getInstance().getWindow().getGuiScale();
            tab.browser().resize(Math.max(1, (int) (pageWidth() * scale)), Math.max(1, (int) (pageHeight() * scale)));
        }
    }

    @Override
    protected void init() {
        for (BrowserWindow window : WINDOWS) {
            window.tabs.removeIf(tab -> !TabManager.tabs.contains(tab));
            if (!window.tabs.isEmpty() && !window.tabs.contains(window.tab)) window.tab = window.tabs.get(0);
        }
        WINDOWS.removeIf(window -> window.tabs.isEmpty());
        if (!WINDOWS.contains(active)) active = null;
        for (TabHolder tab : TabManager.tabs) {
            if (WINDOWS.stream().noneMatch(window -> window.tabs.contains(tab))) {
                int w = Math.max(1, Math.min(Math.max(MIN_WIDTH, width * 75 / 100), width - 12));
                int h = Math.max(1, Math.min(Math.max(MIN_HEIGHT, height * 90 / 100), height - 12));
                int offset = (WINDOWS.size() % 6) * 20;
                WINDOWS.add(new BrowserWindow(tab, Math.max(0, (width - w) / 2 + offset / 2), Math.max(0, (height - h) / 2 + offset / 2), w, h));
            }
        }
        for (BrowserWindow window : WINDOWS) {
            if (window.maximized) { window.x = 0; window.y = 0; window.width = width; window.height = height; }
            clamp(window);
            window.address = new EditBox(font, 0, 0, 100, 16, Component.literal(net.minecraft.client.resources.language.I18n.get("fmcbrowser.address.label")));
            window.address.setMaxLength(2048);
            window.address.setBordered(false);
            window.address.setTextShadow(false);
            window.address.setTextColor(0x191C20);
            String url = window.tab.url();
            showUrl(window.address, url);
            window.addressEditing = false;
            placeAddress(window);
            window.resizeBrowser();
        }
        if (!TabManager.tabs.isEmpty()) {
            TabHolder selected = TabManager.tabs.get(Math.min(TabManager.activeTab, TabManager.tabs.size() - 1));
            WINDOWS.stream().filter(window -> window.tabs.contains(selected)).findFirst().ifPresent(window -> {
                window.tab = selected;
                window.resizeBrowser();
                activate(window);
            });
        }
    }

    private void clamp(BrowserWindow window) {
        window.width = Math.max(1, Math.min(window.width, width));
        window.height = Math.max(1, Math.min(window.height, height));
        window.x = Math.max(0, Math.min(window.x, width - window.width));
        window.y = Math.max(0, Math.min(window.y, height - window.height));
    }

    private void placeAddress(BrowserWindow window) {
        window.address.setX(window.x + 90);
        window.address.setY(window.y + TITLE + TABBAR + 9);
        window.address.setWidth(Math.max(10, window.width - 119));
    }

    private void activate(BrowserWindow window) {
        if (active != null && active != window && active.address != null) {
            active.address.setFocused(false);
            active.addressEditing = false;
            active.address.moveCursorToStart(false);
            active.tab.browser().setFocus(false);
        }
        active = window;
        WINDOWS.remove(window);
        WINDOWS.add(window);
        TabManager.setActiveTab(TabManager.tabs.indexOf(window.tab));
    }

    private void cycleWindow(boolean backwards) {
        if (WINDOWS.size() < 2) return;
        int index = backwards ? WINDOWS.size() - 2 : 0;
        activate(WINDOWS.get(index));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (active != null && active.tab.browser().mediaPermission() != null) addressMenu = null;
        for (BrowserWindow window : WINDOWS) drawWindow(graphics, window, mouseX, mouseY, partialTick);
        if (addressMenu != null) drawAddressMenu(graphics, mouseX, mouseY);
        else if (active != null && active.tab.browser().dialog() == null && active.tab.browser().mediaPermission() == null) drawContextMenu(graphics, active, mouseX, mouseY);
        if (tabMenu != null) drawTabMenu(graphics, mouseX, mouseY);
        updateCursor(mouseX, mouseY);
        if (tabMenu != null || addressMenu != null || (active != null && active.tab.browser().contextMenu() != null)) return;
        for (int i = WINDOWS.size() - 1; i >= 0; i--) {
            BrowserWindow window = WINDOWS.get(i);
            if (window.contains(mouseX, mouseY)) {
                String tooltip = window.tab.browser().dialog() == null && window.tab.browser().mediaPermission() == null ? tooltipAt(window, mouseX, mouseY) : null;
                if (tooltip != null) graphics.renderTooltip(font, Component.literal(tooltip), mouseX, mouseY);
                break;
            }
        }
    }

    private void updateCursor(int x, int y) {
        long windowHandle = Minecraft.getInstance().getWindow().getWindow();
        if (handCursor == 0) handCursor = GLFW.glfwCreateStandardCursor(GLFW.GLFW_HAND_CURSOR);
        if (textCursor == 0) textCursor = GLFW.glfwCreateStandardCursor(GLFW.GLFW_IBEAM_CURSOR);
        if (resizeCursor == 0) resizeCursor = GLFW.glfwCreateStandardCursor(GLFW.GLFW_RESIZE_NWSE_CURSOR);
        long cursor = 0;
        boolean inPage = false;
        if (tabMenu != null && tabMenuContains(tabMenu, x, y)) {
            cursor = handCursor;
        } else if (dragging != null) {
            if (resizing) cursor = resizeCursor;
            else if (Platform.isWindows()) {
                GLFW.glfwSetCursor(windowHandle, 0);
                NativeCursor.set(false);
                cursorInPage = false;
                return;
            } else cursor = handCursor;
        } else if ((addressMenu != null && addressMenuHit(x, y) >= 0) || (active != null && active.tab.browser().contextMenu() != null && contextMenuHit(active, x, y) >= 0)) {
            cursor = handCursor;
        } else if (addressCapture != null) {
            cursor = textCursor;
        } else {
            for (int i = WINDOWS.size() - 1; i >= 0; i--) {
                BrowserWindow w = WINDOWS.get(i);
                if (!w.contains(x, y)) continue;
                BrowserImpl.Dialog dialog = w.tab.browser().dialog();
                if (dialog != null) {
                    int dx = dialogX(w), dy = dialogY(w, dialog), dw = dialogWidth(w), by = dy + dialogHeight(dialog) - 23;
                    if (hit(x, y, dx + dw - 62, by, 52, 16) ||
                            (dialog.type() != JSDialogType.JSDIALOGTYPE_ALERT && hit(x, y, dx + dw - 124, by, 56, 16))) cursor = handCursor;
                    else if (dialog.type() == JSDialogType.JSDIALOGTYPE_PROMPT && hit(x, y, dx + 12, dy + 77, dw - 24, 18)) cursor = textCursor;
                } else if (w.tab.browser().mediaPermission() != null) {
                    int dx = dialogX(w), dy = mediaY(w), dw = dialogWidth(w);
                    if (hit(x, y, dx + dw - 134, dy + 106, 124, 16)) cursor = handCursor;
                } else if (w.inPage(x, y)) {
                    BrowserImpl.LoadError error = w.tab.browser().loadError();
                    if (error == null) inPage = true;
                    else {
                        int center = w.pageX() + w.pageWidth() / 2;
                        int errorY = w.pageY() + Math.max(18, w.pageHeight() / 2 - 50);
                        if (hit(x, y, center - 46, errorY + 68, 92, 20)) cursor = handCursor;
                    }
                } else if (overResize(w, x, y)) {
                    cursor = resizeCursor;
                } else if (hit(x, y, w.x + 88, w.y + TITLE + TABBAR + 4, w.width - 115, 18)) {
                    cursor = textCursor;
                } else if (tooltipAt(w, x, y) != null ||
                        hit(x, y, tabStartX(w), w.y + TAB_TOP, visibleTabCount(w) * tabWidth(w), TITLE - TAB_TOP)) {
                    cursor = handCursor;
                }
                break;
            }
        }
        if (!inPage || !cursorInPage) GLFW.glfwSetCursor(windowHandle, cursor);
        cursorInPage = inPage;
    }

    private boolean overResize(BrowserWindow w, double x, double y) {
        return hit(x, y, w.x + w.width - 20, w.y + w.height - FOOTER, 20, FOOTER);
    }

    private interface WindowsCursorApi extends StdCallLibrary {
        Pointer LoadCursorW(Pointer instance, Pointer cursorName);
        Pointer SetCursor(Pointer cursor);
    }

    private static final class NativeCursor {
        private static final WindowsCursorApi API = Native.load("user32", WindowsCursorApi.class);
        private static final Pointer MOVE = API.LoadCursorW(null, Pointer.createConstant(32646)); // IDC_SIZEALL
        private static final Pointer RESIZE = API.LoadCursorW(null, Pointer.createConstant(32642)); // IDC_SIZENWSE

        static void set(boolean resizing) {
            Pointer cursor = resizing ? RESIZE : MOVE;
            if (cursor != null) API.SetCursor(cursor);
        }
    }
    private List<MenuItem> menuItems(BrowserWindow w, BrowserImpl.ContextMenu menu) {
        List<MenuItem> items = new ArrayList<>();
        String link = menu.link();
        String selection = menu.selection();
        int flags = menu.editFlags();
        if (link != null && !link.isBlank()) {
            boolean webLink = link.startsWith("http://") || link.startsWith("https://");
            items.add(new MenuItem("open", net.minecraft.client.resources.language.I18n.get("fmcbrowser.menu.open_link_new_tab"), webLink));
            items.add(new MenuItem("openWindow", net.minecraft.client.resources.language.I18n.get("fmcbrowser.menu.open_link_new_window"), webLink));
            items.add(new MenuItem("copyLink", net.minecraft.client.resources.language.I18n.get("fmcbrowser.menu.copy_link"), true));
        }
        String image = menu.image();
        if (image != null && !image.isBlank()) {
            boolean available = image.startsWith("http://") || image.startsWith("https://") || image.startsWith("data:") || image.startsWith("blob:");
            boolean copyable = !image.startsWith("blob:") && available;
            items.add(new MenuItem("openImage", net.minecraft.client.resources.language.I18n.get("fmcbrowser.menu.open_image_new_tab"), available));
            items.add(new MenuItem("saveImage", net.minecraft.client.resources.language.I18n.get("fmcbrowser.menu.save_image"), available));
            items.add(new MenuItem("copyImage", net.minecraft.client.resources.language.I18n.get("fmcbrowser.menu.copy_image"), copyable));
            items.add(new MenuItem("copyImageLink", net.minecraft.client.resources.language.I18n.get("fmcbrowser.menu.copy_image_link"), true));
        }
        if (menu.editable()) {
            items.add(new MenuItem("undo", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.undo"), (flags & EditStateFlags.CM_EDITFLAG_CAN_UNDO) != 0));
            items.add(new MenuItem("redo", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.redo"), (flags & EditStateFlags.CM_EDITFLAG_CAN_REDO) != 0));
            items.add(new MenuItem("cut", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.cut"), (flags & EditStateFlags.CM_EDITFLAG_CAN_CUT) != 0));
            items.add(new MenuItem("copy", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.copy"), (flags & EditStateFlags.CM_EDITFLAG_CAN_COPY) != 0));
            items.add(new MenuItem("paste", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.paste"), (flags & EditStateFlags.CM_EDITFLAG_CAN_PASTE) != 0));
            items.add(new MenuItem("delete", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.delete"), (flags & EditStateFlags.CM_EDITFLAG_CAN_DELETE) != 0));
            items.add(new MenuItem("selectAll", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.select_all"), (flags & EditStateFlags.CM_EDITFLAG_CAN_SELECT_ALL) != 0));
        } else if (selection != null && !selection.isBlank()) {
            items.add(new MenuItem("copy", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.copy"), true));
            items.add(new MenuItem("search", net.minecraft.client.resources.language.I18n.get("fmcbrowser.menu.search_selection"), true));
        } else if ((link == null || link.isBlank()) && (image == null || image.isBlank())) {
            items.add(new MenuItem("back", net.minecraft.client.resources.language.I18n.get("fmcbrowser.navigation.back"), w.tab.browser().canGoBack()));
            items.add(new MenuItem("forward", net.minecraft.client.resources.language.I18n.get("fmcbrowser.navigation.forward"), w.tab.browser().canGoForward()));
            items.add(new MenuItem("reload", net.minecraft.client.resources.language.I18n.get("fmcbrowser.navigation.reload"), true));
            items.add(new MenuItem("copyPage", net.minecraft.client.resources.language.I18n.get("fmcbrowser.menu.copy_page_address"), true));
        }
        return items;
    }

    private List<MenuItem> addressMenuItems(BrowserWindow w) {
        boolean selected = !w.address.getHighlighted().isEmpty();
        boolean hasText = !w.address.getValue().isEmpty();
        String clipboard = Minecraft.getInstance().keyboardHandler.getClipboard();
        boolean canPaste = clipboard != null && !clipboard.isEmpty();
        return List.of(new MenuItem("cut", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.cut"), selected), new MenuItem("copy", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.copy"), selected),
                new MenuItem("paste", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.paste"), canPaste), new MenuItem("pasteGo", net.minecraft.client.resources.language.I18n.get("fmcbrowser.menu.paste_and_go"), canPaste),
                new MenuItem("delete", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.delete"), selected), new MenuItem("selectAll", net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.select_all"), hasText));
    }

    private int addressMenuX() { return Math.max(0, Math.min(addressMenu.x(), width - MENU_WIDTH)); }
    private int addressMenuY() { return Math.max(0, Math.min(addressMenu.y(), height - addressMenuItems(addressMenu.window()).size() * MENU_ROW - 4)); }
    private int addressMenuHit(int x, int y) {
        if (addressMenu == null) return -1;
        int left = addressMenuX(), top = addressMenuY(), count = addressMenuItems(addressMenu.window()).size();
        if (!hit(x, y, left + 2, top + 2, MENU_WIDTH - 4, count * MENU_ROW)) return -1;
        return (y - top - 2) / MENU_ROW;
    }
    private void drawAddressMenu(GuiGraphics g, int mouseX, int mouseY) {
        List<MenuItem> items = addressMenuItems(addressMenu.window());
        drawMenu(g, addressMenuX(), addressMenuY(), items, addressMenuHit(mouseX, mouseY));
    }
    private void runAddressAction(BrowserWindow w, MenuItem item) {
        EditBox box = w.address;
        String selected = box.getHighlighted();
        switch (item.action()) {
            case "copy" -> Minecraft.getInstance().keyboardHandler.setClipboard(selected);
            case "cut" -> { Minecraft.getInstance().keyboardHandler.setClipboard(selected); box.insertText(""); }
            case "paste" -> box.insertText(Minecraft.getInstance().keyboardHandler.getClipboard());
            case "pasteGo" -> { box.setValue(Minecraft.getInstance().keyboardHandler.getClipboard()); navigate(w); }
            case "delete" -> box.insertText("");
            case "selectAll" -> { box.moveCursorToEnd(false); box.setHighlightPos(0); }
        }
    }

    private int menuX(BrowserWindow w, BrowserImpl.ContextMenu menu) {
        int x = w.pageX() + (int) (menu.x() / Minecraft.getInstance().getWindow().getGuiScale());
        return Math.max(0, Math.min(x, width - MENU_WIDTH));
    }
    private int menuY(BrowserWindow w, BrowserImpl.ContextMenu menu) {
        int y = w.pageY() + (int) (menu.y() / Minecraft.getInstance().getWindow().getGuiScale());
        return Math.max(0, Math.min(y, height - menuItems(w, menu).size() * MENU_ROW - 4));
    }
    private int contextMenuHit(BrowserWindow w, int x, int y) {
        BrowserImpl.ContextMenu menu = w.tab.browser().contextMenu();
        if (menu == null) return -1;
        int left = menuX(w, menu), top = menuY(w, menu), count = menuItems(w, menu).size();
        if (!hit(x, y, left + 2, top + 2, MENU_WIDTH - 4, count * MENU_ROW)) return -1;
        return (y - top - 2) / MENU_ROW;
    }
    private void drawContextMenu(GuiGraphics g, BrowserWindow w, int mouseX, int mouseY) {
        BrowserImpl.ContextMenu menu = w.tab.browser().contextMenu();
        if (menu == null) return;
        List<MenuItem> items = menuItems(w, menu);
        drawMenu(g, menuX(w, menu), menuY(w, menu), items, contextMenuHit(w, mouseX, mouseY));
    }
    private void drawMenu(GuiGraphics g, int x, int y, List<MenuItem> items, int hovered) {
        int h = items.size() * MENU_ROW + 4;
        g.fill(x + 3, y + 3, x + MENU_WIDTH + 3, y + h + 3, 0x70000000);
        g.fill(x, y, x + MENU_WIDTH, y + h, 0xFF14171A);
        g.fill(x + 1, y + 1, x + MENU_WIDTH - 1, y + h - 1, 0xFF292E32);
        for (int i = 0; i < items.size(); i++) {
            MenuItem item = items.get(i);
            int iy = y + 2 + i * MENU_ROW;
            if (i == hovered && item.enabled()) g.fill(x + 2, iy, x + MENU_WIDTH - 2, iy + MENU_ROW, 0xFF515B60);
            g.drawString(font, item.label(), x + 7, iy + 6, item.enabled() ? 0xFFF4F4F4 : 0xFF85898C, false);
        }
    }

    private void runMenuAction(BrowserWindow w, BrowserImpl.ContextMenu menu, MenuItem item) {
        BrowserImpl browser = w.tab.browser();
        CefFrame frame = menu.frameId() == null ? null : browser.getFrameByIdentifier(menu.frameId());
        switch (item.action()) {
            case "open" -> addTab(w, menu.link());
            case "openWindow" -> TabManager.openNewTab(menu.link());
            case "copyLink" -> Minecraft.getInstance().keyboardHandler.setClipboard(menu.link());
            case "openImage" -> addTab(w, menu.image());
            case "saveImage" -> browser.startDownload(menu.image());
            case "copyImage" -> ImageClipboard.copy(menu.image());
            case "copyImageLink" -> Minecraft.getInstance().keyboardHandler.setClipboard(menu.image());
            case "copyPage" -> Minecraft.getInstance().keyboardHandler.setClipboard(w.tab.url());
            case "search" -> addTab(w, "https://www.google.com/search?q=" + URLEncoder.encode(menu.selection(), StandardCharsets.UTF_8));
            case "back" -> browser.goBack();
            case "forward" -> browser.goForward();
            case "reload" -> browser.retry();
            case "copy" -> { if (frame != null && frame.isValid()) frame.copy(); }
            case "cut" -> { if (frame != null && frame.isValid()) frame.cut(); }
            case "paste" -> { if (frame != null && frame.isValid()) frame.paste(); }
            case "undo" -> { if (frame != null && frame.isValid()) frame.undo(); }
            case "redo" -> { if (frame != null && frame.isValid()) frame.redo(); }
            case "delete" -> { if (frame != null && frame.isValid()) frame.delete(); }
            case "selectAll" -> { if (frame != null && frame.isValid()) frame.selectAll(); }
        }
    }

    @Override
    public void removed() {
        addressMenu = null;
        tabMenu = null;
        for (BrowserWindow w : WINDOWS) w.tab.browser().clearContextMenu();
        GLFW.glfwSetCursor(Minecraft.getInstance().getWindow().getWindow(), 0);
        if (handCursor != 0) GLFW.glfwDestroyCursor(handCursor);
        if (textCursor != 0) GLFW.glfwDestroyCursor(textCursor);
        if (resizeCursor != 0) GLFW.glfwDestroyCursor(resizeCursor);
        handCursor = textCursor = resizeCursor = 0;
        cursorInPage = false;
        super.removed();
    }

    private void drawWindow(GuiGraphics graphics, BrowserWindow w, int mouseX, int mouseY, float partialTick) {
        graphics.fill(w.x + 3, w.y + 3, w.x + w.width + 3, w.y + w.height + 3, 0x70000000);
        graphics.fill(w.x, w.y, w.x + w.width, w.y + w.height, 0xFF111317);
        graphics.fill(w.x + 1, w.y + 1, w.x + w.width - 1, w.y + w.height - 1, 0xFF373B42);
        graphics.fill(w.x + 2, w.y + 2, w.x + w.width - 2, w.y + TITLE, w == active ? 0xFF52605B : 0xFF353A3D);
        ResourceLocation compass = ResourceLocation.fromNamespaceAndPath("mcbrowser", "textures/gui/pixelarticons/compass.png");
        graphics.blit(compass, w.x + 8, w.y + 4, 14, 14, 0F, 0F, 24, 24, 24, 24);
        int titleX = w.x + 27;
        graphics.drawString(font, net.minecraft.client.resources.language.I18n.get("fmcbrowser.browser.title"), titleX, w.y + 7, 0xFFF5F5F5, false);
        int externalLeft = externalButtonLeft(w);
        graphics.fill(externalLeft, w.y + 3, w.x + w.width - 68, w.y + 20, 0xFF51575C);
        ResourceLocation externalIcon = ResourceLocation.fromNamespaceAndPath("mcbrowser", "textures/gui/pixelarticons/external-link.png");
        graphics.blit(externalIcon, externalLeft + 5, w.y + 5, 12, 12, 0F, 0F, 24, 24, 24, 24);
        graphics.drawString(font, net.minecraft.client.resources.language.I18n.get("fmcbrowser.browser.external"), externalLeft + 21, w.y + 7, 0xFFFFFFFF, false);
        drawIconButton(graphics, w.x + w.width - 65, w.y + 3, "plus", false);
        drawIconButton(graphics, w.x + w.width - 44, w.y + 3, w.maximized ? "collapse" : "expand", false);
        drawIconButton(graphics, w.x + w.width - 23, w.y + 3, "close", true);
        int start = firstVisibleTab(w);
        int count = visibleTabCount(w);
        int tabWidth = tabWidth(w);
        for (int i = 0; i < count; i++) {
            int index = start + i;
            int tx = tabStartX(w) + i * tabWidth;
            boolean selected = w.tabs.get(index) == w.tab;
            graphics.fill(tx, w.y + TAB_TOP, tx + tabWidth - 1, w.y + TITLE, selected ? 0xFF2B2E33 : 0xFF808388);
            graphics.enableScissor(tx + 3, w.y + TAB_TOP, tx + tabWidth - 17, w.y + TITLE);
            TabHolder tab = w.tabs.get(index);
            boolean loading = tab.isLoading() && tabWidth >= 46;
            int tabTitleX = tx + (loading ? 4 : 7);
            if (loading) {
                ResourceLocation spinner = ResourceLocation.fromNamespaceAndPath("mcbrowser", "textures/gui/pixelarticons/loader.png");
                graphics.pose().pushPose();
                graphics.pose().translate(tabTitleX + 6, w.y + 14, 0);
                graphics.pose().mulPose(Axis.ZP.rotationDegrees((Util.getMillis() % 1000L) * 0.36F));
                graphics.blit(spinner, -6, -6, 12, 12, 0F, 0F, 24, 24, 24, 24);
                graphics.pose().popPose();
                tabTitleX += 15;
            }
            String title = tabTitle(tab);
            int maxWidth = Math.max(0, tx + tabWidth - 17 - tabTitleX);
            if (font.width(title) > maxWidth) title = maxWidth < font.width("...") ? "" : font.plainSubstrByWidth(title, maxWidth - font.width("...")) + "...";
            graphics.drawString(font, title, tabTitleX, w.y + 10, 0xFFF5F5F5, false);
            graphics.disableScissor();
            int closeX = tx + tabWidth - 17;
            int closeY = w.y + TAB_BUTTON_Y;
            graphics.fill(closeX, closeY, closeX + TAB_BUTTON_SIZE, closeY + TAB_BUTTON_SIZE, 0xFF51575C);
            ResourceLocation closeIcon = ResourceLocation.fromNamespaceAndPath("mcbrowser", "textures/gui/pixelarticons/close.png");
            graphics.blit(closeIcon, closeX + 1, closeY + 1, 13, 13, 0F, 0F, 24, 24, 24, 24);
        }
        drawIconButton(graphics, tabStartX(w) + count * tabWidth, w.y + TAB_BUTTON_Y, "plus", false, TAB_BUTTON_SIZE);
        if (hasHiddenTabs(w)) {
            int bx = tabMenuButtonX(w), by = w.y + TAB_BUTTON_Y;
            graphics.fill(bx, by, bx + TAB_BUTTON_SIZE, by + TAB_BUTTON_SIZE, 0xFF51575C);
            for (int i = 0; i < 4; i++) graphics.fill(bx + 4 + i, by + 5 + i, bx + 11 - i, by + 6 + i, 0xFFFFFFFF);
        }
        int barY = w.y + TITLE + TABBAR;
        graphics.fill(w.x + 2, barY, w.x + w.width - 2, barY + TOOLBAR, 0xFF2B2E33);
        drawIconButton(graphics, w.x + 5, barY + 4, "home", false);
        drawIconButton(graphics, w.x + 25, barY + 4, "arrow-left", false);
        drawIconButton(graphics, w.x + 45, barY + 4, "arrow-right", false);
        drawIconButton(graphics, w.x + 65, barY + 4, "reload", false);
        graphics.fill(w.x + 88, barY + 4, w.x + w.width - 27, barY + 22, 0xFFF7F8F8);
        drawIconButton(graphics, w.x + w.width - 23, barY + 4, "corner-down-left", false);
        graphics.flush();

        BrowserImpl browser = w.tab.browser();
        // Text already drawn by a window behind writes depth. This blit is immediate and would
        // leave those glyphs on top of a page that loaded fine unless depth testing is off.
        RenderSystem.disableDepthTest();
        RinkuBrowserTextureBlitter.blit(graphics, browser, w.pageX(), w.pageY(), w.pageWidth(), w.pageHeight());
        RenderSystem.enableDepthTest();
        graphics.flush();
        if (browser.loadError() != null) drawLoadError(graphics, w, browser.loadError());
        if (!w.addressEditing) {
            String url = w.tab.url();
            if (url != null && !url.equals(w.address.getValue())) showUrl(w.address, url);
        }
        w.address.render(graphics, mouseX, mouseY, partialTick);
        graphics.fill(w.x + 3, w.y + w.height - FOOTER, w.x + w.width - 3, w.y + w.height - 3, 0xFF292E32);
        int gx = w.x + w.width - 18, gy = w.y + w.height - 15;
        graphics.fill(gx, gy, gx + 14, gy + 12, 0xFF59656B);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j <= i; j++) graphics.fill(gx + 10 - j * 3, gy + 3 + i * 3, gx + 12 - j * 3, gy + 5 + i * 3, 0xFFF4F6F6);
        }
        BrowserImpl.Dialog dialog = browser.dialog();
        if (dialog != null) drawDialog(graphics, w, dialog, mouseX, mouseY, partialTick);
        else if (browser.mediaPermission() != null) drawMediaPermission(graphics, w, browser.mediaPermission());
        graphics.flush();
    }

    private static void showUrl(EditBox address, String url) {
        address.setValue(url == null ? "" : url);
        address.moveCursorToStart(false);
    }

    private int dialogWidth(BrowserWindow w) { return Math.min(340, Math.max(180, w.width - 20)); }
    private int dialogHeight(BrowserImpl.Dialog dialog) { return dialog.type() == JSDialogType.JSDIALOGTYPE_PROMPT ? 130 : 108; }
    private int dialogX(BrowserWindow w) { return w.x + (w.width - dialogWidth(w)) / 2; }
    private int dialogY(BrowserWindow w, BrowserImpl.Dialog dialog) { return w.y + (w.height - dialogHeight(dialog)) / 2; }
    private int mediaY(BrowserWindow w) { return w.y + (w.height - 130) / 2; }
    private boolean mediaOriginFits(BrowserWindow w, BrowserImpl.MediaPermission permission) {
        return permission.origin() != null && !permission.origin().isBlank() && font.width(permission.origin()) <= dialogWidth(w) - 20;
    }

    private void drawMediaPermission(GuiGraphics g, BrowserWindow w, BrowserImpl.MediaPermission permission) {
        int x = dialogX(w), y = mediaY(w), dw = dialogWidth(w), flags = permission.permissions();
        g.fill(w.x + 2, w.y + TITLE, w.x + w.width - 2, w.y + w.height - 3, 0xA0000000);
        g.fill(x, y, x + dw, y + 130, 0xFF15181B);
        g.fill(x + 2, y + 2, x + dw - 2, y + 128, 0xFF373E42);
        g.drawString(font, net.minecraft.client.resources.language.I18n.get("fmcbrowser.permission.title"), x + 10, y + 8, 0xFFFFFFFF, false);
        String origin = permission.origin() == null ? net.minecraft.client.resources.language.I18n.get("fmcbrowser.permission.unknown_origin") : permission.origin();
        boolean originFits = mediaOriginFits(w, permission);
        g.drawString(font, originFits ? origin : font.plainSubstrByWidth(origin, dw - 35) + "...", x + 10, y + 22, 0xFFBFC8CB, false);
        List<String> requested = new ArrayList<>();
        if ((flags & CefMediaAccessPermissionTypes.CEF_MEDIA_PERMISSION_DEVICE_AUDIO_CAPTURE) != 0) requested.add(net.minecraft.client.resources.language.I18n.get("fmcbrowser.permission.microphone"));
        if ((flags & CefMediaAccessPermissionTypes.CEF_MEDIA_PERMISSION_DEVICE_VIDEO_CAPTURE) != 0) requested.add(net.minecraft.client.resources.language.I18n.get("fmcbrowser.permission.camera"));
        if ((flags & CefMediaAccessPermissionTypes.CEF_MEDIA_PERMISSION_DESKTOP_AUDIO_CAPTURE) != 0) requested.add(net.minecraft.client.resources.language.I18n.get("fmcbrowser.permission.screen_audio"));
        if ((flags & CefMediaAccessPermissionTypes.CEF_MEDIA_PERMISSION_DESKTOP_VIDEO_CAPTURE) != 0) requested.add(net.minecraft.client.resources.language.I18n.get("fmcbrowser.permission.screen"));
        int lineY = y + 38;
        for (var line : font.split(Component.literal(net.minecraft.client.resources.language.I18n.get("fmcbrowser.permission.requests_access") + String.join(", ", requested)), dw - 20)) {
            if (lineY >= y + 58) break;
            g.drawString(font, line, x + 10, lineY, 0xFFF2F2F2, false); lineY += 10;
        }
        boolean screen = (flags & (CefMediaAccessPermissionTypes.CEF_MEDIA_PERMISSION_DESKTOP_AUDIO_CAPTURE | CefMediaAccessPermissionTypes.CEF_MEDIA_PERMISSION_DESKTOP_VIDEO_CAPTURE)) != 0;
        String warning = !originFits ? net.minecraft.client.resources.language.I18n.get("fmcbrowser.permission.invalid_origin") : screen ? net.minecraft.client.resources.language.I18n.get("fmcbrowser.permission.screen_warning") : net.minecraft.client.resources.language.I18n.get("fmcbrowser.permission.confirm");
        int warningY = y + 62;
        for (var line : font.split(Component.literal(warning), dw - 20)) {
            if (warningY >= y + 100) break;
            g.drawString(font, line, x + 10, warningY, 0xFFFFD588, false); warningY += 10;
        }
        g.fill(x + dw - 134, y + 106, x + dw - 72, y + 122, 0xFF596167);
        g.drawCenteredString(font, net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.deny"), x + dw - 103, y + 110, 0xFFFFFFFF);
        g.fill(x + dw - 66, y + 106, x + dw - 10, y + 122, originFits ? 0xFF597E69 : 0xFF44484B);
        g.drawCenteredString(font, net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.allow"), x + dw - 38, y + 110, originFits ? 0xFFFFFFFF : 0xFF9C9C9C);
    }

    private void prepareDialog(BrowserWindow w, BrowserImpl.Dialog dialog) {
        if (w.shownDialog == dialog) return;
        w.shownDialog = dialog;
        w.addressEditing = false;
        w.address.setFocused(false);
        w.prompt = null;
        if (dialog.type() == JSDialogType.JSDIALOGTYPE_PROMPT) {
            w.prompt = new EditBox(font, dialogX(w) + 12, dialogY(w, dialog) + 77, dialogWidth(w) - 24, 18, Component.literal(net.minecraft.client.resources.language.I18n.get("fmcbrowser.dialog.response")));
            w.prompt.setMaxLength(4096);
            w.prompt.setValue(dialog.defaultText() == null ? "" : dialog.defaultText());
            w.prompt.setFocused(true);
        }
    }

    private void drawDialog(GuiGraphics g, BrowserWindow w, BrowserImpl.Dialog dialog, int mouseX, int mouseY, float tick) {
        prepareDialog(w, dialog);
        int x = dialogX(w), y = dialogY(w, dialog), dw = dialogWidth(w), dh = dialogHeight(dialog);
        g.fill(w.x + 2, w.y + TITLE, w.x + w.width - 2, w.y + w.height - 3, 0xA0000000);
        g.fill(x, y, x + dw, y + dh, 0xFF15181B);
        g.fill(x + 2, y + 2, x + dw - 2, y + dh - 2, 0xFF373E42);
        String title = dialog.type() == JSDialogType.JSDIALOGTYPE_ALERT ? net.minecraft.client.resources.language.I18n.get("fmcbrowser.dialog.alert") : dialog.type() == JSDialogType.JSDIALOGTYPE_CONFIRM ? net.minecraft.client.resources.language.I18n.get("fmcbrowser.dialog.confirmation") : net.minecraft.client.resources.language.I18n.get("fmcbrowser.dialog.prompt");
        g.drawString(font, title, x + 10, y + 8, 0xFFFFFFFF, false);
        String origin = dialog.origin() == null ? "" : dialog.origin();
        g.drawString(font, font.plainSubstrByWidth(origin, dw - 20), x + 10, y + 22, 0xFFBFC8CB, false);
        g.enableScissor(x + 10, y + 37, x + dw - 10, y + 73);
        int lineY = y + 38;
        for (var line : font.split(Component.literal(dialog.message() == null ? "" : dialog.message()), dw - 20)) {
            g.drawString(font, line, x + 10, lineY, 0xFFF2F2F2, false);
            lineY += 10;
        }
        g.disableScissor();
        if (w.prompt != null) {
            w.prompt.setX(x + 12); w.prompt.setY(y + 77); w.prompt.setWidth(dw - 24);
            w.prompt.render(g, mouseX, mouseY, tick);
        }
        int by = y + dh - 23;
        g.fill(x + dw - 62, by, x + dw - 10, by + 16, 0xFF597E69);
        g.drawCenteredString(font, "OK", x + dw - 36, by + 4, 0xFFFFFFFF);
        if (dialog.type() != JSDialogType.JSDIALOGTYPE_ALERT) {
            g.fill(x + dw - 124, by, x + dw - 68, by + 16, 0xFF596167);
            g.drawCenteredString(font, net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.cancel"), x + dw - 96, by + 4, 0xFFFFFFFF);
        }
    }

    private void answerDialog(BrowserWindow w, BrowserImpl.Dialog dialog, boolean accepted) {
        String value = w.prompt == null ? "" : w.prompt.getValue();
        w.tab.browser().answerDialog(dialog, accepted, value);
        w.shownDialog = null;
        w.prompt = null;
        w.tab.browser().setFocus(true);
    }

    private static void vertex(BufferBuilder b, int x, int y, float u, float v) { b.addVertex(x, y, 0).setUv(u, v).setColor(255, 255, 255, 255); }

    private void drawLoadError(GuiGraphics g, BrowserWindow w, BrowserImpl.LoadError error) {
        int left = w.pageX(), top = w.pageY();
        int center = left + w.pageWidth() / 2;
        int y = top + Math.max(18, w.pageHeight() / 2 - 50);
        g.enableScissor(left, top, left + w.pageWidth(), top + w.pageHeight());
        g.fill(left, top, left + w.pageWidth(), top + w.pageHeight(), 0xFF25272B);
        g.drawCenteredString(font, ":(", center, y, 0xFFBBC2C7);
        g.drawCenteredString(font, net.minecraft.client.resources.language.I18n.get("fmcbrowser.error.page_unavailable"), center, y + 20, 0xFFF2F3F3);
        g.drawCenteredString(font, net.minecraft.client.resources.language.I18n.get("fmcbrowser.error.check_connection"), center, y + 36, 0xFFB4BEC4);
        g.drawCenteredString(font, error.code(), center, y + 51, 0xFF89939A);
        g.fill(center - 46, y + 68, center + 46, y + 88, 0xFF416E91);
        g.drawCenteredString(font, net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.retry"), center, y + 74, 0xFFFFFFFF);
        g.disableScissor();
    }

    private void navigate(BrowserWindow window) {
        String value = window.address.getValue().trim();
        if (value.isEmpty()) return;
        String url = BrowserFeatureUtil.prediffyURL(value);
        showUrl(window.address, url);
        window.address.setFocused(false);
        window.addressEditing = false;
        window.tab.browser().loadURL(url);
        window.tab.browser().setFocus(true);
    }

    private static void drawIconButton(GuiGraphics g, int x, int y, String name, boolean red) {
        drawIconButton(g, x, y, name, red, 17);
    }

    private static void drawIconButton(GuiGraphics g, int x, int y, String name, boolean red, int size) {
        g.fill(x, y, x + size, y + size, red ? 0xFF9C3835 : 0xFF51575C);
        ResourceLocation icon = ResourceLocation.fromNamespaceAndPath("mcbrowser", "textures/gui/pixelarticons/" + name + ".png");
        g.blit(icon, x + 2, y + 2, size - 4, size - 4, 0F, 0F, 24, 24, 24, 24);
    }

    private static boolean hit(double x, double y, int bx, int by, int width, int height) { return x >= bx && y >= by && x < bx + width && y < by + height; }

    private String tooltipAt(BrowserWindow w, int x, int y) {
        if (hit(x, y, w.x + w.width - 23, w.y + 3, 17, 17)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.tooltip.close_browser");
        if (hit(x, y, w.x + w.width - 44, w.y + 3, 17, 17)) return w.maximized ? net.minecraft.client.resources.language.I18n.get("fmcbrowser.tooltip.restore_size") : net.minecraft.client.resources.language.I18n.get("fmcbrowser.tooltip.maximize");
        if (hit(x, y, w.x + w.width - 65, w.y + 3, 17, 17)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.tooltip.new_window");
        int extLeft = externalButtonLeft(w);
        if (hit(x, y, extLeft, w.y + 3, w.x + w.width - 68 - extLeft, 17)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.tooltip.open_external");
        if (hit(x, y, w.x + w.width - 20, w.y + w.height - FOOTER, 20, FOOTER)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.tooltip.resize");
        int count = visibleTabCount(w);
        int tabWidth = tabWidth(w);
        if (hasHiddenTabs(w) && hit(x, y, tabMenuButtonX(w), w.y + TAB_BUTTON_Y, TAB_BUTTON_SIZE, TAB_BUTTON_SIZE)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.tooltip.hidden_tabs");
        if (hit(x, y, tabStartX(w) + count * tabWidth, w.y + TAB_BUTTON_Y, TAB_BUTTON_SIZE, TAB_BUTTON_SIZE)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.tooltip.add_tab");
        for (int i = 0; i < count; i++) {
            int tabX = tabStartX(w) + i * tabWidth;
            if (hit(x, y, tabX + tabWidth - 17, w.y + TAB_BUTTON_Y, TAB_BUTTON_SIZE, TAB_BUTTON_SIZE)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.tooltip.close_tab");
            if (hit(x, y, tabX, w.y + TAB_TOP, tabWidth - 17, TITLE - TAB_TOP)) {
                TabHolder tab = w.tabs.get(firstVisibleTab(w) + i);
                String title = tabTitle(tab);
                if (font.width(title) > Math.max(0, tabWidth - 17 - (tab.isLoading() && tabWidth >= 46 ? 19 : 7))) return title;
            }
        }
        int barY = w.y + TITLE + TABBAR + 4;
        if (hit(x, y, w.x + 5, barY, 17, 17)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.navigation.home");
        if (hit(x, y, w.x + 25, barY, 17, 17)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.navigation.back");
        if (hit(x, y, w.x + 45, barY, 17, 17)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.navigation.forward");
        if (hit(x, y, w.x + 65, barY, 17, 17)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.tooltip.reload_page");
        if (hit(x, y, w.x + w.width - 23, barY, 17, 17)) return net.minecraft.client.resources.language.I18n.get("fmcbrowser.tooltip.go_to_address");
        return null;
    }

    private int externalButtonLeft(BrowserWindow window) {
        return window.x + window.width - 68 - (21 + font.width(net.minecraft.client.resources.language.I18n.get("fmcbrowser.browser.external")) + 6);
    }

    private static String tabTitle(TabHolder tab) {
        String title = tab.title();
        return "New tab".equals(title) ? net.minecraft.client.resources.language.I18n.get("fmcbrowser.tab.new") : title;
    }

    private int tabStartX(BrowserWindow window) { return window.x + 27 + font.width(net.minecraft.client.resources.language.I18n.get("fmcbrowser.browser.title")) + 10; }
    private int tabWidth(BrowserWindow window) { return Math.min(TAB_WIDTH, Math.max(30, externalButtonLeft(window) - tabStartX(window) - 36)); }
    private int visibleTabCount(BrowserWindow window) {
        int space = externalButtonLeft(window) - tabStartX(window) - TAB_BUTTON_SIZE - 1;
        int withoutMenu = Math.max(1, space / tabWidth(window));
        int available = window.tabs.size() > withoutMenu ? space - TAB_BUTTON_SIZE - 1 : space;
        return Math.min(window.tabs.size(), Math.max(1, available / tabWidth(window)));
    }
    private boolean hasHiddenTabs(BrowserWindow window) { return window.tabs.size() > visibleTabCount(window); }
    private int tabMenuButtonX(BrowserWindow window) { return tabStartX(window) + visibleTabCount(window) * tabWidth(window) + TAB_BUTTON_SIZE + 1; }
    private int firstVisibleTab(BrowserWindow window) {
        int count = visibleTabCount(window);
        return Math.max(0, Math.min(window.tabs.indexOf(window.tab) - count + 1, window.tabs.size() - count));
    }

    private List<TabHolder> hiddenTabs(BrowserWindow window) {
        int start = firstVisibleTab(window), end = start + visibleTabCount(window);
        List<TabHolder> hidden = new ArrayList<>();
        for (int i = 0; i < window.tabs.size(); i++) if (i < start || i >= end) hidden.add(window.tabs.get(i));
        return hidden;
    }
    private int tabMenuWidth(BrowserWindow w) { return Math.min(220, Math.max(120, w.width - 8)); }
    private int tabMenuX(BrowserWindow w) { return Math.max(w.x + 3, Math.min(tabMenuButtonX(w) + TAB_BUTTON_SIZE - tabMenuWidth(w), w.x + w.width - tabMenuWidth(w) - 3)); }
    private int tabMenuY(BrowserWindow w) { return w.y + TITLE; }
    private int tabMenuRows(BrowserWindow w) { return Math.max(1, Math.min(hiddenTabs(w).size(), (height - tabMenuY(w) - 4) / TAB_MENU_ROW)); }
    private boolean tabMenuContains(BrowserWindow w, double x, double y) { return hit(x, y, tabMenuX(w), tabMenuY(w), tabMenuWidth(w), tabMenuRows(w) * TAB_MENU_ROW + 4); }
    private void drawTabMenu(GuiGraphics g, int mouseX, int mouseY) {
        BrowserWindow w = tabMenu;
        if (!WINDOWS.contains(w) || !hasHiddenTabs(w) || w.tab.browser().dialog() != null || w.tab.browser().mediaPermission() != null) { tabMenu = null; return; }
        List<TabHolder> hidden = hiddenTabs(w);
        int rows = tabMenuRows(w), mx = tabMenuX(w), my = tabMenuY(w), mw = tabMenuWidth(w);
        tabMenuScroll = Math.max(0, Math.min(tabMenuScroll, hidden.size() - rows));
        g.fill(mx, my, mx + mw, my + rows * TAB_MENU_ROW + 4, 0xFF17191C);
        for (int i = 0; i < rows; i++) {
            int ry = my + 2 + i * TAB_MENU_ROW;
            if (hit(mouseX, mouseY, mx + 2, ry, mw - 4, TAB_MENU_ROW)) g.fill(mx + 2, ry, mx + mw - 2, ry + TAB_MENU_ROW, 0xFF51575C);
            String title = tabTitle(hidden.get(tabMenuScroll + i));
            int available = mw - 18;
            if (font.width(title) > available) title = font.plainSubstrByWidth(title, Math.max(0, available - font.width("..."))) + "...";
            g.drawString(font, title, mx + 7, ry + 6, 0xFFF5F5F5, false);
        }
        if (hidden.size() > rows) {
            int track = rows * TAB_MENU_ROW, thumb = Math.max(8, track * rows / hidden.size());
            int top = my + 2 + (track - thumb) * tabMenuScroll / (hidden.size() - rows);
            g.fill(mx + mw - 5, my + 2, mx + mw - 2, my + 2 + track, 0xFF353A3D);
            g.fill(mx + mw - 5, top, mx + mw - 2, top + thumb, 0xFFB7BDC0);
        }
    }

    private void selectTab(BrowserWindow window, TabHolder tab) {
        window.tab.browser().clearContextMenu();
        if (window.tab != tab && TabManager.tabs.contains(window.tab)) window.tab.browser().setFocus(false);
        window.tab = tab;
        window.addressEditing = false;
        window.address.setFocused(false);
        String url = tab.url();
        showUrl(window.address, url);
        window.resizeBrowser();
        TabManager.setActiveTab(TabManager.tabs.indexOf(tab));
    }

    private void closeTab(BrowserWindow window, TabHolder tab) {
        int index = window.tabs.indexOf(tab);
        if (index < 0) return;
        addressMenu = null;
        window.tabs.remove(index);
        TabManager.closeTab(TabManager.tabs.indexOf(tab));
        if (window.tabs.isEmpty()) {
            WINDOWS.remove(window);
            active = WINDOWS.isEmpty() ? null : WINDOWS.get(WINDOWS.size() - 1);
            if (active == null) onClose(); else activate(active);
        } else if (tab == window.tab) {
            selectTab(window, window.tabs.get(Math.min(index, window.tabs.size() - 1)));
        }
    }

    private void addTab(BrowserWindow window) {
        addTab(window, BrowserFeatureUtil.prediffyURL(MCBrowser.getConfig().homePage));
    }

    private void addTab(BrowserWindow window, String url) {
        TabHolder tab = new TabHolder(url);
        TabManager.tabs.add(tab);
        window.tabs.add(tab);
        selectTab(window, tab);
    }

    /** Called on the Minecraft thread; CEF callbacks arrive on its own thread. */
    public static void openPopup(BrowserImpl source, String url, String target) {
        BrowserWindow owner = WINDOWS.stream()
            .filter(window -> window.tabs.stream().anyMatch(tab -> tab.owns(source)))
            .findFirst().orElse(null);
        if (owner == null) return;

        boolean named = !target.isBlank() && !target.startsWith("_");
        TabHolder existing = named ? source.namedPopup(target) : null;
        TabHolder tab;
        if (existing == null || !TabManager.tabs.contains(existing)) {
            tab = new TabHolder(url);
            TabManager.tabs.add(tab);
            owner.tabs.add(tab);
            if (named) source.rememberPopup(target, tab);
        } else {
            tab = existing;
            tab.browser().loadURL(url);
        }

        if (Minecraft.getInstance().screen instanceof BrowserScreen screen) {
            BrowserWindow destination = WINDOWS.stream().filter(window -> window.tabs.contains(tab)).findFirst().orElse(owner);
            screen.selectTab(destination, tab);
            screen.activate(destination);
        }
    }

    private void toggleMaximized(BrowserWindow window) {
        if (window.maximized) {
            window.x = window.restoreX; window.y = window.restoreY;
            window.width = window.restoreWidth; window.height = window.restoreHeight;
            window.maximized = false;
            clamp(window);
        } else {
            window.restoreX = window.x; window.restoreY = window.y;
            window.restoreWidth = window.width; window.restoreHeight = window.height;
            window.x = 0; window.y = 0; window.width = width; window.height = height;
            window.maximized = true;
        }
        placeAddress(window);
        window.resizeBrowser();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (tabMenu != null) {
            BrowserWindow w = tabMenu;
            boolean inside = tabMenuContains(w, x, y);
            int row = (int) (y - tabMenuY(w) - 2) / TAB_MENU_ROW;
            List<TabHolder> hidden = hiddenTabs(w);
            tabMenu = null;
            if (hit(x, y, tabMenuButtonX(w), w.y + TAB_BUTTON_Y, TAB_BUTTON_SIZE, TAB_BUTTON_SIZE)) return true;
            if (inside) {
                int index = tabMenuScroll + row;
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && y >= tabMenuY(w) + 2 && row >= 0 && row < tabMenuRows(w) && index < hidden.size()) selectTab(w, hidden.get(index));
                return true;
            }
        }
        if (active != null && active.tab.browser().mediaPermission() != null) addressMenu = null;
        if (addressMenu != null) {
            AddressMenu open = addressMenu;
            int index = addressMenuHit((int) x, (int) y);
            List<MenuItem> items = addressMenuItems(open.window());
            addressMenu = null;
            if (index >= 0) {
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && items.get(index).enabled()) runAddressAction(open.window(), items.get(index));
                return true;
            }
        }
        if (active != null) {
            BrowserImpl browser = active.tab.browser();
            BrowserImpl.ContextMenu menu = browser.contextMenu();
            if (menu != null) {
                int index = contextMenuHit(active, (int) x, (int) y);
                List<MenuItem> items = menuItems(active, menu);
                browser.clearContextMenu();
                if (index >= 0) {
                    if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && items.get(index).enabled()) runMenuAction(active, menu, items.get(index));
                    return true;
                }
            }
        }
        for (int i = WINDOWS.size() - 1; i >= 0; i--) {
            BrowserWindow w = WINDOWS.get(i);
            if (!w.contains(x, y)) continue;
            activate(w);
            BrowserImpl.Dialog dialog = w.tab.browser().dialog();
            if (dialog != null) {
                prepareDialog(w, dialog);
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                    int dx = dialogX(w), dy = dialogY(w, dialog), dw = dialogWidth(w), by = dy + dialogHeight(dialog) - 23;
                    if (hit(x, y, dx + dw - 62, by, 52, 16)) answerDialog(w, dialog, true);
                    else if (dialog.type() != JSDialogType.JSDIALOGTYPE_ALERT && hit(x, y, dx + dw - 124, by, 56, 16)) answerDialog(w, dialog, false);
                    else if (w.prompt != null) w.prompt.mouseClicked(x, y, button);
                }
                return true;
            }
            BrowserImpl.MediaPermission permission = w.tab.browser().mediaPermission();
            if (permission != null) {
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                    int dx = dialogX(w), dy = mediaY(w), dw = dialogWidth(w);
                    if (hit(x, y, dx + dw - 134, dy + 106, 62, 16)) w.tab.browser().answerMediaPermission(permission, false);
                    else if (mediaOriginFits(w, permission) && hit(x, y, dx + dw - 66, dy + 106, 56, 16)) w.tab.browser().answerMediaPermission(permission, true);
                }
                return true;
            }
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && hit(x, y, w.x + 88, w.y + TITLE + TABBAR + 4, w.width - 115, 18)) {
                w.addressEditing = true;
                w.address.setFocused(true);
                if (w.address.getHighlighted().isEmpty()) w.address.onClick(x, y);
                w.tab.browser().setFocus(false);
                addressMenu = new AddressMenu(w, (int) x, (int) y);
                return true;
            }
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                if (hit(x, y, w.x + w.width - 23, w.y + 3, 17, 17)) {
                    WINDOWS.remove(w);
                    for (TabHolder tab : new ArrayList<>(w.tabs)) TabManager.closeTab(TabManager.tabs.indexOf(tab));
                    w.tabs.clear();
                    active = WINDOWS.isEmpty() ? null : WINDOWS.get(WINDOWS.size() - 1);
                    if (active == null) onClose(); else activate(active);
                    return true;
                }
                if (hit(x, y, w.x + w.width - 44, w.y + 3, 17, 17)) { toggleMaximized(w); return true; }
                if (hit(x, y, w.x + w.width - 65, w.y + 3, 17, 17)) { TabManager.openNewTab(MCBrowser.getConfig().homePage); return true; }
                int externalLeft = externalButtonLeft(w);
                if (hit(x, y, externalLeft, w.y + 3, w.x + w.width - 68 - externalLeft, 17)) {
                    try {
                        URI uri = Util.parseAndValidateUntrustedUri(w.tab.url());
                        Util.getPlatform().openUri(uri);
                    } catch (URISyntaxException | NullPointerException exception) {
                        MCBrowser.LOGGER.warn("Não foi possível abrir a página no navegador externo", exception);
                    }
                    return true;
                }
                if (hit(x, y, w.x + w.width - 20, w.y + w.height - FOOTER, 20, FOOTER)) {
                    w.maximized = false;
                    dragging = w; resizing = true; dragStartX = x; dragStartY = y; initialWidth = w.width; initialHeight = w.height; return true;
                }
                if (y < w.y + TITLE) {
                    int count = visibleTabCount(w);
                    int start = firstVisibleTab(w);
                    int tabWidth = tabWidth(w);
                    if (hasHiddenTabs(w) && hit(x, y, tabMenuButtonX(w), w.y + TAB_BUTTON_Y, TAB_BUTTON_SIZE, TAB_BUTTON_SIZE)) { tabMenu = w; tabMenuScroll = 0; return true; }
                    if (hit(x, y, tabStartX(w) + count * tabWidth, w.y + TAB_BUTTON_Y, TAB_BUTTON_SIZE, TAB_BUTTON_SIZE)) { addTab(w); return true; }
                    for (int tabIndex = 0; tabIndex < count; tabIndex++) {
                        int tx = tabStartX(w) + tabIndex * tabWidth;
                        TabHolder selected = w.tabs.get(start + tabIndex);
                        if (hit(x, y, tx + tabWidth - 17, w.y + TAB_BUTTON_Y, TAB_BUTTON_SIZE, TAB_BUTTON_SIZE)) {
                            closeTab(w, selected);
                            return true;
                        }
                        if (hit(x, y, tx, w.y + TAB_TOP, tabWidth - 1, TITLE - TAB_TOP)) { selectTab(w, selected); return true; }
                    }
                    long now = Util.getMillis();
                    if (w == lastTitleWindow && now - lastTitleClick < 400
                            && Math.abs(x - lastTitleClickX) < 5 && Math.abs(y - lastTitleClickY) < 5) {
                        lastTitleClick = 0;
                        dragging = null;
                        toggleMaximized(w);
                    } else {
                        lastTitleWindow = w; lastTitleClick = now; lastTitleClickX = x; lastTitleClickY = y;
                        dragging = w; resizing = false; dragStartX = x; dragStartY = y; initialX = w.x; initialY = w.y;
                    }
                    return true;
                }
                int barY = w.y + TITLE + TABBAR + 4;
                BrowserImpl browser = w.tab.browser();
                if (hit(x, y, w.x + 5, barY, 17, 17)) { browser.loadURL(BrowserFeatureUtil.prediffyURL(MCBrowser.getConfig().homePage)); return true; }
                if (hit(x, y, w.x + 25, barY, 17, 17)) { if (browser.canGoBack()) browser.goBack(); return true; }
                if (hit(x, y, w.x + 45, barY, 17, 17)) { if (browser.canGoForward()) browser.goForward(); return true; }
                if (hit(x, y, w.x + 65, barY, 17, 17)) { browser.retry(); return true; }
                if (hit(x, y, w.x + w.width - 23, barY, 17, 17)) { navigate(w); return true; }
                if (hit(x, y, w.x + 88, barY, w.width - 115, 18)) {
                    w.addressEditing = true; w.address.setFocused(true); w.address.onClick(x, y); browser.setFocus(false);
                    int pos = w.address.getCursorPosition();
                    long now = System.currentTimeMillis();
                    if (w == lastAddressWindow && now - lastAddressClick < 400 && Math.abs(x - lastAddressClickX) < 5) {
                        String text = w.address.getValue();
                        int start = pos, end = pos;
                        while (start > 0 && isWordCharacter(text.charAt(start - 1))) start--;
                        while (end < text.length() && isWordCharacter(text.charAt(end))) end++;
                        w.address.setCursorPosition(end); w.address.setHighlightPos(start);
                        lastAddressClick = 0;
                    } else {
                        lastAddressClick = now; lastAddressClickX = x; lastAddressWindow = w;
                    }
                    addressAnchor = w.address.getCursorPosition(); addressCapture = w;
                    return true;
                }
            }
            w.addressEditing = false;
            w.address.setFocused(false);
            w.address.moveCursorToStart(false);
            if (w.inPage(x, y)) {
                BrowserImpl.LoadError error = w.tab.browser().loadError();
                if (error != null) {
                    int center = w.pageX() + w.pageWidth() / 2;
                    int errorY = w.pageY() + Math.max(18, w.pageHeight() / 2 - 50);
                    if (hit(x, y, center - 46, errorY + 68, 92, 20)) w.tab.browser().retry();
                } else { w.tab.browser().sendMousePress(w.localX(x), w.localY(y), button); w.tab.browser().setFocus(true); mouseCapture = w; }
            }
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        dragging = null;
        addressCapture = null;
        if (mouseCapture != null) { mouseCapture.tab.browser().sendMouseRelease(mouseCapture.localX(x), mouseCapture.localY(y), button); mouseCapture = null; }
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (dragging != null) {
            if (Math.abs(x - dragStartX) >= 5 || Math.abs(y - dragStartY) >= 5) lastTitleClick = 0;
            if (resizing) {
                dragging.width = Math.max(Math.min(MIN_WIDTH, width - dragging.x), Math.min(width - dragging.x, initialWidth + (int) (x - dragStartX)));
                dragging.height = Math.max(Math.min(MIN_HEIGHT, height - dragging.y), Math.min(height - dragging.y, initialHeight + (int) (y - dragStartY)));
                placeAddress(dragging); dragging.resizeBrowser();
            } else {
                dragging.x = initialX + (int) (x - dragStartX); dragging.y = initialY + (int) (y - dragStartY);
                clamp(dragging); placeAddress(dragging);
            }
        } else if (addressCapture != null) {
            addressCapture.address.onClick(x, y);
            addressCapture.address.setHighlightPos(addressAnchor);
        } else if (mouseCapture != null) mouseCapture.tab.browser().sendMouseMove(mouseCapture.localX(x), mouseCapture.localY(y));
        return true;
    }

    @Override
    public void mouseMoved(double x, double y) {
        if (tabMenu != null && tabMenuContains(tabMenu, x, y)) return;
        for (int i = WINDOWS.size() - 1; i >= 0; i--) {
            BrowserWindow w = WINDOWS.get(i);
            if (w.contains(x, y)) { if (w.inPage(x, y) && w.tab.browser().mediaPermission() == null) w.tab.browser().sendMouseMove(w.localX(x), w.localY(y)); return; }
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (tabMenu != null && tabMenuContains(tabMenu, x, y)) {
            int max = Math.max(0, hiddenTabs(tabMenu).size() - tabMenuRows(tabMenu));
            tabMenuScroll = Math.max(0, Math.min(max, tabMenuScroll + (vertical > 0 ? -1 : vertical < 0 ? 1 : 0)));
            return true;
        }
        for (int i = WINDOWS.size() - 1; i >= 0; i--) {
            BrowserWindow w = WINDOWS.get(i);
            if (w.contains(x, y)) {
                if (w.tab.browser().dialog() != null || w.tab.browser().mediaPermission() != null) return true;
                if (y >= w.y + 3 && y < w.y + TITLE && x >= tabStartX(w) && x < externalButtonLeft(w) && vertical != 0) {
                    activate(w);
                    int selected = w.tabs.indexOf(w.tab);
                    selectTab(w, w.tabs.get(Math.floorMod(selected + (vertical > 0 ? -1 : 1), w.tabs.size())));
                } else if (w.inPage(x, y)) w.tab.browser().sendMouseWheel(w.localX(x), w.localY(y), vertical, 0);
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (tabMenu != null && key == GLFW.GLFW_KEY_ESCAPE) { tabMenu = null; return true; }
        if (active != null && active.tab.browser().dialog() == null) {
            BrowserImpl.MediaPermission permission = active.tab.browser().mediaPermission();
            if (permission != null) {
                if (key == GLFW.GLFW_KEY_ESCAPE) active.tab.browser().answerMediaPermission(permission, false);
                return true;
            }
        }
        if (addressMenu != null && key == GLFW.GLFW_KEY_ESCAPE) { addressMenu = null; return true; }
        if (active != null && active.tab.browser().contextMenu() != null && key == GLFW.GLFW_KEY_ESCAPE) {
            active.tab.browser().clearContextMenu();
            return true;
        }
        if (active != null) {
            BrowserImpl.Dialog dialog = active.tab.browser().dialog();
            if (dialog != null) {
                prepareDialog(active, dialog);
                if (key == GLFW.GLFW_KEY_ESCAPE) answerDialog(active, dialog, dialog.type() == JSDialogType.JSDIALOGTYPE_ALERT);
                else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) answerDialog(active, dialog, true);
                else if (active.prompt != null) active.prompt.keyPressed(key, scan, modifiers);
                return true;
            }
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        if (active == null) return true;
        if (MCBrowser.isBrowserKey(key, scan)) {
            cycleWindow((modifiers & GLFW.GLFW_MOD_SHIFT) != 0);
            return true;
        }
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && (modifiers & GLFW.GLFW_MOD_ALT) == 0 && key == GLFW.GLFW_KEY_L) {
            addressMenu = null;
            active.tab.browser().clearContextMenu();
            if (!active.addressEditing) showUrl(active.address, active.tab.url());
            active.addressEditing = true;
            active.address.setFocused(true);
            active.tab.browser().setFocus(false);
            active.address.moveCursorToEnd(false);
            active.address.setHighlightPos(0);
            return true;
        }
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && (modifiers & GLFW.GLFW_MOD_ALT) == 0 && key == GLFW.GLFW_KEY_W) {
            closeTab(active, active.tab);
            return true;
        }
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && key == GLFW.GLFW_KEY_T) { addTab(active); return true; }
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && (key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP)) {
            int step = key == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1;
            selectTab(active, active.tabs.get(Math.floorMod(active.tabs.indexOf(active.tab) + step, active.tabs.size())));
            return true;
        }
        if (active.addressEditing) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                navigate(active); return true;
            }
            return active.address.keyPressed(key, scan, modifiers);
        }
        active.tab.browser().sendKeyPress(key, scan, modifiers);
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) active.tab.browser().sendKeyTyped('\r', modifiers);
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (active != null && !active.addressEditing && active.tab.browser().dialog() == null && active.tab.browser().mediaPermission() == null) active.tab.browser().sendKeyRelease(key, scan, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (active != null) {
            if (active.tab.browser().mediaPermission() != null && active.tab.browser().dialog() == null) return true;
            if (active.tab.browser().dialog() != null) {
                if (active.prompt != null) active.prompt.charTyped(character, modifiers);
                return true;
            }
            if (active.addressEditing) return active.address.charTyped(character, modifiers);
            if (character != 0 && character != '\r' && character != '\n') active.tab.browser().sendKeyTyped(character, modifiers);
        }
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }

    private static boolean isWordCharacter(char c) { return Character.isLetterOrDigit(c) || c == '_'; }
}
