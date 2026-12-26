import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Renders assets/aurefin-logo.svg geometry into a multi-size Windows .ico (PNG-compressed entries).
 * Usage: java scripts/GenerateIcon.java app-desktop/icons/aurefin.ico
 */
public class GenerateIcon {
    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        File out = new File(args.length > 0 ? args[0] : "app-desktop/icons/aurefin.ico");
        out.getParentFile().mkdirs();
        int[] sizes = {16, 24, 32, 48, 64, 128, 256};
        List<byte[]> pngs = new ArrayList<>();
        for (int s : sizes) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(render(s), "png", bos);
            pngs.add(bos.toByteArray());
        }
        try (DataOutputStream dos = new DataOutputStream(new FileOutputStream(out))) {
            ByteBuffer header = ByteBuffer.allocate(6 + 16 * sizes.length).order(ByteOrder.LITTLE_ENDIAN);
            header.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
            int offset = 6 + 16 * sizes.length;
            for (int i = 0; i < sizes.length; i++) {
                int s = sizes[i];
                header.put((byte) (s >= 256 ? 0 : s)).put((byte) (s >= 256 ? 0 : s));
                header.put((byte) 0).put((byte) 0);
                header.putShort((short) 1).putShort((short) 32);
                header.putInt(pngs.get(i).length).putInt(offset);
                offset += pngs.get(i).length;
            }
            dos.write(header.array());
            for (byte[] p : pngs) dos.write(p);
        }
        System.out.println("Wrote " + out.getAbsolutePath() + " (" + out.length() + " bytes)");
    }

    private static BufferedImage render(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double scale = size / 64.0;
        g.transform(AffineTransform.getScaleInstance(scale, scale));

        // Transparent background: enlarge the glyph around its visual center so it fills the canvas
        g.translate(32, 32);
        g.scale(1.25, 1.25);
        g.translate(-32, -31.75);

        g.setPaint(new GradientPaint(10, 8, new Color(0x38BDF8), 54, 56, new Color(0x9B6BFF)));
        float stroke = (float) Math.max(2.6, 64.0 * 1.35 / size);
        g.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        Path2D bell = new Path2D.Double();
        bell.moveTo(32, 8.5);
        bell.curveTo(23, 8.5, 12.2, 21, 11.8, 31.2);
        bell.curveTo(11.6, 35, 15.5, 36.8, 19.8, 35.4);
        bell.curveTo(23.8, 34.1, 28, 36.4, 32, 36.4);
        bell.curveTo(36, 36.4, 40.2, 34.1, 44.2, 35.4);
        bell.curveTo(48.5, 36.8, 52.4, 35, 52.2, 31.2);
        bell.curveTo(51.8, 21, 41, 8.5, 32, 8.5);
        bell.closePath();
        g.draw(bell);

        Path2D tri = new Path2D.Double();
        tri.moveTo(28.6, 20.6);
        tri.curveTo(28.6, 19.4, 29.9, 18.7, 31, 19.3);
        tri.lineTo(37.6, 23.1);
        tri.curveTo(38.7, 23.7, 38.7, 25.3, 37.6, 25.9);
        tri.lineTo(31, 29.7);
        tri.curveTo(29.9, 30.3, 28.6, 29.6, 28.6, 28.4);
        tri.closePath();
        g.draw(tri);

        if (size >= 24) {
            Path2D t1 = new Path2D.Double();
            t1.moveTo(22.2, 37.2);
            t1.curveTo(20.6, 42.6, 24, 47.4, 21.6, 53.2);
            g.draw(t1);
            Path2D t2 = new Path2D.Double();
            t2.moveTo(32, 37.2);
            t2.curveTo(30.6, 43.4, 33.4, 48.6, 32, 55.4);
            g.draw(t2);
            Path2D t3 = new Path2D.Double();
            t3.moveTo(41.8, 37.2);
            t3.curveTo(43.4, 42.6, 40, 47.4, 42.4, 53.2);
            g.draw(t3);
        }
        g.dispose();
        return img;
    }
}
