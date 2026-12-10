package com.tac5studios.elementseconomy.bridge.octo;

import com.google.gson.JsonObject;
import com.tac5studios.elementseconomy.bridge.Bridges;
import com.tac5studios.elementseconomy.bridge.Proxies;
import com.tac5studios.elementseconomy.core.Accounts;
import com.tac5studios.elementseconomy.core.Economy;
import com.tac5studios.elementseconomy.storage.Collections;
import com.tac5studios.elementseconomy.storage.Storage;
import com.tac5studios.elementsvault.Cause;
import com.tac5studios.elementsvault.Currency;
import com.tac5studios.elementsvault.Money;
import com.tac5studios.elementsvault.Result;
import com.mojang.authlib.GameProfile;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * OctoEconomy answered by Elements: Economy, always in the primary currency.
 * Player accounts are Elements: Economy balances. Fake accounts (named by a resource location, used by
 * mods for banks or server accounts) are kept in collection "bridge_accounts" as { currency, amount }.
 * OctoEconomy's interfaces are answered with proxies, so no Eights class is referenced directly.
 */
final class OctoProvider {

    private static final String FAKE_PREFIX = "octo:";
    private static final String API = "com.epherical.octoecon.api.";

    private OctoProvider() {}

    /** The provider object handed to Eights Economy. */
    static Object create() throws ReflectiveOperationException {
        OctoProvider p = new OctoProvider();
        return Proxies.make("ElementsEconomyOctoProvider", p::call, API + "OctoEconomy");
    }

    private Object call(String method, Object[] a) throws ReflectiveOperationException {
        return switch (method) {
            case "enabled" -> Economy.running();
            case "setServer", "onPlayerJoin", "onPlayerLeave", "close" -> null;
            case "savePlayers" -> {
                Storage.moneyChanged(); // balances are saved by Elements: Economy's own timer
                yield null;
            }
            case "getOrCreateAccount" -> new Fake((ResourceLocation) a[0]).proxy();
            case "getOrCreatePlayerAccount" -> new Player((UUID) a[0]).proxy();
            case "getPlayerAccountByName" -> {
                Player p = byName((String) a[0]);
                yield p == null ? null : p.proxy();
            }
            case "getUniqueUsers" -> proxies(players());
            case "getFakeUsers" -> proxies(fakes());
            case "getAllUsers" -> {
                List<Object> out = proxies(players());
                out.addAll(proxies(fakes()));
                yield out;
            }
            case "hasAccount" -> a[0] instanceof UUID || Storage.get().has(Collections.BRIDGE_ACCOUNTS, FAKE_PREFIX + a[0]);
            case "deleteAccount" -> {
                if (a[0] instanceof UUID id) Bridges.onServer(() -> new Player(id).change("set", BigInteger.ZERO, "delete account"));
                else Storage.get().remove(Collections.BRIDGE_ACCOUNTS, FAKE_PREFIX + a[0]);
                yield true;
            }
            default -> Proxies.UNHANDLED;
        };
    }

    private static List<Object> proxies(List<? extends Base> users) throws ReflectiveOperationException {
        List<Object> out = new ArrayList<>();
        for (Base u : users) out.add(u.proxy());
        return out;
    }

    private static Economy economy() {
        Economy e = Economy.get();
        if (e == null || !Economy.running()) throw new IllegalStateException("Elements: Economy is not running");
        return e;
    }

    private static Currency primary() {
        return economy().primaryCurrency();
    }

    private static Cause cause(String reason) {
        return new Cause(Cause.Type.PLUGIN, null, Bridges.EIGHTS, reason == null ? "" : reason);
    }

    // ---------- accounts ----------

