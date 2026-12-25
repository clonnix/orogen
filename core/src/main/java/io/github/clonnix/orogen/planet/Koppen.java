package io.github.clonnix.orogen.planet;

/**
 * The climate classes of Köppen and Geiger, with the limits of Peel and others (2007). Only names what the simulation has
 * already worked out. Nothing is generated from the class itself.
 */
public enum Koppen {
    RAINFOREST("Af", 0x0000FF), MONSOON("Am", 0x0078FF), TROPICAL_SAVANNA("Aw", 0x46AAFA),
    HOT_DESERT("BWh", 0xFF0000), COLD_DESERT("BWk", 0xFF9696), HOT_STEPPE("BSh", 0xF5A500), COLD_STEPPE("BSk", 0xFFDC64),
    MEDITERRANEAN("Cs", 0xFFFF00), DRY_WINTER("Cw", 0x96FF96), OCEANIC("Cf", 0x64C832),
    CONTINENTAL("D", 0x00B4B4), SUBARCTIC("Dfc", 0x007D7D), TUNDRA("ET", 0xB2B2B2), ICE("EF", 0x686868);

    public final String symbol;
    /** Close to the usual colors of these maps. */
    public final int color;

    Koppen(String symbol, int color) {
        this.symbol = symbol;
        this.color = color;
    }

    /** How much rain, in millimeters per year, a place needs to not be dry. It is more where it is warm and rains in summer. */
    public static double dryLimit(double mean, double summerRain, double winterRain) {
        double total = Math.max(1, summerRain + winterRain);
        double summer = summerRain / total;
        // The rule has steps at 30 and 70 %. This goes smoothly from one to the next.
        double extra = summer < 0.3 ? 0 : summer > 0.7 ? 28 : 28 * (summer - 0.3) / 0.4;
        return Math.max(30, 10 * (2 * mean + extra));
    }

    /** @param seasons degrees between the warmest and the coldest month */
    static Koppen of(double mean, double seasons, double summerRain, double winterRain) {
        double hot = mean + seasons / 2;
        double cold = mean - seasons / 2;
        double rain = summerRain + winterRain;
        double limit = dryLimit(mean, summerRain, winterRain);

        if (hot < 10) {
            return hot > 0 ? TUNDRA : ICE;
        }

        if (rain < limit) {
            boolean desert = rain < limit / 2;
            return desert ? mean >= 18 ? HOT_DESERT : COLD_DESERT : mean >= 18 ? HOT_STEPPE : COLD_STEPPE;
        }

        // The rain of the driest month, guessed from the drier half of the year.
        double driest = Math.min(summerRain, winterRain) / 6 * 0.7;

        if (cold >= 18) {
            return driest >= 60 ? RAINFOREST : driest >= 100 - rain / 25 ? MONSOON : TROPICAL_SAVANNA;
        }

        if (cold > 0) {
            return summerRain < winterRain * 0.55 ? MEDITERRANEAN : winterRain < summerRain * 0.3 ? DRY_WINTER : OCEANIC;
        }

        return mean + seasons * 0.25 < 10 ? SUBARCTIC : CONTINENTAL;
    }
}
