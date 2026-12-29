package com.blacklotos0.pixelstarships.core;

/** Numerically stable Beta distribution helpers; no external math dependencies. */
public final class BetaDistribution {
    private BetaDistribution() { }
    public static double mean(double alpha, double beta) { validate(alpha, beta); return alpha / (alpha + beta); }
    public static double quantile(double probability, double alpha, double beta) {
        validate(alpha, beta);
        if (!(probability > 0.0 && probability < 1.0)) throw new IllegalArgumentException("Probability must be between 0 and 1.");
        double low = 0.0, high = 1.0;
        for (int i = 0; i < 100; i++) {
            double mid = (low + high) * 0.5;
            if (regularizedBeta(mid, alpha, beta) < probability) low = mid; else high = mid;
        }
        return (low + high) * 0.5;
    }
    public static double lower95(double alpha, double beta) { return quantile(0.025, alpha, beta); }
    public static double upper95(double alpha, double beta) { return quantile(0.975, alpha, beta); }
    private static void validate(double a, double b) {
        if ((Double.isNaN(a) || Double.isInfinite(a)) || (Double.isNaN(b) || Double.isInfinite(b)) || a <= 0 || b <= 0) throw new IllegalArgumentException("Beta parameters must be positive and finite.");
    }
    private static double regularizedBeta(double x, double a, double b) {
        if (x <= 0) return 0; if (x >= 1) return 1;
        double bt = Math.exp(logGamma(a + b) - logGamma(a) - logGamma(b) + a * Math.log(x) + b * Math.log1p(-x));
        if (x < (a + 1.0) / (a + b + 2.0)) return bt * fraction(x, a, b) / a;
        return 1.0 - bt * fraction(1.0 - x, b, a) / b;
    }
    private static double fraction(double x, double a, double b) {
        final int max = 200; final double eps = 3e-14, tiny = 1e-300;
        double qab = a + b, qap = a + 1.0, qam = a - 1.0;
        double c = 1.0, d = 1.0 - qab * x / qap; if (Math.abs(d) < tiny) d = tiny; d = 1.0 / d;
        double h = d;
        for (int m = 1; m <= max; m++) {
            int m2 = 2 * m;
            double aa = m * (b - m) * x / ((qam + m2) * (a + m2));
            d = 1.0 + aa * d; if (Math.abs(d) < tiny) d = tiny;
            c = 1.0 + aa / c; if (Math.abs(c) < tiny) c = tiny;
            d = 1.0 / d; h *= d * c;
            aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2));
            d = 1.0 + aa * d; if (Math.abs(d) < tiny) d = tiny;
            c = 1.0 + aa / c; if (Math.abs(c) < tiny) c = tiny;
            d = 1.0 / d; double delta = d * c; h *= delta;
            if (Math.abs(delta - 1.0) < eps) break;
        }
        return h;
    }
    private static double logGamma(double z) {
        double[] c = {676.5203681218851,-1259.1392167224028,771.32342877765313,-176.61502916214059,12.507343278686905,-0.13857109526572012,9.9843695780195716e-6,1.5056327351493116e-7};
        if (z < 0.5) return Math.log(Math.PI) - Math.log(Math.sin(Math.PI * z)) - logGamma(1.0 - z);
        z -= 1.0; double x = 0.99999999999980993;
        for (int i = 0; i < c.length; i++) x += c[i] / (z + i + 1.0);
        double t = z + c.length - 0.5;
        return 0.5 * Math.log(2.0 * Math.PI) + (z + 0.5) * Math.log(t) - t + Math.log(x);
    }
}
