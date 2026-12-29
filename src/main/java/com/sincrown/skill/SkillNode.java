package com.sincrown.skill;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/** Active slots are 1-based; slot zero denotes a passive node. */
public record SkillNode(String id, String branch, int x, int y, List<String> prerequisites,
                        int karma, int rank, int cost, ResourceLocation icon,
                        int slot, String action, int cooldown, int requiredRealms) {
    public static final int MAX_SLOTS = 4;
    private static final Codec<String> KEY = Codec.string(1, 64);
    public static final Codec<SkillNode> CODEC = RecordCodecBuilder.create(i -> i.group(
            KEY.fieldOf("id").forGetter(SkillNode::id),
            KEY.fieldOf("branch").forGetter(SkillNode::branch),
            Codec.INT.fieldOf("x").forGetter(SkillNode::x),
            Codec.INT.fieldOf("y").forGetter(SkillNode::y),
            KEY.listOf().fieldOf("prerequisites").forGetter(SkillNode::prerequisites),
            Codec.intRange(0, Integer.MAX_VALUE).fieldOf("karma").forGetter(SkillNode::karma),
            Codec.intRange(1, 4).fieldOf("rank").forGetter(SkillNode::rank),
            Codec.intRange(0, 1000000).fieldOf("cost").forGetter(SkillNode::cost),
            ResourceLocation.CODEC.fieldOf("icon").forGetter(SkillNode::icon),
            Codec.intRange(0, MAX_SLOTS).optionalFieldOf("slot", 0).forGetter(SkillNode::slot),
            KEY.optionalFieldOf("action", "passive").forGetter(SkillNode::action),
            Codec.intRange(0, 72000).optionalFieldOf("cooldown", 0).forGetter(SkillNode::cooldown),
            Codec.intRange(0, 6).optionalFieldOf("required_realms", 0).forGetter(SkillNode::requiredRealms)
    ).apply(i, SkillNode::new));

    public SkillNode {
        prerequisites = List.copyOf(prerequisites);
    }
}
