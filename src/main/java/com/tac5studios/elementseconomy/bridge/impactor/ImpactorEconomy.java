package com.tac5studios.elementseconomy.bridge.impactor;

import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.Multimap;
import com.tac5studios.elementseconomy.bridge.Bridges;
import com.tac5studios.elementseconomy.bridge.Proxies;
import com.tac5studios.elementseconomy.config.EconomyConfig;
import com.tac5studios.elementseconomy.config.Features;
import com.tac5studios.elementseconomy.core.Amounts;
import com.tac5studios.elementseconomy.core.DigitalCurrency;
import com.tac5studios.elementseconomy.core.Economy;
import com.tac5studios.elementsvault.Capability;
import com.tac5studios.elementsvault.Cause;
import com.tac5studios.elementsvault.Holding;
import com.tac5studios.elementsvault.Money;
import com.tac5studios.elementsvault.Result;
import net.minecraft.resources.ResourceLocation;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Impactor's economy service, answered by Elements: Economy. Impactor currencies are views of
 * Elements: Economy currencies (same id, e.g. elements_economy:digital); every balance change goes
 * through the economy core, so logs, history, events and limits all apply.
 * Impactor's interfaces are answered with proxies, so no Impactor class is referenced directly.
 */
final class ImpactorEconomy {

    private static final Cause CAUSE = Cause.plugin("impactor");

    private static final String API = "net.impactdev.impactor.api.economy.";
    private static final String SERVICE = API + "EconomyService";
    private static final String PROVIDER = API + "currency.CurrencyProvider";
    private static final String CURRENCY = API + "currency.Currency";
    private static final String FORMATTING = API + "currency.Currency$CurrencyFormatting";
    private static final String ACCOUNT = API + "accounts.Account";
    private static final String TRANSACTION = API + "transactions.EconomyTransaction";
    private static final String TRANSFER = API + "transactions.EconomyTransferTransaction";
    private static final String RESULT_TYPE = API + "transactions.details.EconomyResultType";
    private static final String TRANSACTION_TYPE = API + "transactions.details.EconomyTransactionType";
    private static final String KEY = "net.kyori.adventure.key.Key";
    private static final String COMPONENT = "net.kyori.adventure.text.Component";
    private static final String TRI_STATE = "net.kyori.adventure.util.TriState";

    private final Map<ResourceLocation, Object> views = new ConcurrentHashMap<>();
    private final Object provider;

    ImpactorEconomy() throws ReflectiveOperationException {
        provider = Proxies.make("ElementsEconomyCurrencies", this::provider, PROVIDER);
    }

    /** The service object handed to Impactor. */
    Object service() throws ReflectiveOperationException {
        return Proxies.make("ElementsEconomyService", this::service, SERVICE);
    }

    private static Economy economy() {
        Economy e = Economy.get();
        if (e == null || !Economy.running()) throw new IllegalStateException("Elements: Economy is not running");
        return e;
    }

    private Object view(com.tac5studios.elementsvault.Currency c) {
        return views.computeIfAbsent(c.id(), id -> {
            try {
                View v = new View(id);
                return Proxies.make(v, v::call, CURRENCY);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException(ex);
            }
        });
    }

    private Object primaryView() {
        return view(economy().primaryCurrency());
    }

    /** Our view behind an Impactor currency, or null when the currency isn't ours. */
    private static View ours(Object currency) {
        return Proxies.self(currency) instanceof View v ? v : null;
    }

    private Object account(Object currency, UUID owner) throws ReflectiveOperationException {
        Object view = ours(currency) != null ? currency : primaryView();
        PlayerAccount a = new PlayerAccount(view, owner);
        a.proxy = Proxies.make(a, a::call, ACCOUNT);
        return a.proxy;
    }

    // ---------- EconomyService ----------

    private Object service(String method, Object[] a) throws ReflectiveOperationException {
        return switch (method) {
            case "name" -> "Elements: Economy";
            case "currencies" -> provider;
            case "hasAccount" -> {
                View v = ours(a[0]);
                yield CompletableFuture.completedFuture(v != null && economy().currency(v.id).isPresent());
            }
            case "account" -> CompletableFuture.completedFuture(account(a[0], (UUID) a[1])); // virtual accounts are kept like any other
            case "accounts" -> CompletableFuture.supplyAsync(() -> Bridges.onServer(this::allAccounts));
            case "deleteAccount" -> {
                Object acc = account(a[0], (UUID) a[1]);
                ((PlayerAccount) Proxies.self(acc)).run("SET", BigDecimal.ZERO);
                yield CompletableFuture.completedFuture(null);
            }
            case "save" -> CompletableFuture.completedFuture(null); // every change is saved as it happens
            default -> Proxies.UNHANDLED;
        };
    }

