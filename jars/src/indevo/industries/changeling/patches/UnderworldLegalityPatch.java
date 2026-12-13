package indevo.industries.changeling.patches;

import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.impl.campaign.econ.impl.BaseIndustry;
import indevo.industries.changeling.industry.population.UnderworldSubIndustry;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

// the engine reads supply and demand legality from the industry on every economy update, flags set on the commodity do not last
@Patch(target = @ClassMatch(type = BaseIndustry.class))
public class UnderworldLegalityPatch {

    @After(target = @MethodMatch(methodName = "isSupplyLegal", parameterCount = 1))
    public static void afterSupplyLegal(AfterContext context) {
        legalize(context);
    }

    @After(target = @MethodMatch(methodName = "isDemandLegal", parameterCount = 1))
    public static void afterDemandLegal(AfterContext context) {
        legalize(context);
    }

    // only ever turns false into true
    private static void legalize(AfterContext context) {
        if (Boolean.TRUE.equals(context.getReturnValue())) return;
        if (context.getSelf() instanceof Industry ind && UnderworldSubIndustry.isLegalizing(ind.getMarket())) context.setReturnValue(true);
    }
}
