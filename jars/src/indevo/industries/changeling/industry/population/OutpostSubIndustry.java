package indevo.industries.changeling.industry.population;

import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.util.Misc;
import indevo.industries.changeling.industry.SubIndustry;
import indevo.industries.changeling.industry.SubIndustryData;

public class OutpostSubIndustry extends SubIndustry {

    public static final int MAX_MARKET_SIZE = 3;
    public static final float UPKEEP_RED_MULT = 0.7f;


    public OutpostSubIndustry(SubIndustryData data) {
        super(data);
    }

    @Override
    public void apply() {
        if (Misc.getMaxMarketSize(market) > MAX_MARKET_SIZE){
            int maxSize = Misc.getMaxMarketSize(market);
            int mod = MAX_MARKET_SIZE - maxSize;
            market.getStats().getDynamic().getMod(Stats.MAX_MARKET_SIZE).modifyFlat(getId(), mod, getName());
        }

        // mult 0 also zeroes flat slots other mods add later, e.g. the aotd hypershunt receiver
        market.getStats().getDynamic().getMod(Stats.MAX_INDUSTRIES).modifyMult(getId(), 0f, getName());
        market.getUpkeepMult().modifyMult(getId(), UPKEEP_RED_MULT, getName());
    }

    @Override
    public void unapply() {
        super.unapply();
        market.getStats().getDynamic().getMod(Stats.MAX_MARKET_SIZE).unmodify(id);
        market.getStats().getDynamic().getMod(Stats.MAX_INDUSTRIES).unmodify(getId());
        market.getUpkeepMult().unmodify(getId());
    }

    @Override
    public boolean isAvailableToBuild() {
        return super.isAvailableToBuild() && market.getSize() <= MAX_MARKET_SIZE;
    }

    @Override
    public String getUnavailableReason() {
        if (market.getSize() > MAX_MARKET_SIZE) return "This planet is too populated";
        return super.getUnavailableReason();
    }
}
