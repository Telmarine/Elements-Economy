package com.tac5studios.elementseconomy.bridge.octo;

import com.tac5studios.elementseconomy.ElementsEconomy;
import com.tac5studios.elementseconomy.bridge.Proxies;
import com.tac5studios.elementseconomy.config.Features;
import com.tac5studios.elementseconomy.core.Economy;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Sets Elements: Economy as the OctoEconomy provider. Eights Economy P asks for a provider when the server
 * starts (ServerStartingEvent, after the economy core is up); mods on OctoEconomy (Eights' own commands,
 * Shoppy) then use Elements: Economy money. Eights' classes are reached by reflection only.
 */
public final class OctoBridge {

    private static final String EVENT = "com.epherical.eights.event.NeoForgeEconomyProviderPreEvent";

    private OctoBridge() {}

    public static void register() throws ReflectiveOperationException {
        listen(Proxies.type(EVENT).asSubclass(Event.class));
    }

    private static <T extends Event> void listen(Class<T> event) {
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, event, OctoBridge::onProvider);
    }

    private static void onProvider(Event e) {
        if (!Features.on(Features.BRIDGES, Features.BRIDGE_OCTO) || !Economy.running()) return;
        try {
            Proxies.call(e, "setEconomy", OctoProvider.create());
            ElementsEconomy.LOGGER.info("[Economy] OctoEconomy (Eights Economy, Shoppy) now uses Elements: Economy money.");
        } catch (ReflectiveOperationException | LinkageError ex) {
            ElementsEconomy.LOGGER.warn("[Economy] OctoEconomy bridge could not start: {}", ex.toString());
        }
    }
}
