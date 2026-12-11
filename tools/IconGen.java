import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Generates Matedoku launcher icons: centered 3x3 blocks, Mate centre.
 *  Adaptive foreground content is 216px on the 432px canvas, entirely
 *  inside the 264px-diameter adaptive-icon safe zone, so Pixel circle/
 *  squircle masks cannot crop the blocks or the Mate. */
public class IconGen {
    static final Color CRUST = new Color(0x232634);
    static final Color[] REGIONS = {
        new Color(0xE78284), new Color(0x99D1DB), new Color(0xA6D189),
        new Color(0xCA9EE6), new Color(0xE5C890)
    };
    static final int[][] MAP = {{0,0,1},{2,3,1},{2,4,4}};
    static BufferedImage mate;

    static void drawGrid(Graphics2D g, double ox, double oy, double size) {
        double cell = size / 3.0;
        double gap = Math.max(1.0, size * 0.018);
        double rad = cell * 0.16;
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) {
            g.setColor(REGIONS[MAP[r][c]]);
            g.fill(new RoundRectangle2D.Double(
                ox + c * cell + gap, oy + r * cell + gap,
                cell - 2 * gap, cell - 2 * gap, rad, rad));
        }
        // two quiet X marks, like a game in progress
        g.setColor(new Color(0x23, 0x26, 0x34, 180));
        g.setStroke(new BasicStroke((float) Math.max(1.2, size * 0.016),
                BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        int[][] xs = {{0, 2}, {2, 0}};
        for (int[] rc : xs) {
            double cx = ox + (rc[1] + 0.5) * cell;
            double cy = oy + (rc[0] + 0.5) * cell;
            double m = cell * 0.17;
            g.draw(new Line2D.Double(cx - m, cy - m, cx + m, cy + m));
            g.draw(new Line2D.Double(cx - m, cy + m, cx + m, cy - m));
        }
        // Mate on the centre block, large enough to read at launcher size
        double inset = cell * 0.07;
        g.drawImage(mate, (int) Math.round(ox + cell + inset),
                (int) Math.round(oy + cell + inset),
                (int) Math.round(cell - 2 * inset),
                (int) Math.round(cell - 2 * inset), null);
    }

    static BufferedImage render(int px, boolean withBackground, double gridFraction) {
        int S = Math.max(px * 4, 432); // supersample, then downscale
        BufferedImage big = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = big.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        if (withBackground) { g.setColor(CRUST); g.fillRect(0, 0, S, S); }
        double grid = S * gridFraction;
        drawGrid(g, (S - grid) / 2, (S - grid) / 2, grid);
        g.dispose();
        BufferedImage out = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
        Graphics2D og = out.createGraphics();
        og.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        og.drawImage(big, 0, 0, px, px, null);
        og.dispose();
        return out;
    }

    public static void main(String[] args) throws Exception {
        File root = new File(args[0]);
        mate = ImageIO.read(new File(root, "res/drawable-nodpi/mate_piece.png"));
        // Adaptive foreground: 432px, grid 216px (50%) centred -> inside
        // the 264px safe-zone circle with margin on every side.
        ImageIO.write(render(432, false, 0.50), "png",
            new File(root, "res/drawable-nodpi/ic_launcher_foreground.png"));
        // Legacy mipmaps: crust background + grid at 64% centred.
        Object[][] densities = {{"mdpi",48},{"hdpi",72},{"xhdpi",96},
                {"xxhdpi",144},{"xxxhdpi",192}};
        for (Object[] d : densities) {
            File dir = new File(root, "res/mipmap-" + d[0]);
            dir.mkdirs();
            ImageIO.write(render((Integer) d[1], true, 0.64), "png",
                new File(dir, "ic_launcher.png"));
        }
        // Mask preview: adaptive layers composited, then circle and
        // squircle masks at launcher-like crop, plus small sizes.
        BufferedImage fg = render(432, false, 0.50);
        BufferedImage comp = new BufferedImage(432, 432, BufferedImage.TYPE_INT_ARGB);
        Graphics2D cg = comp.createGraphics();
        cg.setColor(CRUST); cg.fillRect(0, 0, 432, 432);
        cg.drawImage(fg, 0, 0, null); cg.dispose();

        int W = 1080, H = 650;
        BufferedImage prev = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = prev.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setColor(new Color(0x303446)); g.fillRect(0, 0, W, H);
        g.setColor(new Color(0xC6D0F5));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        g.drawString("Matedoku icon v1.10 — 3x3 centred, Mate centre", 36, 52);
        g.setFont(new Font("SansSerif", Font.PLAIN, 22));
        g.setColor(new Color(0xA5ADCE));
        g.drawString("Pixel masks crop the 432px adaptive canvas; grid is 216px, inside the 264px safe zone.", 36, 88);

        // circle mask, squircle mask, legacy square: each 288px crop
        String[] labels = {"Circle mask", "Squircle mask", "Legacy square"};
        for (int i = 0; i < 3; i++) {
            int x = 36 + i * 356, y = 130, d = 320;
            Shape clip;
            if (i == 0) clip = new Ellipse2D.Double(x, y, d, d);
            else if (i == 1) clip = new RoundRectangle2D.Double(x, y, d, d, d * 0.62, d * 0.62);
            else clip = new RoundRectangle2D.Double(x, y, d, d, 36, 36);
            Graphics2D mg = (Graphics2D) g.create();
            mg.clip(clip);
            // show central 288/432 of adaptive canvas, scaled to d
            mg.drawImage(comp, x, y, x + d, y + d, 72, 72, 360, 360, null);
            mg.dispose();
            g.setColor(new Color(0xC6D0F5));
            g.setFont(new Font("SansSerif", Font.BOLD, 24));
            g.drawString(labels[i], x + 8, y + d + 40);
        }
        // small-size legibility row
        g.setFont(new Font("SansSerif", Font.PLAIN, 22));
        g.setColor(new Color(0xA5ADCE));
        g.drawString("Actual small sizes:", 36, 606);
        int[] small = {48, 72, 96};
        int sx = 300;
        for (int px : small) {
            BufferedImage icon = render(px, true, 0.64);
            g.drawImage(icon, sx, 632 - px, null);
            sx += px + 36;
        }
        g.dispose();
        ImageIO.write(prev, "png", new File(root, "icon-preview-v1.10.png"));
        System.out.println("icons generated");
    }
}
