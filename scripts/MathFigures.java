import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Renders the figures for shared/src/commonMain/composeResources/files/math/mathematics.md.
 *
 * Regenerate after changing anything the figures depict (engine constants, palettes,
 * the worked example in section 6 of the article):
 *
 *     java scripts/MathFigures.java
 *
 * The arithmetic is a deliberate, line-for-line port of the app's own engine
 * (MandelbrotEngine.kt, Palette.kt, IterationBudget.kt) - the escape radius of 1e6,
 * the smooth escape value, the Ember palette's stops, the 2048-entry LUT and the
 * truncating channel lerp - so the figures are the app's output, not a lookalike.
 * The pixel at c = -1.62 + 0.028i is printed at the end and must come out as the
 * RGB the article's worked example claims: (236, 105, 0).
 */
public class MathFigures {

    // ---- MandelbrotEngine.kt ---------------------------------------------------

    static final double ESCAPE_RADIUS = 1e6;
    static final double ESCAPE_RADIUS_SQ = ESCAPE_RADIUS * ESCAPE_RADIUS;
    static final double INV_LN_ESCAPE_RADIUS = 1.0 / Math.log(ESCAPE_RADIUS);

    static double smoothValue(int n, double magnitudeSq) {
        double logZ = 0.5 * Math.log(magnitudeSq);
        return n - log2(logZ * INV_LN_ESCAPE_RADIUS);
    }

    static double log2(double x) { return Math.log(x) / Math.log(2); }

    /** Escaped: {n, |z_n|^2}; never escaped: null. */
    static double[] iterateMandelbrot(double cRe, double cIm, int maxIter) {
        if (inMainBulb(cRe, cIm)) return null;
        double zRe = 0, zIm = 0, zReSq = 0, zImSq = 0;
        int n = 0;
        while (n < maxIter) {
            zIm = 2 * zRe * zIm + cIm;
            zRe = zReSq - zImSq + cRe;
            zReSq = zRe * zRe;
            zImSq = zIm * zIm;
            n++;
            double magSq = zReSq + zImSq;
            if (magSq > ESCAPE_RADIUS_SQ) return new double[]{n, magSq};
        }
        return null;
    }

    /** The Julia variant: the pixel is the starting point, c is fixed. */
    static double[] iterateJulia(double zRe0, double zIm0, double cRe, double cIm, int maxIter) {
        double zRe = zRe0, zIm = zIm0, zReSq = zRe * zRe, zImSq = zIm * zIm;
        int n = 0;
        while (n < maxIter) {
            zIm = 2 * zRe * zIm + cIm;
            zRe = zReSq - zImSq + cRe;
            zReSq = zRe * zRe;
            zImSq = zIm * zIm;
            n++;
            double magSq = zReSq + zImSq;
            if (magSq > ESCAPE_RADIUS_SQ) return new double[]{n, magSq};
        }
        return null;
    }

    static boolean inMainBulb(double cRe, double cIm) {
        double imSq = cIm * cIm;
        double bulbRe = cRe + 1.0;
        if (bulbRe * bulbRe + imSq < 0.0625) return true;
        double shifted = cRe - 0.25;
        double q = shifted * shifted + imSq;
        return q * (q + shifted) < 0.25 * imSq;
    }

    // ---- Palette.kt (Ember) ----------------------------------------------------

    static final int LUT_SIZE = 2048;
    static final int INTERIOR_COLOR = 0xFF07050A;
    static final float[][] STOPS = {
        {0.00f, 0x07050A}, {0.12f, 0x4A0D0B}, {0.28f, 0xB03A05}, {0.44f, 0xEF6C00},
        {0.58f, 0xFFC24B}, {0.68f, 0xFFF3D0}, {0.80f, 0xEF6C00}, {0.91f, 0x4A0D0B}, {1.00f, 0x07050A},
    };

    static int[] lut() {
        int[] lut = new int[LUT_SIZE];
        for (int i = 0; i < LUT_SIZE; i++) lut[i] = sample(i / (float) LUT_SIZE);
        return lut;
    }

