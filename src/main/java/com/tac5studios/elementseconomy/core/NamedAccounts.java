package com.tac5studios.elementseconomy.core;

import com.google.gson.JsonObject;
import com.tac5studios.elementseconomy.storage.Collections;
import com.tac5studios.elementseconomy.storage.Storage;
import com.tac5studios.elementsvault.Account;
import com.tac5studios.elementsvault.Currency;

import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Named accounts other mods keep here through Elements: Vault (team banks, shared accounts).
 * Each is a plain balance in the currency's smallest unit; currency items are held as a number, not as items.
 * Key: owner|name|currency id. Value: { owner, name, currency, amount, created }.
 */
final class NamedAccounts {

    private NamedAccounts() {}

    static String key(Account a) {
        return a.owner() + "|" + a.name() + "|" + a.currency().id();
    }

    private static JsonObject read(Account a) {
        return Storage.get().get(Collections.NAMED_ACCOUNTS, key(a), JsonObject.class);
    }

    static boolean exists(Account a) {
        return Storage.get().has(Collections.NAMED_ACCOUNTS, key(a));
    }

    static void create(Account a) {
        JsonObject o = new JsonObject();
        o.addProperty("owner", a.owner().toString());
        o.addProperty("name", a.name());
        o.addProperty("currency", a.currency().id().toString());
        o.addProperty("amount", "0");
        o.addProperty("created", Instant.now().toString());
        Storage.get().put(Collections.NAMED_ACCOUNTS, key(a), o);
        Storage.moneyChanged();
    }

    static void delete(Account a) {
        Storage.get().remove(Collections.NAMED_ACCOUNTS, key(a));
        Storage.moneyChanged();
    }

    /** Balance in the smallest unit. Zero when the account doesn't exist. */
    static BigInteger amount(Account a) {
        JsonObject o = read(a);
        if (o == null || !o.has("amount")) return BigInteger.ZERO;
        try {
            return new BigInteger(o.get("amount").getAsString());
        } catch (RuntimeException ex) {
            return BigInteger.ZERO;
        }
    }

    static void setAmount(Account a, BigInteger amount) {
        JsonObject o = read(a);
        if (o == null) return;
        o.addProperty("amount", amount.toString());
        Storage.get().put(Collections.NAMED_ACCOUNTS, key(a), o);
        Storage.moneyChanged();
    }

    /** Named accounts of this owner in this currency (default account not included). */
    static List<Account> of(UUID owner, Currency currency) {
        List<Account> out = new ArrayList<>();
        String prefix = owner + "|";
        String suffix = "|" + currency.id();
        for (String k : Storage.get().keys(Collections.NAMED_ACCOUNTS)) {
            if (!k.startsWith(prefix) || !k.endsWith(suffix)) continue;
            String name = k.substring(prefix.length(), k.length() - suffix.length());
            if (!name.isEmpty()) out.add(new Account(owner, name, currency));
        }
        return out;
    }
}
