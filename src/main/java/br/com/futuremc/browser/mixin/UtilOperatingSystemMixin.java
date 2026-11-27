package br.com.futuremc.browser.mixin;

import br.com.futuremc.browser.MCBrowser;
import br.com.futuremc.browser.util.TabManager;
import java.net.URI;
import net.minecraft.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Util.OS.class)
public class UtilOperatingSystemMixin {
    @Inject(method = "openUri(Ljava/net/URI;)V", at = @At("HEAD"), cancellable = true)
    private void mcbrowser$openHttpLink(URI uri, CallbackInfo ci) {
        String scheme = uri.getScheme();
        if (MCBrowser.getConfig().openLinkInBrowser && ("http".equals(scheme) || "https".equals(scheme))) {
            TabManager.openNewTab(uri.toString());
            ci.cancel();
        }
    }
}
