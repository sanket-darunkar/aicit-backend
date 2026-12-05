package com.aicit.util;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Downscales an uploaded JPEG/PNG photo to a small JPEG thumbnail.
 * Used by admin list/detail views so a passport photo of up to 2 MB is never
 * shipped to the browser when a ~5 KB thumbnail is enough.
 */
public final class ImageScaler {

    private ImageScaler() {}

    /**
     * @param src      raw image bytes (JPEG or PNG)
     * @param maxEdge  longest side of the thumbnail in pixels (e.g. 128)
     * @return JPEG bytes, or null when the image cannot be decoded
     */
    public static byte[] thumbnail(byte[] src, int maxEdge) {
        if (src == null || src.length == 0) return null;
        try {
            BufferedImage in = ImageIO.read(new ByteArrayInputStream(src));
            if (in == null) return null;   // undecodable — caller treats as unavailable

            int w = in.getWidth(), h = in.getHeight();
            double scale = Math.min(1.0, (double) maxEdge / Math.max(w, h));
            int tw = Math.max(1, (int) Math.round(w * scale));
            int th = Math.max(1, (int) Math.round(h * scale));

            // Transparency would be lost in JPEG — composite onto white.
            BufferedImage out = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.setRenderingHint(RenderingHints.KEY_RENDERING,
                        RenderingHints.VALUE_RENDER_QUALITY);
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, tw, th);
                g.drawImage(in, 0, 0, tw, th, null);
            } finally {
                g.dispose();
            }
            return writeJpeg(out, 0.8f);
        } catch (IOException e) {
            return null;
        }
    }

    private static byte[] writeJpeg(BufferedImage img, float quality) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        var writer = ImageIO.getImageWritersByFormatName("jpg").next();
        ImageWriteParam p = writer.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(quality);
        try (var out = new MemoryCacheImageOutputStream(bos)) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(img, null, null), p);
        }
        writer.dispose();
        return bos.toByteArray();
    }
}
