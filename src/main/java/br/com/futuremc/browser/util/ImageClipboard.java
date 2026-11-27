package br.com.futuremc.browser.util;

import br.com.futuremc.browser.MCBrowser;
import java.awt.EventQueue;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Copies image pixels asynchronously without blocking the render thread. */
public final class ImageClipboard {
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private ImageClipboard() { }

    public static void copy(String url) {
        CompletableFuture.runAsync(() -> {
            try {
                byte[] bytes = readImage(url);
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
                if (image == null) throw new IOException("Formato de imagem não suportado");
                EventQueue.invokeLater(() -> {
                    try {
                        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new ImageTransfer(image), null);
                        notifyUser(net.minecraft.client.resources.language.I18n.get("fmcbrowser.clipboard.image_copied"));
                    } catch (RuntimeException error) {
                        MCBrowser.LOGGER.warn(net.minecraft.client.resources.language.I18n.get("fmcbrowser.clipboard.image_copy_failed"), error);
                        notifyUser(net.minecraft.client.resources.language.I18n.get("fmcbrowser.clipboard.image_copy_failed"));
                    }
                });
            } catch (Exception error) {
                MCBrowser.LOGGER.warn("Não foi possível obter a imagem para a área de transferência", error);
                notifyUser(net.minecraft.client.resources.language.I18n.get("fmcbrowser.clipboard.image_copy_failed"));
            }
        });
    }

    private static byte[] readImage(String url) throws IOException {
        if (url.startsWith("data:")) {
            int comma = url.indexOf(',');
            if (comma < 0 || url.length() > MAX_BYTES * 2L) throw new IOException("Imagem inválida ou muito grande");
            String data = url.substring(comma + 1);
            byte[] bytes = url.substring(0, comma).endsWith(";base64")
                    ? Base64.getDecoder().decode(data)
                    : URLDecoder.decode(data.replace("+", "%2B"), StandardCharsets.UTF_8).getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_BYTES) throw new IOException("Imagem muito grande");
            return bytes;
        }
        URI uri = URI.create(url);
        if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) throw new IOException("Endereço de imagem não suportado");
        HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        try (InputStream input = connection.getInputStream()) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new IOException("Imagem muito grande");
            return bytes;
        } finally {
            connection.disconnect();
        }
    }

    private static void notifyUser(String message) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> minecraft.gui.setOverlayMessage(Component.literal(message), false));
    }

    private record ImageTransfer(Image image) implements Transferable {
        @Override public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{DataFlavor.imageFlavor}; }
        @Override public boolean isDataFlavorSupported(DataFlavor flavor) { return DataFlavor.imageFlavor.equals(flavor); }
        @Override public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(flavor)) throw new UnsupportedFlavorException(flavor);
            return image;
        }
    }
}
