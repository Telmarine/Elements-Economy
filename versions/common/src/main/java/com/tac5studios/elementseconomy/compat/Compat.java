package com.tac5studios.elementseconomy.compat;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.tac5studios.elementseconomy.shop.Slots;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/** The calls that differ between the Minecraft versions this jar runs on. One class per version range. */
public interface Compat {

    // ---------- entities ----------

    /** Set position and rotation without moving through the world. */
    void moveTo(Entity e, double x, double y, double z, float yaw, float pitch);

    /** An entity's saved data, without its id. */
    CompoundTag saveEntity(Entity e, HolderLookup.Provider registries);

    /** Loads saved data back into an entity. */
    void loadEntity(Entity e, CompoundTag tag, HolderLookup.Provider registries);

    /** Text as a text display stores it in its saved data. */
    Tag displayText(Component text, HolderLookup.Provider registries);

    // ---------- chat and sound ----------

    ClickEvent runCommand(String command);

    ClickEvent suggestCommand(String command);

    HoverEvent showText(Component text);

    boolean hasOp(ServerPlayer player, int level);

    boolean hasOp(CommandSourceStack source, int level);

    /** A sound only this player hears, at their position. */
    void notifySound(ServerPlayer player, SoundEvent sound, SoundSource source, float volume, float pitch);

    // ---------- items and NBT ----------

    /** Hides the whole tooltip. */
    void hideTooltip(ItemStack s);

    /** Hides the extra tooltip lines (attributes, enchantments and the like). */
    void hideExtraTooltip(ItemStack s);

    /** 0 when missing. */
    int nbtInt(CompoundTag t, String key);

    /** A player head's profile. */
    ResolvableProfile headProfile(UUID id, String name);

    // ---------- players ----------

    /** A player who has joined before, from the server's name cache. */
    Optional<Profile> cached(MinecraftServer server, String name);

    Optional<Profile> cached(MinecraftServer server, UUID id);

    /** The players named by a GameProfileArgument. */
    Collection<Profile> profileArgs(CommandContext<CommandSourceStack> c, String arg) throws CommandSyntaxException;

    // ---------- inventories ----------

    /** A block's item slots: its item capability, or the container when it has none. Null when it has neither. */
    @Nullable
    Slots blockSlots(Level level, BlockPos pos, BlockState state, @Nullable BlockEntity be, @Nullable Container container);

    /** The player's 36 main inventory slots. */
    Slots playerSlots(ServerPlayer p);

    /** Registers the shop lock as the item capability of these blocks (see ShopCapabilities). */
    void registerShopLock(RegisterCapabilitiesEvent e, Block[] blocks);
}
