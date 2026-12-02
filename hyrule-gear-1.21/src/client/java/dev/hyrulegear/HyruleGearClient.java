package dev.hyrulegear;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.item.ModelPredicateProviderRegistry;
import net.minecraft.util.Identifier;

public class HyruleGearClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(SpinAnimation::tick);
        // Same "blocking" predicate vanilla uses for its shield, so the raised-shield model shows.
        ModelPredicateProviderRegistry.register(HyruleGear.HYLIAN_SHIELD, Identifier.ofVanilla("blocking"),
                (stack, world, entity, seed) -> entity != null && entity.isUsingItem() && entity.getActiveItem() == stack ? 1 : 0);
    }
}
