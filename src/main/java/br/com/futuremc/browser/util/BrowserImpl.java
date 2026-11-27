package br.com.futuremc.browser.util;

import de.keksuccino.rinku.RinkuBrowser;
import de.keksuccino.rinku.RinkuClient;
import br.com.futuremc.browser.MCBrowser;
import br.com.futuremc.browser.screen.BrowserScreen;
import net.minecraft.client.Minecraft;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.handler.CefLoadHandler;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.network.CefRequest;
import org.cef.callback.CefJSDialogCallback;
import org.cef.handler.CefJSDialogHandler.JSDialogType;
import org.cef.handler.CefJSDialogHandlerAdapter;
import org.cef.misc.BoolRef;
import org.cef.CefSettings;
import org.cef.callback.CefContextMenuParams;
import org.cef.callback.CefMenuModel;
import org.cef.handler.CefContextMenuHandlerAdapter;
import org.cef.handler.CefPermissionHandlerAdapter;
import org.cef.handler.CefMediaAccessPermissionTypes;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.callback.CefMediaAccessCallback;

public final class BrowserImpl extends RinkuBrowser {
    public record LoadError(String url, String code, String message) { }
    public record Dialog(JSDialogType type, String origin, String message, String defaultText, CefJSDialogCallback callback) { }
    public record ContextMenu(int x, int y, String frameId, String link, String image, String selection, boolean editable, int editFlags) { }
    public record MediaPermission(String origin, int permissions, CefMediaAccessCallback callback) { }
    private static boolean handlerRegistered;
    private static final AtomicBoolean codecProbeStarted = new AtomicBoolean();
    private volatile LoadError loadError;
    private volatile String pageTitle;
    private volatile boolean loading = true;
    private Dialog dialog;
    private volatile ContextMenu contextMenu;
    private MediaPermission mediaPermission;
    // Accessed only on the Minecraft thread.
    private final Map<String, TabHolder> namedPopups = new HashMap<>();

    public BrowserImpl(RinkuClient client, String url) {
        super(client, url, false);
        registerLoadHandler(client);
    }