    private Multimap<Object, Object> allAccounts() {
        Multimap<Object, Object> out = ArrayListMultimap.create();
        try {
            for (com.tac5studios.elementsvault.Currency c : economy().activeCurrencies()) {
                if (!c.can(Capability.LIST_ALL)) continue;
                Object v = view(c);
                for (Holding h : economy().top(c, Integer.MAX_VALUE)) out.put(v, account(v, h.player()));
            }
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
        return out;
    }

    // ---------- CurrencyProvider ----------

    private Object provider(String method, Object[] a) throws ReflectiveOperationException {
        return switch (method) {
            case "primary" -> primaryView();
            case "currency" -> {
                ResourceLocation id = ResourceLocation.tryParse((String) Proxies.call(a[0], "asString"));
                if (id == null) yield Optional.empty();
                yield economy().currency(id).filter(c -> economy().activeCurrencies().contains(c)).map(this::view);
            }
            case "registered" -> registered();
            case "register" -> CompletableFuture.completedFuture(false); // currencies come from Elements: Economy's own setup
            default -> Proxies.UNHANDLED;
        };
    }

    private Set<Object> registered() {
        // SDM Economy lists every currency registered here. With bridges.sdm_currency off, hide them from it.
        if (!Features.on(Features.BRIDGES, Features.BRIDGE_SDM) && calledBySdm()) return Set.of();
        if (!Economy.running()) return Set.of();
        Set<Object> out = new LinkedHashSet<>();
        for (com.tac5studios.elementsvault.Currency c : economy().activeCurrencies()) out.add(view(c));
        return out;
    }

    private static boolean calledBySdm() {
        return StackWalker.getInstance().walk(s -> s.limit(12).anyMatch(f -> f.getClassName().startsWith("net.sixik.")));
    }

    // ---------- Currency ----------

    /** An Elements: Economy currency, as Impactor sees it. */
    private record View(ResourceLocation id) {

        private com.tac5studios.elementsvault.Currency c() {
            return economy().currency(id).orElseThrow(() -> new IllegalStateException("Currency " + id + " is gone"));
        }

        private static Object text(String s) throws ReflectiveOperationException {
            return Proxies.callStatic(COMPONENT, "text", s);
        }

        Object call(String method, Object[] a) throws ReflectiveOperationException {
            return switch (method) {
                case "key" -> Proxies.callStatic(KEY, "key", id.getNamespace(), id.getPath());
                case "singular" -> text(c().name().getString());
                case "plural" -> c() instanceof DigitalCurrency ? text(EconomyConfig.DIGITAL_PLURAL.get()) : text(c().name().getString());
                case "symbol" -> {
                    String s = c().symbol();
                    yield text(s == null || s.isEmpty() ? "◎" : s);
                }
                case "formatting" -> Proxies.construct(FORMATTING, "<amount>", "<amount>");
                case "defaultAccountBalance" -> defaultBalance();
                case "decimals" -> c().decimals();
                case "primary" -> economy().primaryCurrency().id().equals(id);
                case "transferable" -> Proxies.constant(TRI_STATE, "TRUE");
                case "format" -> {
                    BigDecimal amount = (BigDecimal) a[0];
                    com.tac5studios.elementsvault.Currency c = c();
                    String formatted = economy().format(c.of(Bridges.toUnits(amount.abs(), c.decimals())));
                    yield text(amount.signum() < 0 ? "-" + formatted : formatted);
                }
                default -> Proxies.UNHANDLED;
            };
        }

        BigDecimal defaultBalance() {
            if (!(c() instanceof DigitalCurrency d) || !Features.on(Features.ECONOMY, Features.ECO_STARTING_BALANCE)) return BigDecimal.ZERO;
            BigInteger start = Amounts.parseOrZero(EconomyConfig.STARTING_BALANCE.get(), d.decimals()).orElse(BigInteger.ZERO);
            return Bridges.fromUnits(start, d.decimals());
        }

        @Override
        public @org.jetbrains.annotations.NotNull String toString() {
            return "ElementsEconomyCurrency[" + id + "]";
        }
    }

    // ---------- accounts ----------

    private static final class PlayerAccount {
        private final Object view;
        private final UUID owner;
        Object proxy;

        PlayerAccount(Object view, UUID owner) {
            this.view = view;
            this.owner = owner;
        }

        private View v() {
            return ours(view);
        }

        Object call(String method, Object[] a) throws ReflectiveOperationException {
            return switch (method) {
                case "currency" -> view;
                case "owner" -> owner;
                case "virtual" -> false;
                case "balance" -> Bridges.onServer(() -> {
                    com.tac5studios.elementsvault.Currency c = v().c();
                    return Bridges.fromUnits(economy().balance(owner, c).amount(), c.decimals());
                });
                case "set" -> run("SET", (BigDecimal) a[0]);
                case "withdraw" -> run("WITHDRAW", (BigDecimal) a[0]);
                case "deposit" -> run("DEPOSIT", (BigDecimal) a[0]);
                case "reset" -> {
                    BigDecimal start = v().defaultBalance();
                    Result r = change("SET", start);
                    yield transaction("RESET", start, r == null ? "INVALID" : result(r));
                }
                case "transfer" -> transfer(a[0], (BigDecimal) a[1]);
                default -> Proxies.UNHANDLED;
            };
        }

        Object run(String type, BigDecimal amount) throws ReflectiveOperationException {
            Result r = change(type, amount);
            return transaction(type, amount, r == null ? "INVALID" : result(r));
        }

        /** Null when the amount isn't valid. */
        private Result change(String type, BigDecimal amount) {
            return Bridges.onServer(() -> {
                com.tac5studios.elementsvault.Currency c = v().c();
                BigInteger units = Bridges.toUnits(amount, c.decimals());
                if (units.signum() < 0) return null;
                Money m = c.of(units);
                return switch (type) {
                    case "DEPOSIT" -> economy().deposit(owner, m, CAUSE);
                    case "WITHDRAW" -> economy().withdraw(owner, m, CAUSE);
                    default -> economy().set(owner, m, CAUSE);
                };
            });
        }

        private Object transfer(Object to, BigDecimal amount) throws ReflectiveOperationException {
            View target = ours(Proxies.call(to, "currency"));
            if (target == null || !target.equals(v())) return transferResult(to, amount, "INVALID");
            UUID toOwner = (UUID) Proxies.call(to, "owner");
            String outcome = Bridges.onServer(() -> {
                com.tac5studios.elementsvault.Currency c = v().c();
                BigInteger units = Bridges.toUnits(amount, c.decimals());
                if (units.signum() <= 0) return "INVALID";
                return result(economy().transfer(owner, toOwner, c.of(units), CAUSE));
            });
            return transferResult(to, amount, outcome);
        }

        private Object transaction(String type, BigDecimal amount, String result) throws ReflectiveOperationException {
            Object typeValue = Proxies.constant(TRANSACTION_TYPE, type);
            Object resultValue = Proxies.constant(RESULT_TYPE, result);
            Instant time = Instant.now();
            return Proxies.make("ElementsEconomyTransaction[" + type + " " + amount + " " + result + "]", (method, a) -> switch (method) {
                case "currency" -> view;
                case "account" -> proxy;
                case "amount" -> amount;
                case "type" -> typeValue;
                case "result" -> resultValue;
                case "message" -> null;
                case "timestamp" -> time;
                default -> Proxies.UNHANDLED;
            }, TRANSACTION);
        }

        private Object transferResult(Object to, BigDecimal amount, String result) throws ReflectiveOperationException {
            Object resultValue = Proxies.constant(RESULT_TYPE, result);
            return Proxies.make("ElementsEconomyTransfer[" + amount + " " + result + "]", (method, a) -> switch (method) {
                case "currency" -> view;
                case "from" -> proxy;
                case "to" -> to;
                case "amount" -> amount;
                case "result" -> resultValue;
                case "message" -> null;
                default -> Proxies.UNHANDLED;
            }, TRANSFER);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof PlayerAccount p && p.owner.equals(owner) && p.view.equals(view);
        }

        @Override
        public int hashCode() {
            return owner.hashCode() * 31 + view.hashCode();
        }

        @Override
        public String toString() {
            return "ElementsEconomyAccount[" + owner + "]";
        }
    }

    private static String result(Result r) {
        if (r.success()) return "SUCCESS";
        return switch (r.reason()) {
            case INSUFFICIENT_FUNDS -> "NOT_ENOUGH_FUNDS";
            case INVALID_AMOUNT -> "INVALID";
            case CANCELLED -> "CANCELLED";
            case LIMIT -> "NO_REMAINING_SPACE";
            default -> "FAILED";
        };
    }
}
