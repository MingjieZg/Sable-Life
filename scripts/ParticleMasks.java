import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.DoubleBinaryOperator;
import javax.imageio.ImageIO;

/** Run java scripts/ParticleMasks.java from the repository root to regenerate the two atlas masks. */
final class ParticleMasks {
    private static final Path ATLAS = Path.of("src/main/resources/assets/sablelife/textures/particle");
    private static final int N = 8;

    public static void main(String[] args) throws IOException {
        mask("crescent", (x,y) -> {
            // The circles intersect at both tips. Keep the original outer radius and 27px spine.
            double cut = 71.25;
            return x*x+y*y <= 61*61 && (x+cut)*(x+cut)+y*y >= (cut+34)*(cut+34) ? 1 : 0;
        });
        mask("streak_spark", (x,y) -> {
            // White alpha only: the configured RGB is applied once by the particle renderer.
            double t = Math.clamp((x+61)/94,0,1);
            double cap = Math.max(0,x-33)/9;
            double core = Math.hypot(y/(.1+4.6*t*t),cap);
            double halo = Math.exp(-Math.pow(y/(1+8*t),2)-Math.pow(Math.max(0,x-33)/13,2));
            return Math.min(1, Math.max(0,1-Math.pow(core,4))*Math.sqrt(t) + .38*halo*t*t);
        });
    }

    private static void mask(String name, DoubleBinaryOperator coverage) throws IOException {
        var bitmap = new BufferedImage(128,128,BufferedImage.TYPE_INT_ARGB);
        for (int y=0;y<128;y++) for (int x=0;x<128;x++) {
            double sum=0;
            for (int j=0;j<N;j++) for (int i=0;i<N;i++)
                sum+=coverage.applyAsDouble(x-64+(i+.5)/N,y-64+(j+.5)/N);
            bitmap.setRGB(x,y,((int)Math.round(255*sum/(N*N))<<24)|0xffffff);
        }
        ImageIO.write(bitmap,"png",ATLAS.resolve(name+".png").toFile());
    }
}
