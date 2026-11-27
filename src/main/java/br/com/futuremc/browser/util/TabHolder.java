package br.com.futuremc.browser.util;

import de.keksuccino.rinku.Rinku;

public final class TabHolder {
    private final String initialUrl;
    private BrowserImpl browser;
    private String title = "New tab";

    public TabHolder(String url) {
        this.initialUrl = url;
    }

    public BrowserImpl browser() {
        if (browser == null) {
            if (!Rinku.isInitialized()) {
                throw new IllegalStateException("Rinku has not finished initializing.");
            }
            browser = new BrowserImpl(Rinku.getClient(), initialUrl);
            browser.setCloseAllowed();
            browser.createImmediately();
        }
        return browser;
    }

    public String url() {
        return browser == null ? initialUrl : browser.getURL();
    }

    public boolean owns(BrowserImpl candidate) { return browser == candidate; }

    public boolean isLoading() { return browser != null && browser.isPageLoading(); }

    public String title() {
        String actual = browser == null ? null : browser.pageTitle();
        return actual == null || actual.isBlank() ? title : actual;
    }
    public void title(String title) { this.title = title == null || title.isBlank() ? "New tab" : title; }
    public void close() { if (browser != null) { browser.cancelDialog(); browser.cancelMediaPermission(); browser.close(); } }
}
