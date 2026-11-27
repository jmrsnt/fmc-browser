package br.com.futuremc.browser.util;

import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import br.com.futuremc.browser.MCBrowser;
import br.com.futuremc.browser.feature.BrowserFeatureUtil;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.neoforged.fml.loading.FMLPaths;

public final class TabManager {
    public static final List<TabHolder> tabs = new ArrayList<>();
    public static int activeTab;

    private TabManager() { }

    public static void setActiveTab(int index) { activeTab = index; }
    public static BrowserImpl currentBrowser() { return tabs.get(activeTab).browser(); }

    public static void openNewTab(String url) {
        tabs.add(new TabHolder(BrowserFeatureUtil.prediffyURL(url)));
        activeTab = tabs.size() - 1;
        MCBrowser.openBrowser();
    }

    public static void closeActiveTab() {
        closeTab(activeTab);
    }

    public static void closeTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        tabs.remove(index).close();
        if (index < activeTab) activeTab--;
        activeTab = Math.max(0, Math.min(activeTab, tabs.size() - 1));
    }

    public static void reset() {
        tabs.forEach(TabHolder::close);
        tabs.clear();
        activeTab = 0;
    }

    public static void saveTabsToJson() {
        Path file = tabsFile();
        try {
            Files.createDirectories(file.getParent());
            List<String> urls = tabs.stream().map(TabHolder::url).toList();
            Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(urls), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            MCBrowser.LOGGER.error("Could not save opened MCBrowser tabs", exception);
        }
    }

    public static void loadTabsFromJson() {
        Path file = tabsFile();
        if (!Files.isRegularFile(file)) return;
        try {
            Type type = new TypeToken<ArrayList<String>>() { }.getType();
            List<String> urls = new Gson().fromJson(Files.readString(file, StandardCharsets.UTF_8), type);
            if (urls != null) urls.stream().filter(url -> url != null && !url.isBlank()).map(TabHolder::new).forEach(tabs::add);
        } catch (IOException | RuntimeException exception) {
            MCBrowser.LOGGER.error("Could not restore MCBrowser tabs from {}", file, exception);
        }
    }

    private static Path tabsFile() { return FMLPaths.CONFIGDIR.get().resolve("MCBrowser").resolve("tabs.json"); }
}
