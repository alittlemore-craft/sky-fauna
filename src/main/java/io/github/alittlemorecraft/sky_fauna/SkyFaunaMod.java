package io.github.alittlemorecraft.sky_fauna;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(SkyFaunaMod.ID)
public final class SkyFaunaMod {
  public static final String ID = "sky_fauna";

  public SkyFaunaMod(IEventBus modBus) {
    modBus.addListener((FMLCommonSetupEvent event) -> WhaleBack.prepareTrials());
    modBus.addListener(GiantLaunch::register);
    AeroFauna.register(modBus);
    FaunaMaterials.register(modBus);
    Whales.register(modBus);
    GiantWhaleFossil.register(modBus);
    NeoForge.EVENT_BUS.addListener(WhaleRemainsStorage::tick);
    NeoForge.EVENT_BUS.addListener(WhaleWalking::jump);
    if (SableFauna.available()) SableWhaleRemains.register();
  }
}
