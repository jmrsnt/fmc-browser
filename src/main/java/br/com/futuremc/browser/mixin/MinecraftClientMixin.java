package br.com.futuremc.browser.mixin;

import br.com.futuremc.browser.MCBrowser;
import br.com.futuremc.browser.util.TabManager;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftClientMixin {
    @Inject(method = "close", at = @At("HEAD"))
    private void mcbrowser$close(CallbackInfo ci) {
        MCBrowser.isShuttingDown = true;
        if (MCBrowser.getConfig().saveTabs) TabManager.saveTabsToJson();
        TabManager.reset();
    }
}
