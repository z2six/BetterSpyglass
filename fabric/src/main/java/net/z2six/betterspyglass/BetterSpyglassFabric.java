package net.z2six.betterspyglass;

import net.fabricmc.api.ModInitializer;

public class BetterSpyglassFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        Constants.LOG.info("Hello Fabric world!");
        CommonClass.init();
    }
}
