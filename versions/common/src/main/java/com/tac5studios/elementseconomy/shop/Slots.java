package com.tac5studios.elementseconomy.shop;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** A block's or player's item slots, the same on every Minecraft version. */
public interface Slots {

    int getSlots();

    ItemStack getStackInSlot(int slot);

    /** Returns what didn't fit. */
    ItemStack insertItem(int slot, ItemStack stack, boolean simulate);

    /** Returns what was taken. */
    ItemStack extractItem(int slot, int amount, boolean simulate);

    int getSlotLimit(int slot);

    boolean isItemValid(int slot, ItemStack stack);

    /** How many of a type fit, up to {@code want}. */
    default int room(ItemStack type, int want) {
        int fit = 0;
        int max = type.getMaxStackSize();
        int left = (int) Math.min(want, (long) getSlots() * max);
        List<ItemStack> chunks = new ArrayList<>();
        while (left > 0) {
            int n = Math.min(max, left);
            chunks.add(type.copyWithCount(n));
            left -= n;
        }
        // Work on a copy of the slots so pieces add up (real simulation doesn't carry over between calls).
        ItemStack[] slots = new ItemStack[getSlots()];
        for (int i = 0; i < slots.length; i++) slots[i] = getStackInSlot(i).copy();
        for (ItemStack c : chunks) {
            int need = c.getCount();
            for (int i = 0; i < slots.length && need > 0; i++) {
                if (!isItemValid(i, c)) continue;
                int limit = Math.min(getSlotLimit(i), max);
                if (slots[i].isEmpty()) {
                    int put = Math.min(limit, need);
                    slots[i] = c.copyWithCount(put);
                    need -= put;
                } else if (ItemStack.isSameItemSameComponents(slots[i], c)) {
                    int put = Math.min(limit - slots[i].getCount(), need);
                    if (put > 0) {
                        slots[i].grow(put);
                        need -= put;
                    }
                }
            }
            fit += c.getCount() - need;
            if (need > 0) break;
        }
        return fit;
    }
}
