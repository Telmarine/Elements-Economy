package com.tac5studios.elementseconomy.bridge.impactor;

import com.tac5studios.elementseconomy.ElementsEconomy;
import com.tac5studios.elementseconomy.bridge.Bridges;
import com.tac5studios.elementseconomy.bridge.Proxies;
import com.tac5studios.elementseconomy.config.Features;
import net.neoforged.fml.ModList;

import java.util.function.Supplier;

/**
 * Suggests Elements: Economy as Impactor's economy service. Impactor asks for suggestions once, during
 * dedicated server setup, and keeps the highest priority (its own service is 0, its Vault add-on 1).
 * Impactor's classes are reached by reflection only.
 */
public final class ImpactorBridge {

    private static final int PRIORITY = 10;
    private static final String EVENT = "net.impactdev.impactor.api.economy.events.SuggestEconomyServiceEvent";

    private ImpactorBridge() {}

    public static void register() throws ReflectiveOperationException {
        Object bus = Proxies.callStatic("net.impactdev.impactor.api.events.ImpactorEventBus", "bus");
        Object subscriber = Proxies.make("ElementsEconomyImpactorSubscriber", (method, args) -> {
            if (!method.equals("on")) return Proxies.UNHANDLED;
            suggest(args[0]);
            return null;
        }, "net.kyori.event.EventSubscriber");
        Proxies.call(bus, "subscribe", Proxies.type(EVENT), subscriber);
    }

    private static void suggest(Object event) throws ReflectiveOperationException {
        if (!Features.on(Features.BRIDGES, Features.BRIDGE_IMPACTOR)) return;
        String version = ModList.get().getModContainerById(ElementsEconomy.MOD_ID)
                .map(c -> c.getModInfo().getVersion().toString()).orElse("1.0.0");
        Object builder = Proxies.callStatic("net.impactdev.impactor.api.platform.plugins.PluginMetadata", "builder");
        builder = Proxies.call(builder, "id", ElementsEconomy.MOD_ID);
        builder = Proxies.call(builder, "name", "Elements: Economy");
        builder = Proxies.call(builder, "version", version);
        Object meta = Proxies.call(builder, "build");
        Supplier<Object> service = () -> {
            try {
                Object s = new ImpactorEconomy().service();
                Bridges.impactorActive();
                ElementsEconomy.LOGGER.info("[Economy] Impactor now uses Elements: Economy money.");
                return s;
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Elements: Economy could not answer Impactor", ex);
            }
        };
        Proxies.call(event, "suggest", meta, service, PRIORITY);
    }
}
