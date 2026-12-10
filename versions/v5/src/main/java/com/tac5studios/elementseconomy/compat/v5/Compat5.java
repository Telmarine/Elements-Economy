package com.tac5studios.elementseconomy.compat.v5;

import com.tac5studios.elementseconomy.compat.v3.Compat3;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.List;

/** Minecraft 1.21.5. */
public class Compat5 extends Compat3 {

    /** The lines that hiding the extra tooltip used to cover. */
    private static final List<DataComponentType<?>> EXTRA = List.of(
            DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.ENCHANTMENTS, DataComponents.STORED_ENCHANTMENTS,
            DataComponents.UNBREAKABLE, DataComponents.DYED_COLOR, DataComponents.TRIM, DataComponents.CAN_BREAK,
            DataComponents.CAN_PLACE_ON, DataComponents.JUKEBOX_PLAYABLE, DataComponents.POTION_CONTENTS,
            DataComponents.BANNER_PATTERNS, DataComponents.CONTAINER, DataComponents.BUNDLE_CONTENTS,
            DataComponents.FIREWORKS, DataComponents.FIREWORK_EXPLOSION);

    @Override
    public void moveTo(Entity e, double x, double y, double z, float yaw, float pitch) {
        e.snapTo(x, y, z, yaw, pitch);
    }

    @Override
    public Tag displayText(Component text, HolderLookup.Provider registries) {
        return ComponentSerialization.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), text).getOrThrow();
    }

    @Override
    public ClickEvent runCommand(String command) {
        return new ClickEvent.RunCommand(command);
    }

    @Override
    public ClickEvent suggestCommand(String command) {
        return new ClickEvent.SuggestCommand(command);
    }

    @Override
    public HoverEvent showText(Component text) {
        return new HoverEvent.ShowText(text);
    }

    @Override
    public void hideTooltip(ItemStack s) {
        s.set(DataComponents.TOOLTIP_DISPLAY, new TooltipDisplay(true, TooltipDisplay.DEFAULT.hiddenComponents()));
    }

    @Override
    public void hideExtraTooltip(ItemStack s) {
        TooltipDisplay d = s.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT);
        for (DataComponentType<?> type : EXTRA) d = d.withHidden(type, true);
        s.set(DataComponents.TOOLTIP_DISPLAY, d);
    }

    @Override
    public int nbtInt(CompoundTag t, String key) {
        return t.getIntOr(key, 0);
    }
}