    private static synchronized void registerLoadHandler(RinkuClient client) {
        if (handlerRegistered) return;
        client.getHandle().addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
            @Override
            public boolean onBeforePopup(CefBrowser browser, CefFrame frame, String url, String target) {
                if (!(browser instanceof BrowserImpl source)) return false;
                String destination = url == null || url.isBlank() ? "about:blank" : url;
                String name = target == null ? "" : target;
                Minecraft.getInstance().execute(() -> BrowserScreen.openPopup(source, destination, name));
                return true;
            }

            @Override
            public boolean doClose(CefBrowser browser) { return browser.doClose(); }
        });
        client.addLoadHandler(new CefLoadHandlerAdapter() {
            @Override
            public void onLoadingStateChange(CefBrowser browser, boolean isLoading, boolean canGoBack, boolean canGoForward) {
                if (browser instanceof BrowserImpl impl) impl.loading = isLoading;
            }

            @Override
            public void onLoadStart(CefBrowser browser, CefFrame frame, CefRequest.TransitionType type) {
                if (frame.isMain() && browser instanceof BrowserImpl impl) { impl.loadError = null; impl.cancelMediaPermission(); }
            }

            @Override
            public void onLoadEnd(CefBrowser browser, CefFrame frame, int httpStatusCode) {
                if (frame.isMain() && browser instanceof BrowserImpl && codecProbeStarted.compareAndSet(false, true)) {
                    frame.executeJavaScript("(()=>{let v=document.createElement('video');console.info('MCBROWSER_CODEC_PROBE '+JSON.stringify({h264:v.canPlayType('video/mp4; codecs=\"avc1.42E01E\"'),aac:v.canPlayType('audio/mp4; codecs=\"mp4a.40.2\"'),vp9:v.canPlayType('video/webm; codecs=\"vp9\"'),av1:v.canPlayType('video/webm; codecs=\"av01.0.05M.08\"')}))})()", frame.getURL(), 0);
                }
            }

            @Override
            public void onLoadError(CefBrowser browser, CefFrame frame, CefLoadHandler.ErrorCode code, String message, String url) {
                if (frame.isMain() && code != CefLoadHandler.ErrorCode.ERR_ABORTED && browser instanceof BrowserImpl impl) {
                    impl.loadError = new LoadError(url, code.name(), message);
                }
            }
        });
        client.addDisplayHandler(new CefDisplayHandlerAdapter() {
            @Override
            public void onTitleChange(CefBrowser browser, String title) {
                if (browser instanceof BrowserImpl impl) impl.pageTitle = title;
            }

            @Override
            public boolean onConsoleMessage(CefBrowser browser, CefSettings.LogSeverity severity, String message, String source, int line) {
                if (browser instanceof BrowserImpl && message != null && message.startsWith("MCBROWSER_CODEC_PROBE ")) {
                    MCBrowser.LOGGER.info("{}", message);
                    return true;
                }
                return false;
            }
        });
        client.addContextMenuHandler(new CefContextMenuHandlerAdapter() {
            @Override
            public void onBeforeContextMenu(CefBrowser browser, CefFrame frame, CefContextMenuParams params, CefMenuModel model) {
                if (!(browser instanceof BrowserImpl impl)) return;
                impl.contextMenu = new ContextMenu(params.getXCoord(), params.getYCoord(), frame.getIdentifier(),
                        params.getLinkUrl(), params.getMediaType() == CefContextMenuParams.MediaType.CM_MEDIATYPE_IMAGE ? params.getSourceUrl() : null,
                        params.getSelectionText(), params.isEditable(), params.getEditStateFlags());
                model.clear();
            }
        });
        client.getHandle().addPermissionHandler(new CefPermissionHandlerAdapter() {
            @Override
            public boolean onRequestMediaAccessPermission(CefBrowser browser, CefFrame frame, String origin,
                                                           int permissions, CefMediaAccessCallback callback) {
                if (!(browser instanceof BrowserImpl impl)) return false;
                synchronized (impl) {
                    if (impl.mediaPermission != null || permissions == 0 ||
                            CefMediaAccessPermissionTypes.getUnknownBits(permissions) != 0) {
                        callback.Cancel();
                    } else {
                        impl.contextMenu = null;
                        impl.mediaPermission = new MediaPermission(origin, permissions, callback);
                    }
                }
                return true;
            }
        });
        client.getHandle().addJSDialogHandler(new CefJSDialogHandlerAdapter() {
            @Override
            public boolean onJSDialog(CefBrowser browser, String origin, JSDialogType type, String message,
                                      String defaultText, CefJSDialogCallback callback, BoolRef suppressMessage) {
                if (!(browser instanceof BrowserImpl impl)) return false;
                synchronized (impl) {
                    if (impl.dialog != null) {
                        callback.Continue(false, "");
                    } else {
                        impl.dialog = new Dialog(type, origin, message, defaultText, callback);
                    }
                }
                return true;
            }

            @Override
            public void onResetDialogState(CefBrowser browser) {
                if (browser instanceof BrowserImpl impl) impl.clearDialog();
            }

            @Override
            public void onDialogClosed(CefBrowser browser) {
                if (browser instanceof BrowserImpl impl) impl.clearDialog();
            }
        });
        handlerRegistered = true;
    }

    public synchronized Dialog dialog() { return dialog; }
    public synchronized MediaPermission mediaPermission() { return mediaPermission; }
    public void answerMediaPermission(MediaPermission expected, boolean allowed) {
        synchronized (this) {
            if (mediaPermission != expected) return;
            mediaPermission = null;
        }
        if (allowed) expected.callback().Continue(expected.permissions());
        else expected.callback().Cancel();
    }
    public void cancelMediaPermission() {
        MediaPermission pending = mediaPermission();
        if (pending != null) answerMediaPermission(pending, false);
    }
    public ContextMenu contextMenu() { return contextMenu; }
    public void clearContextMenu() { contextMenu = null; }
    private synchronized void clearDialog() { dialog = null; }
    public void answerDialog(Dialog expected, boolean accepted, String text) {
        synchronized (this) {
            if (dialog != expected) return;
            dialog = null;
        }
        expected.callback().Continue(accepted, text == null ? "" : text);
    }
    public void cancelDialog() {
        Dialog pending = dialog();
        if (pending != null) answerDialog(pending, false, "");
    }

    public LoadError loadError() { return loadError; }
    public TabHolder namedPopup(String name) { return namedPopups.get(name); }
    public void rememberPopup(String name, TabHolder tab) { namedPopups.put(name, tab); }
    public boolean isPageLoading() { return loading; }
    public String pageTitle() { return pageTitle; }
    public void retry() {
        LoadError error = loadError;
        if (error != null) { loadError = null; loadURL(error.url()); }
        else reload();
    }
}
