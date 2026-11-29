package indevo.industries.changeling.industry;

import com.fs.starfarer.api.campaign.econ.MarketAPI;

import java.util.function.Function;

// one rule of a variant for the picker and the population tooltip; text is a format, highlights fill its %s
public record EffectLine(boolean gain, String text, String[] highlights, Function<MarketAPI, EffectLine> perMarket) {

    public EffectLine(boolean gain, String text, String... highlights) {
        this(gain, text, highlights, null);
    }

    public String shown() {
        return highlights.length == 0 ? text : String.format(text, (Object[]) highlights);
    }

    // null when the line does not apply to this market
    public EffectLine at(MarketAPI market) {
        return perMarket == null ? this : perMarket.apply(market);
    }
}