    private static Player byName(String name) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return null;
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) return new Player(online.getUUID());
        if (server.getProfileCache() != null) {
            Optional<GameProfile> gp = server.getProfileCache().get(name);
            if (gp.isPresent()) return new Player(gp.get().getId());
        }
        return null;
    }

    private static List<Player> players() {
        List<Player> out = new ArrayList<>();
        for (String k : Accounts.keys()) {
            try {
                out.add(new Player(UUID.fromString(k)));
            } catch (IllegalArgumentException ignored) {
                // not a player key
            }
        }
        return out;
    }

    private static List<Fake> fakes() {
        List<Fake> out = new ArrayList<>();
        for (String k : Storage.get().keys(Collections.BRIDGE_ACCOUNTS)) {
            if (!k.startsWith(FAKE_PREFIX)) continue;
            ResourceLocation id = ResourceLocation.tryParse(k.substring(FAKE_PREFIX.length()));
            if (id != null) out.add(new Fake(id));
        }
        return out;
    }

    // ---------- users ----------

    /** Shared money logic; subclasses say where the balance lives. */
    abstract static class Base {

        abstract BigInteger units();

        abstract boolean change(String kind, BigInteger units, String reason);

        abstract String identity();

        abstract Component displayName();

        /** The OctoEconomy interface this user is handed out as. */
        abstract String type();

        /** Answers for the calls only one kind of user has. */
        abstract Object own(String method);

        Object proxy() throws ReflectiveOperationException {
            return Proxies.make(this, this::call, API + "user." + type());
        }

        private Object call(String method, Object[] a) {
            return switch (method) {
                case "getBalance" -> Bridges.onServer(() -> Bridges.fromUnits(units(), primary().decimals()).doubleValue());
                case "hasAmount" -> {
                    BigInteger want = Bridges.toUnits((double) a[0], primary().decimals());
                    yield want.signum() >= 0 && Bridges.onServer(() -> units().compareTo(want) >= 0);
                }
                case "resetBalance" -> money("set", 0, (String) a[0]);
                case "setBalance" -> money("set", (double) a[0], (String) a[1]);
                case "depositMoney" -> money("deposit", (double) a[0], (String) a[1]);
                case "withdrawMoney" -> money("withdraw", (double) a[0], (String) a[1]);
                case "sendTo" -> {
                    sendTo(Proxies.self(a[0]), (double) a[1], (String) a[2]);
                    yield null;
                }
                case "getIdentity" -> identity();
                case "getDisplayName" -> displayName();
                case "isDirty" -> false;
                default -> own(method);
            };
        }

        private Object money(String kind, double amount, String reason) {
            BigInteger units = Bridges.toUnits(amount, primary().decimals());
            boolean valid = kind.equals("set") ? units.signum() >= 0 : units.signum() > 0;
            if (valid) Bridges.onServer(() -> change(kind, units, reason));
            return null;
        }

        private void sendTo(Object target, double amount, String reasonCode) {
            BigInteger units = Bridges.toUnits(amount, primary().decimals());
            if (units.signum() <= 0 || !(target instanceof Base to)) return;
            Bridges.onServer(() -> {
                if (this instanceof Player a && to instanceof Player b) {
                    return economy().transfer(a.id, b.id, primary().of(units), cause(reasonCode)).success();
                }
                if (!change("withdraw", units, reasonCode)) return false;
                if (!to.change("deposit", units, reasonCode)) {
                    change("deposit", units, "refund"); // put it back
                    return false;
                }
                return true;
            });
        }
    }

    /** A player: the Elements: Economy balance in the primary currency. */
    static final class Player extends Base {
        final UUID id;

        Player(UUID id) {
            this.id = id;
        }

        @Override
        BigInteger units() {
            return economy().balance(id, primary()).amount();
        }

        @Override
        boolean change(String kind, BigInteger units, String reason) {
            Money m = primary().of(units);
            Result r = switch (kind) {
                case "deposit" -> economy().deposit(id, m, cause(reason));
                case "withdraw" -> economy().withdraw(id, m, cause(reason));
                default -> economy().set(id, m, cause(reason));
            };
            return r.success();
        }

        @Override
        String identity() {
            return id.toString();
        }

        @Override
        Component displayName() {
            return Component.literal(Accounts.name(id));
        }

        @Override
        String type() {
            return "UniqueUser";
        }

        @Override
        Object own(String method) {
            return method.equals("getUserID") ? id : Proxies.UNHANDLED;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Player p && p.id.equals(id);
        }

        @Override
        public int hashCode() {
            return id.hashCode();
        }

        @Override
        public String toString() {
            return "ElementsEconomyPlayer[" + id + "]";
        }
    }

    /** A named account kept by Elements: Economy for another mod. */
    static final class Fake extends Base {
        final ResourceLocation id;

        Fake(ResourceLocation id) {
            this.id = id;
        }

        private String key() {
            return FAKE_PREFIX + id;
        }

        @Override
        BigInteger units() {
            JsonObject o = Storage.get().get(Collections.BRIDGE_ACCOUNTS, key(), JsonObject.class);
            if (o == null || !o.has("amount")) return BigInteger.ZERO;
            BigInteger amount = new BigInteger(o.get("amount").getAsString());
            String cur = o.has("currency") ? o.get("currency").getAsString() : primary().id().toString();
            if (cur.equals(primary().id().toString())) return amount;
            // Saved before a currency switch: convert at today's rate.
            ResourceLocation rl = ResourceLocation.tryParse(cur);
            Optional<Currency> old = rl == null ? Optional.empty() : economy().currency(rl);
            return old.flatMap(c -> economy().convert(c.of(amount), primary())).map(Money::amount).orElse(BigInteger.ZERO);
        }

        @Override
        boolean change(String kind, BigInteger units, String reason) {
            BigInteger now = units();
            BigInteger next = switch (kind) {
                case "deposit" -> now.add(units);
                case "withdraw" -> now.subtract(units);
                default -> units;
            };
            if (next.signum() < 0) return false;
            JsonObject o = new JsonObject();
            o.addProperty("currency", primary().id().toString());
            o.addProperty("amount", next.toString());
            Storage.get().put(Collections.BRIDGE_ACCOUNTS, key(), o);
            Storage.moneyChanged();
            return true;
        }

        @Override
        String identity() {
            return id.toString();
        }

        @Override
        Component displayName() {
            return Component.literal(id.toString());
        }

        @Override
        String type() {
            return "FakeUser";
        }

        @Override
        Object own(String method) {
            return method.equals("getResourceLocation") ? id : Proxies.UNHANDLED;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Fake f && f.id.equals(id);
        }

        @Override
        public int hashCode() {
            return id.hashCode();
        }

        @Override
        public String toString() {
            return "ElementsEconomyAccount[" + id + "]";
        }
    }
}
