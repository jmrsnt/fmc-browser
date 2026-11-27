package br.com.futuremc.browser.mixin;

import br.com.futuremc.browser.MCBrowser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.neoforged.fml.loading.FMLPaths;
import org.cef.CefSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(targets = "com.cinemamod.mcef.CefUtil")
public class CefUtilMixin {
    @ModifyArg(method = "init", at = @At(value = "INVOKE", target = "Lorg/cef/CefApp;getInstance([Ljava/lang/String;Lorg/cef/CefSettings;)Lorg/cef/CefApp;"), remap = false, index = 0)
    private static String[] addConfiguredSwitches(String[] args) {
        ArrayList<String> switches = new ArrayList<>(List.of(args));
        if (MCBrowser.getConfig().enableMediaStream) switches.add("--enable-media-stream");
        String custom = MCBrowser.getConfig().customSwitches.trim();
        if (!custom.isEmpty()) Collections.addAll(switches, custom.split("\\s+"));
        return switches.toArray(String[]::new);
    }

    @ModifyArg(method = "init", at = @At(value = "INVOKE", target = "Lorg/cef/CefApp;getInstance([Ljava/lang/String;Lorg/cef/CefSettings;)Lorg/cef/CefApp;"), remap = false, index = 1)
    private static CefSettings configureCookies(CefSettings settings) {
        if (MCBrowser.getConfig().saveCookies) {
            settings.cache_path = FMLPaths.CONFIGDIR.get().resolve("MCBrowser").resolve("browser").toString();
            settings.persist_session_cookies = true;
        }
        return settings;
    }
}