    static int sample(float t) {
        int upper = 1;
        while (upper < STOPS.length - 1 && STOPS[upper][0] < t) upper++;
        float[] a = STOPS[upper - 1], b = STOPS[upper];
        int ca = (int) a[1], cb = (int) b[1];
        float f = Math.max(0f, Math.min(1f, (t - a[0]) / (b[0] - a[0])));
        int r = (int) (channel(ca, 16) + (channel(cb, 16) - channel(ca, 16)) * f);
        int g = (int) (channel(ca, 8) + (channel(cb, 8) - channel(ca, 8)) * f);
        int bl = (int) (channel(ca, 0) + (channel(cb, 0) - channel(ca, 0)) * f);
        return (0xFF << 24) | (r << 16) | (g << 8) | bl;
    }

    static int channel(int color, int shift) { return (color >> shift) & 0xFF; }

    static int colorAt(int[] lut, float nu, float cycle) {
        float t = nu / cycle;
        float wrapped = t - (float) Math.floor(t);
        int index = Math.min(LUT_SIZE - 1, (int) (wrapped * LUT_SIZE));
        return lut[index];
    }

    // ---- the renders -----------------------------------------------------------

    /** BANDS renders the integer count instead of the smooth value, for the comparison figure. */
    enum Colouring { SMOOTH, BANDED }

