package dev.bilolib.bobitem.block;

/** Convert an observed native carrier speed into the configured speed using a
 * multiplicative player attribute. Native mining remains the only break clock. */
final class MiningScale {
    private MiningScale() {}
    static double factor(double desired, double nativeProgress, double effectiveAttribute, double baseline) {
        if (!Double.isFinite(desired) || !Double.isFinite(nativeProgress) || !Double.isFinite(effectiveAttribute) || !Double.isFinite(baseline)) return 1;
        if (desired <= 0) return 0;
        if (nativeProgress <= 0 || effectiveAttribute <= 0 || baseline <= 0) return 1;
        return Math.min(1024, Math.max(0, desired / nativeProgress * effectiveAttribute / baseline));
    }
    static boolean same(double a,double b) { return Math.abs(a-b)<=1e-6*Math.max(1e-6,Math.max(Math.abs(a),Math.abs(b))); }
}
