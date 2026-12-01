package space.drexclient.menu;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import java.util.Random;

/** A stepped mountain valley behind the loading wordmark. Coordinates use Minecraft GUI units. */
public final class LoadingScenery {
    private static final MethodType FILL = MethodType.methodType(void.class,
            Object.class, int.class, int.class, int.class, int.class, int.class);
    private static MethodHandle source, painter;
    private static int[] rectangles = new int[1600];
    private static int size, width, height;

    public static void draw(MethodHandle fill, Object graphics, int w, int h, float opacity) throws Throwable {
        if (LoadingLogo.beginFrame(opacity) || w <= 0 || h <= 0 || opacity <= 0) return;
        if (source != fill) {
            painter = fill.asType(FILL);
            source = fill;
        }
        if (w != width || h != height) compose(w, h);
        int alpha = Math.round(255 * Math.min(1, opacity)) << 24;
        for (int i = 0; i < size; i += 5)
            painter.invokeExact(graphics, rectangles[i], rectangles[i+1], rectangles[i+2], rectangles[i+3],
                    alpha | rectangles[i+4]);
    }

    private static void compose(int w, int h) {
        width = w;
        height = h;
        size = 0;
        for (int i = 0; i < 24; i++)
            rect(0, h*i/24, w, h*(i+1)/24, blend(0x121429, 0x80516e, i/23f));

        Random stars = new Random(2401);
        int pixel = Math.max(1, h/210);
        for (int i = 0; i < 36; i++) {
            int x = stars.nextInt(w), y = stars.nextInt(Math.max(1, h*9/20));
            rect(x, y, x+pixel, y+pixel, i%6 == 0 ? 0xb7a9c5 : 0x726c91);
        }
        int moon = Math.max(4, Math.min(w/10, h/9));
        int x = w*79/100, y = h/5;
        rect(x, y, x+moon, y+moon, 0xf4c0b3);
        rect(x, y+moon*2/3, x+moon, y+moon, 0xe6a3a4);
        rect(x+moon/5, y+moon/5, x+moon*2/5, y+moon*2/5, 0xe4afad);

        ridge(new int[]{65,56,62,45,59,51,67,70,60,65,53,46,55,47,60}, 0x53465f);
        ridge(new int[]{72,68,76,68,74,80,77,84,79,72,65,70,60,68,63}, 0x36364f);
        ridge(new int[]{78,84,81,89,88,93,96,95,91,92,85,86,80,82,75}, 0x212638);
        pine(w*7/100, h*87/100, Math.max(3,h/9));
        pine(w*11/100, h*87/100, Math.max(3,h/14));
        pine(w*91/100, h*85/100, Math.max(3,h/10));
        pine(w*95/100, h*83/100, Math.max(3,h/7));
    }

    private static void ridge(int[] skyline, int color) {
        int columns = (skyline.length-1)*4;
        for (int col = 0; col < columns; col++) {
            int k = col/4, f = col%4;
            int top = height*(skyline[k]*(4-f) + skyline[k+1]*f)/400;
            rect(col*width/columns, top, (col+1)*width/columns, height, color);
        }
    }

    private static void pine(int x, int base, int h) {
        for (int i=0; i<4; i++) {
            int radius = Math.max(1, h*(i+1)/15);
            rect(x-radius, base-h+i*h/5, x+radius, base-h+(i+1)*h/5+1, 0x191f30);
        }
        rect(x-h/16, base-h/5, x+Math.max(1,h/16), base, 0x191f30);
    }

    private static int blend(int a, int b, float t) {
        int rgb = 0;
        for (int shift=0; shift<=16; shift+=8) {
            int from = (a >> shift) & 255, to = (b >> shift) & 255;
            rgb |= Math.round(from+(to-from)*t) << shift;
        }
        return rgb;
    }

    private static void rect(int x, int y, int right, int bottom, int color) {
        if (x >= right || y >= bottom) return;
        if (size + 5 > rectangles.length) rectangles = Arrays.copyOf(rectangles, size*2);
        rectangles[size++] = x;
        rectangles[size++] = y;
        rectangles[size++] = right;
        rectangles[size++] = bottom;
        rectangles[size++] = color;
    }

    private LoadingScenery() {}
}