    static BufferedImage renderView(
        double cx, double cy, double span, int width, int height,
        float cycle, int maxIter, Colouring colouring,
        boolean julia, double jRe, double jIm) {
        int[] lut = lut();
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        double pixelSpan = span / Math.min(width, height);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double dRe = (x - width / 2.0 + 0.5) * pixelSpan;
                double dIm = -(y - height / 2.0 + 0.5) * pixelSpan;
                int rgb;
                if (julia) {
                    double[] r = iterateJulia(cx + dRe, cy + dIm, jRe, jIm, maxIter);
                    rgb = colourOf(r, cycle, colouring, lut);
                } else {
                    double[] r = iterateMandelbrot(cx + dRe, cy + dIm, maxIter);
                    rgb = colourOf(r, cycle, colouring, lut);
                }
                image.setRGB(x, y, rgb);
            }
        }
        return image;
    }

    static int colourOf(double[] r, float cycle, Colouring colouring, int[] lut) {
        if (r == null) return INTERIOR_COLOR;
        float value = colouring == Colouring.SMOOTH
            ? (float) smoothValue((int) r[0], r[1])
            : (float) r[0];
        return colorAt(lut, value, cycle);
    }

    // ---- plotting helpers ------------------------------------------------------

    static Graphics2D graphics(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    /** Maps a complex number to pixel coordinates on a view image. */
    static double[] toPixel(double re, double im, double cx, double cy, double pixelSpan, int width, int height) {
        return new double[]{width / 2.0 + (re - cx) / pixelSpan, height / 2.0 - (im - cy) / pixelSpan};
    }

    static void label(Graphics2D g, String text, int x, int y, int size, Color color) {
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, size));
        g.setColor(color);
        g.drawString(text, x, y);
    }

    static void save(BufferedImage image, File out, String name) throws Exception {
        ImageIO.write(image, "png", new File(out, name));
        System.out.printf("%s: %dx%d, %,d bytes%n", name, image.getWidth(), image.getHeight(),
            new File(out, name).length());
    }

    // ---- the figures -----------------------------------------------------------

    /** The whole set, exactly as the app's home view draws it. */
    static BufferedImage overview() {
        return renderView(-0.6, 0, 3.2, 900, 675, 32f, 256, Colouring.SMOOTH, false, 0, 0);
    }

    /** The set with the cardioid and period-2 bulb outlined - the algebra of section 3. */
    static BufferedImage cardioid() {
        double cx = -0.6, cy = 0, span = 3.2;
        int width = 900, height = 675;
        BufferedImage image = renderView(cx, cy, span, width, height, 32f, 256, Colouring.SMOOTH, false, 0, 0);
        double pixelSpan = span / Math.min(width, height);
        Graphics2D g = graphics(image);
        g.setStroke(new BasicStroke(2.5f));
        // Main cardioid: c = e^{i*theta}/2 - e^{2i*theta}/4.
        g.setColor(new Color(0x4DE8B0));
        double prevRe = Math.cos(0) / 2.0 - Math.cos(0) / 4.0, prevIm = Math.sin(0) / 2.0 - Math.sin(0) / 4.0;
        for (int k = 1; k <= 400; k++) {
            double th = 2 * Math.PI * k / 400;
            double re = Math.cos(th) / 2.0 - Math.cos(2 * th) / 4.0;
            double im = Math.sin(th) / 2.0 - Math.sin(2 * th) / 4.0;
            double[] a = toPixel(prevRe, prevIm, cx, cy, pixelSpan, width, height);
            double[] b = toPixel(re, im, cx, cy, pixelSpan, width, height);
            g.draw(new Line2D.Double(a[0], a[1], b[0], b[1]));
            prevRe = re; prevIm = im;
        }
        // Period-2 bulb: the disc of radius 1/4 centred on -1.
        g.setColor(new Color(0x7FC4FF));
        double[] c = toPixel(-1, 0, cx, cy, pixelSpan, width, height);
        g.draw(new Ellipse2D.Double(c[0] - 0.25 / pixelSpan, c[1] - 0.25 / pixelSpan,
            0.5 / pixelSpan, 0.5 / pixelSpan));
        double[] labelPos = toPixel(0.32, 0.38, cx, cy, pixelSpan, width, height);
        label(g, "main cardioid", (int) labelPos[0], (int) labelPos[1], 22, new Color(0x4DE8B0));
        double[] bulbLabel = toPixel(-1.0, -0.48, cx, cy, pixelSpan, width, height);
        label(g, "period-2 bulb", (int) bulbLabel[0], (int) bulbLabel[1], 22, new Color(0x7FC4FF));
        g.dispose();
        return image;
    }

    /** Seahorse Valley - escape-time bands (equipotentials) around a boundary region. */
    static BufferedImage seahorse() {
        return renderView(-0.75, 0.1, 0.09, 900, 675, 40f, 432, Colouring.SMOOTH, false, 0, 0);
    }

    /** The same view twice: integer counts (stripes) against the smooth value (gradients). */
    static BufferedImage bands() {
        int width = 880, height = 480;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        BufferedImage left = renderView(-0.75, 0.1, 0.09, width / 2, height, 8f, 432, Colouring.BANDED, false, 0, 0);
        BufferedImage right = renderView(-0.75, 0.1, 0.09, width / 2, height, 8f, 432, Colouring.SMOOTH, false, 0, 0);
        Graphics2D g = graphics(image);
        g.drawImage(left, 0, 0, null);
        g.drawImage(right, width / 2, 0, null);
        g.setColor(Color.WHITE);
        g.drawLine(width / 2, 0, width / 2, height);
        label(g, "integer escape count", 14, 26, 20, Color.WHITE);
        label(g, "smooth escape value", width / 2 + 14, 26, 20, Color.WHITE);
        g.dispose();
        return image;
    }

    /** The orbit of section 6's worked example, wandering then escaping. */
    static BufferedImage orbit() {
        int width = 880, height = 620;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = graphics(image);
        g.setColor(new Color(0x101014));
        g.fillRect(0, 0, width, height);
        double reMin = -3.2, reMax = 3.2, imMin = -1.6, imMax = 1.6;
        double scale = Math.min(width / (reMax - reMin), height / (imMax - imMin));
        double[] p = new double[15];
        double[] q = new double[15];
        double zRe = 0, zIm = 0, cRe = -1.62, cIm = 0.028, zReSq = 0, zImSq = 0;
        for (int n = 1; n <= 14; n++) {
            zIm = 2 * zRe * zIm + cIm;
            zRe = zReSq - zImSq + cRe;
            zReSq = zRe * zRe;
            zImSq = zIm * zIm;
            p[n] = zRe; q[n] = zIm;
        }
        // Frame: re in [reMin, reMax] centred, im likewise.
        double cx = (reMin + reMax) / 2, cy = (imMin + imMax) / 2;
        double w = (reMax - reMin) * scale, h = (imMax - imMin) * scale;
        double ox = (width - w) / 2, oy = (height - h) / 2;
        java.util.function.BiFunction<Double, Double, double[]> toPx = (re, im) ->
            new double[]{ox + (re - reMin) * scale, oy + (imMax - im) * scale};
        // Axes and the escape circle |z| = 2.
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(0x3A3A44));
        double[] xAxis1 = toPx.apply(reMin, 0.0), xAxis2 = toPx.apply(reMax, 0.0);
        g.draw(new Line2D.Double(xAxis1[0], xAxis1[1], xAxis2[0], xAxis2[1]));
        double[] yAxis1 = toPx.apply(0.0, imMin), yAxis2 = toPx.apply(0.0, imMax);
        g.draw(new Line2D.Double(yAxis1[0], yAxis1[1], yAxis2[0], yAxis2[1]));
        g.setColor(new Color(0x9FB4C8));
        g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL,
            0, new float[]{7f, 6f}, 0));
        double[] origin = toPx.apply(0.0, 0.0);
        g.draw(new Ellipse2D.Double(origin[0] - 2 * scale, origin[1] - 2 * scale, 4 * scale, 4 * scale));
        label(g, "|z| = 2", (int) origin[0] + (int) (2 * scale) - 76, (int) origin[1] - (int) (2 * scale) - 8, 19,
            new Color(0x9FB4C8));
        // The orbit's path, in a colour that tracks progress through the Ember palette.
        for (int n = 1; n < 11; n++) {
            if (Math.abs(p[n]) > reMax || Math.abs(q[n]) > imMax) break;
            double[] a = toPx.apply(p[n], q[n]);
            double[] b = (n + 1 <= 14 && Math.abs(p[n + 1]) <= reMax && Math.abs(q[n + 1]) <= imMax)
                ? toPx.apply(p[n + 1], q[n + 1]) : null;
            g.setStroke(new BasicStroke(1.6f));
            g.setColor(new Color(0xEF6C00));
            if (b != null) g.draw(new Line2D.Double(a[0], a[1], b[0], b[1]));
            g.setColor(new Color(0xFFC24B));
            g.fill(new Ellipse2D.Double(a[0] - 3.5, a[1] - 3.5, 7, 7));
            if (n == 1 || n == 9 || n == 10) label(g, "z" + n, (int) a[0] + 8, (int) a[1] - 8, 19, new Color(0xFFC24B));
        }
        // z11 is outside the frame: annotate the escape direction.
        double[] z10 = toPx.apply(p[10], q[10]);
        g.setColor(new Color(0xEF6C00));
        g.setStroke(new BasicStroke(2f));
        g.draw(new Line2D.Double(z10[0], z10[1], z10[0] + 70, z10[1] - 55));
        label(g, "z11, z12, ... each step now squares: 6.6 → 43.7 → 1915 → 3.7·10⁶",
            (int) z10[0] - 320, (int) z10[1] - 80, 19, new Color(0xFFC24B));
        // The parameter c and the start z0 = 0.
        double[] cp = toPx.apply(cRe, cIm);
        g.setColor(new Color(0x7FC4FF));
        g.fill(new Ellipse2D.Double(cp[0] - 4, cp[1] - 4, 8, 8));
        label(g, "c", (int) cp[0] + 9, (int) cp[1] + 6, 20, new Color(0x7FC4FF));
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Double(origin[0] - 4, origin[1] - 4, 8, 8));
        label(g, "z0 = 0", (int) origin[0] + 9, (int) origin[1] + 24, 19, Color.WHITE);
        g.dispose();
        return image;
    }

    /** log2|z_n| against n for the same orbit: the squaring growth of section 5. */
    static BufferedImage growth() {
        int width = 880, height = 560;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = graphics(image);
        g.setColor(new Color(0x101014));
        g.fillRect(0, 0, width, height);
        double zRe = 0, zIm = 0, cRe = -1.62, cIm = 0.028, zReSq = 0, zImSq = 0;
        double[] logMag = new double[15];
        for (int n = 1; n <= 14; n++) {
            zIm = 2 * zRe * zIm + cIm;
            zRe = zReSq - zImSq + cRe;
            zReSq = zRe * zRe;
            zImSq = zIm * zIm;
            logMag[n] = log2(Math.sqrt(zReSq + zImSq));
        }
        double yMin = -2, yMax = 22;
        int left = 80, bottom = height - 60, top = 40, right = width - 40;
        double xScale = (right - left) / 14.0, yScale = (bottom - top) / (yMax - yMin);
        java.util.function.DoubleUnaryOperator px = n -> left + (n - 1) * xScale;
        java.util.function.DoubleUnaryOperator py = v -> bottom - (v - yMin) * yScale;
        // Grid and ticks.
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(0x2A2A33));
        for (int v = 0; v <= 22; v += 2) {
            g.draw(new Line2D.Double(left, py.applyAsDouble(v), right, py.applyAsDouble(v)));
            label(g, String.valueOf(v), left - 34, (int) py.applyAsDouble(v) + 7, 18, new Color(0x9FB4C8));
        }
        for (int n = 1; n <= 14; n++) {
            if (n % 2 == 1) g.draw(new Line2D.Double(px.applyAsDouble(n), top, px.applyAsDouble(n), bottom));
            label(g, String.valueOf(n), (int) px.applyAsDouble(n) - 5, bottom + 28, 18, new Color(0x9FB4C8));
        }
        g.setColor(new Color(0x55555F));
        g.draw(new Line2D.Double(left, top, left, bottom));
        g.draw(new Line2D.Double(left, bottom, right, bottom));
        label(g, "iteration n", (left + right) / 2 - 60, bottom + 48, 20, new Color(0x9FB4C8));
        label(g, "log2 |z_n|", 14, top + 6, 20, new Color(0x9FB4C8));
        // The curve, with |z| = 2 marked: the point of no return.
        g.setColor(new Color(0x9FB4C8));
        g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL,
            0, new float[]{7f, 6f}, 0));
        g.draw(new Line2D.Double(left, py.applyAsDouble(1), right, py.applyAsDouble(1)));
        label(g, "log2 |z| = 1, i.e. |z| = 2", right - 300, (int) py.applyAsDouble(1) - 8, 18, new Color(0x9FB4C8));
        g.setColor(new Color(0xEF6C00));
        g.setStroke(new BasicStroke(2.4f));
        for (int n = 1; n < 14; n++) {
            g.draw(new Line2D.Double(px.applyAsDouble(n), py.applyAsDouble(logMag[n]),
                px.applyAsDouble(n + 1), py.applyAsDouble(logMag[n + 1])));
        }
        for (int n = 1; n <= 14; n++) {
            g.setColor(new Color(0xFFC24B));
            g.fill(new Ellipse2D.Double(px.applyAsDouble(n) - 4, py.applyAsDouble(logMag[n]) - 4, 8, 8));
        }
        label(g, "the slope itself doubles with every step", left + 260, top + 130, 20, new Color(0xFFC24B));
        g.dispose();
        return image;
    }

    /** The Douady rabbit: c inside M, a connected Julia set. */
    static BufferedImage rabbit() {
        return renderView(0, 0, 3.2, 900, 675, 32f, 256, Colouring.SMOOTH, true, -0.123, 0.745);
    }

    /** The "Galaxy" preset: c outside M, a dust of unconnected points. */
    static BufferedImage dust() {
        return renderView(0, 0, 3.2, 900, 675, 32f, 256, Colouring.SMOOTH, true, 0.285, 0.01);
    }

    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "shared/src/commonMain/composeResources/files/math/img");
        if (!out.isDirectory() && !out.mkdirs()) throw new IllegalStateException("cannot create " + out);
        save(overview(), out, "overview.png");
        save(cardioid(), out, "cardioid.png");
        save(seahorse(), out, "seahorse.png");
        save(bands(), out, "bands.png");
        save(orbit(), out, "orbit.png");
        save(growth(), out, "growth.png");
        save(rabbit(), out, "rabbit.png");
        save(dust(), out, "dust.png");

        // The worked example of the article, checked at its own numbers: the pixel at
        // c = -1.62 + 0.028i must be the RGB the article claims. Values printed, not
        // asserted, because the generator runs outside any test framework.
        double[] r = iterateMandelbrot(-1.62, 0.028, 500);
        double nu = smoothValue((int) r[0], r[1]);
        int rgb = colorAt(lut(), (float) nu, 32f);
        System.out.printf("worked example: n=%d, nu=%.4f, rgb=(%d, %d, %d)%n",
            (int) r[0], nu, channel(rgb, 16), channel(rgb, 8), channel(rgb, 0));
    }
}
