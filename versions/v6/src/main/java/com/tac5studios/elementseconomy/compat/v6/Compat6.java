package com.tac5studios.elementseconomy.compat.v6;

import com.tac5studios.elementseconomy.compat.v5.Compat5;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

/** Minecraft 1.21.6 - 1.21.8: entities save through ValueOutput. */
public class Compat6 extends Compat5 {

    @Override
    public CompoundTag saveEntity(Entity e, HolderLookup.Provider registries) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        e.saveWithoutId(out);
        return out.buildResult();
    }

    @Override
    public void loadEntity(Entity e, CompoundTag tag, HolderLookup.Provider registries) {
        e.load(TagValueInput.create(ProblemReporter.DISCARDING, registries, tag));
    }
}
