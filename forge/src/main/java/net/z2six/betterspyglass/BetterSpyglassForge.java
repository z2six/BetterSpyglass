package net.z2six.betterspyglass;

import net.minecraftforge.fml.common.Mod;

@Mod(Constants.MOD_ID)
public class BetterSpyglassForge {

    public BetterSpyglassForge() {
        Constants.LOG.info("Hello Forge world!");
        CommonClass.init();
    }
}
