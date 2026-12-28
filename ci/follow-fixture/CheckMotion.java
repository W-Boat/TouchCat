import java.io.File;
import javax.imageio.ImageIO;

/** Host-side assertions on screenshots of the fixed API 35 reader and system Clock. */
class CheckMotion {
    private static class Frame {
        long catPixels, x, y, yarnPixels, ballX;
        Frame(String label) throws Exception {
            String file = label.startsWith("07-") ? label : "reader-" + label;
            var image = ImageIO.read(new File("reports/" + file + ".png"));
            for (int v = 0; v < image.getHeight(); v++) {
                for (int u = 0; u < image.getWidth(); u++) {
                    int c = image.getRGB(u, v);
                    int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                    if (r > 175 && r - g > 54 && g - b > 45 && g > 90 && g < 188) {
                        catPixels++;
                        x += u;
                        y += v;
                    }
                    if (r >= 165 && r - g > 31 && r - g < 51 && g - b > 76 && g > 105 && g < 211) {
                        yarnPixels++;
                        ballX += u;
                    }
                }
            }
            x /= Math.max(catPixels, 1);
            y /= Math.max(catPixels, 1);
            ballX /= Math.max(yarnPixels, 1);
            System.out.printf("%s cat=(%d,%d) yarn=%d x=%d%n", label, x, y, yarnPixels, ballX);
        }
    }
    private static void require(boolean test, String message) {
        if (!test) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        Frame high = new Frame("high"), low = new Frame("low");
        Frame select = new Frame("selection"), range = new Frame("range"), release = new Frame("release");
        Frame up = new Frame("up-during"), top = new Frame("up-end");
        Frame down = new Frame("down-during"), bottom = new Frame("down-end");
        for (Frame f : new Frame[]{high, low, up, top, down, bottom}) {
            require(f.catPixels > 100, "No calico in reader");
        }
        require(Math.abs(high.x - 820) < 190 && Math.abs(high.y - 250) < 240, "Upper button missed");
        require(Math.abs(low.x - 250) < 190 && Math.abs(low.y - 1620) < 240, "Lower button missed");
        require(low.y - up.y > 100 && low.y - top.y > 500, "No upward follow");
        require(down.y - top.y > 100 && bottom.y - top.y > 500, "No downward follow");
        require(select.yarnPixels > 600 && release.yarnPixels < 400, "Selection yarn did not appear and release");
        require(range.yarnPixels > 600 && range.ballX - select.ballX > 130, "Yarn did not follow the moving selection");
        new Frame("07-first");
        Frame clock = new Frame("07-tap"), stopwatch = new Frame("07-scroll"), play = new Frame("07-action");
        Frame back = new Frame("return");
        Frame checked = new Frame("checked"), forward = new Frame("indices-up"), reverse = new Frame("indices-down");
        require(clock.catPixels > 100 && Math.abs(clock.x - 370) < 165 && clock.y < 360, "Clock tab missed");
        require(stopwatch.catPixels > 100 && Math.abs(stopwatch.x - 865) < 165 && stopwatch.y < 360, "Stopwatch tab missed");
        require(play.catPixels > 100 && Math.abs(play.x - 540) < 180 && play.y > 1660, "Start button missed");
        require(back.catPixels > 100 && Math.abs(back.x - 250) < 190 && Math.abs(back.y - 1620) < 240, "Re-entry missed");
        for (Frame f : new Frame[]{checked, forward, reverse}) require(f.catPixels > 100, "No cat over virtual control");
        require(Math.abs(checked.x - 820) < 190 && Math.abs(checked.y - 1010) < 240, "Checked-only target missed");
        require(Math.abs(forward.x - 820) < 150 && Math.abs(reverse.x - 820) < 150,
                "Index-only scroll escaped the right pane");
        require(forward.y > 620 && forward.y < 1190 && reverse.y > 1290 && reverse.y < 1840 &&
                reverse.y - forward.y > 350, "Index-only scroll missed or left the visible list");
    }
}
